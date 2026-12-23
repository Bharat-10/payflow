# PayFlow: a distributed payment gateway

A Razorpay/Stripe-style payment gateway built as 5 Spring Boot microservices. The focus is on what makes
payments hard: **never charging a customer twice, never losing money between systems, and staying correct
when the bank, Kafka, or our own servers fail halfway through a request.**

> Design decisions and failure scenarios: [docs/DESIGN.md](docs/DESIGN.md).

## Architecture

```mermaid
flowchart LR
    Client([Merchant backend]) -->|REST + API key| PS[payment-service :8082]
    Client -->|signup, keys, webhook URL| MS[merchant-service :8081]
    PS -->|verify key, cached in Redis| MS
    PS -->|authorize / capture / refund| BANK[bank-simulator :8085]
    PS -->|outbox| K[(Kafka)]
    K -->|payment.events| LS[ledger-service :8083]
    K -->|ledger.commands| LS
    LS -->|ledger.replies| K
    K -->|ledger.replies| PS
    K -->|payment.events| WS[webhook-service :8084]
    WS -->|signed POST, retries| Client
    PS --- R[(Redis)]
    PS --- DB1[(payment_db)]
    LS --- DB2[(ledger_db)]
    WS --- DB3[(webhook_db)]
    MS --- DB4[(merchant_db)]
```

| Service | Port | Owns |
|---|---|---|
| merchant-service | 8081 | Merchant signup, hashed API keys, webhook URL + signing secret |
| payment-service | 8082 | Payments API, idempotency, rate limiting, payment state machine, refund saga orchestrator, reconciler |
| ledger-service | 8083 | Double-entry ledger (merchant balances, fees), saga participant |
| webhook-service | 8084 | Signed webhook delivery with exponential backoff and dead-lettering |
| bank-simulator | 8085 | Fake acquiring bank (latency + failure injection) and a fake merchant webhook receiver |

Each service has its **own database** (one MySQL server, four schemas) and they talk only through REST
and Kafka. Nobody reads another service's tables.

## Benchmarks

Measured with k6 on a laptop (all 5 services + MySQL, Redis and Kafka on one machine; the bank simulator adds
50 ms per bank call). Re-run everything with `.\load-tests\run-benchmarks.ps1`.

| Test | Result |
|---|---|
| **Idempotency race**: 50 identical requests (same Idempotency-Key) at the same moment | **1 payment** in the database: 1 created, 49 told to retry (409), 0 errors |
| **Throughput**: 50 users authorizing + capturing for 30 s | **147 payments/s**, p50 319 ms, **p95 421 ms**, p99 506 ms, 100% success |
| **Rate limiting**: 300-request burst from one merchant | 106 allowed, **194 rejected with 429**, 0 server errors |
| **Refund SAGA**: 100 refunds (ledger hold -> bank -> ledger commit) | **100/100 SUCCEEDED** |
| **Webhooks under failure**: merchant server rejects ~30% on purpose | **300/300 events delivered** despite 125 of 425 attempts (29%) being rejected |
| **Ledger** after all of the above | consistent: all balances sum to 0, **0 unbalanced entries** |

### A performance bug I found and fixed
The first throughput run gave **89 payments/s with p95 1,768 ms**. The cause: the outbox relay claims rows with
`SELECT ... FOR UPDATE SKIP LOCKED`. Under MySQL's default REPEATABLE READ isolation that also takes **gap locks**,
which blocked every concurrent `INSERT` of a new outbox event until the relay's transaction finished (and it
was sending to Kafka one event at a time). Fix: READ COMMITTED isolation (no gap locks) and batched,
asynchronous Kafka sends.

| | Before | After |
|---|---|---|
| Throughput | 89 payments/s | **147 payments/s (+65%)** |
| p95 latency | 1,768 ms | **421 ms (-76%)** |
| p99 latency | 2,783 ms | **506 ms (-82%)** |

The webhook dispatcher had a similar ceiling (50 sequential deliveries per second), so it now drains continuously
and sends each batch in parallel on Java virtual threads.

## The interesting parts (and where to find them)

### 1. Idempotent payment APIs: no double charges
`payment-service/.../idempotency/IdempotencyService.java`

A client that times out doesn't know if it was charged, so it retries. Every `POST` accepts an
`Idempotency-Key` header:
1. Insert a row `(merchantId, key)` with status `IN_PROGRESS`. A **UNIQUE constraint** means that if 50
   identical requests arrive together, exactly one insert succeeds.
2. Run the payment, store the response.
3. Retries get the stored response back with `Idempotent-Replayed: true`.

Same key + different body is rejected with 422. Same key while the first request is still running gets a 409.

### 2. Transactional outbox: the DB and Kafka never disagree
`payment-service/.../outbox/`

Saving a payment and then publishing to Kafka can half-fail (DB saved, Kafka didn't, or the reverse). Instead,
the event is inserted into an `outbox_events` table **in the same transaction** as the payment change.
`OutboxRelay` then publishes it. Rows are claimed with `SELECT ... FOR UPDATE SKIP LOCKED`, so several instances
can run the relay without sending the same row twice. Delivery is at-least-once, so every consumer de-duplicates
by event id.

### 3. Refunds as a SAGA with compensation
`payment-service/.../payment/RefundSaga.java`, `ledger-service/.../domain/LedgerService.java`

A refund touches the ledger and the external bank, which can't share a DB transaction:

```
RESERVE money in ledger ──ok──> refund at bank ──ok──> COMMIT in ledger ──> SUCCEEDED
        │                              │
   not enough balance            bank refuses
        ▼                              ▼
     FAILED                RELEASE (compensate) ──> FAILED, no money moved
```

Each step is idempotent (commands carry a unique id), so redelivered Kafka messages are harmless.

### 4. Optimistic locking on the payment state machine
`payment-service/.../payment/Payment.java`

All state changes go through methods on `Payment` (`startCapture()`, `reserveRefund()`...), which refuse illegal
transitions. `@Version` makes two concurrent captures, or two refunds that together exceed the captured amount,
fail instead of overwriting each other.

### 5. Timeouts, circuit breaker and reconciliation
`payment-service/.../bank/`, `payment-service/.../payment/Reconciler.java`

If the bank times out, we **don't know** whether it approved the card. The payment stays `PROCESSING`
(HTTP 202) and the reconciler later asks the bank what happened. A hand-written circuit breaker stops calling a
failing bank for 10 seconds. If the breaker is open, the bank never saw the request, so the payment can safely fail.

### 6. Rate limiting with a Redis Lua token bucket
`payment-service/.../auth/TokenBucketRateLimiter.java`

Per-merchant token bucket. The read-refill-take-write runs atomically inside Redis (Lua), using Redis's own clock,
so multiple instances share one correct limit. Over the limit: HTTP 429 + `Retry-After`. If Redis is down, it
fails open.

### 7. Double-entry ledger
`ledger-service/.../domain/PostingRules.java`

Every money movement is a journal entry whose debits equal its credits (with a 2% platform fee on captures).
`GET /ledger/verify` proves the books balance: all account balances must sum to exactly 0.

### 8. Signed webhooks with retries and a dead-letter queue
`webhook-service/.../delivery/`

Each event becomes a delivery row. Requests are signed with
`HMAC-SHA256(secret, timestamp + "." + body)` so the merchant can verify them. Failures retry with exponential
backoff + jitter (2s, 4s, 8s...). After 6 attempts the delivery goes `DEAD` and is published to `webhook.dlq`,
and it can be replayed through the API.

## Run it

Prerequisites: Java 25, Docker Desktop, and stop other projects' containers (Redis 6379 and Kafka 9092 are shared ports).

```powershell
docker compose up -d                      # MySQL (port 3307), Redis, Kafka
.\mvnw.cmd -q -DskipTests package         # first time only
.\scripts\start-services.ps1              # opens 5 windows, one per service
.\scripts\demo.ps1                        # full walkthrough: pay, retry, capture, refund, ledger, webhooks
.\mvnw.cmd test                           # unit tests (+ JaCoCo report in each module's target/site/jacoco)
.\load-tests\run-benchmarks.ps1           # needs k6: race, throughput, rate limit, saga + webhooks under failure, ledger
```

### Test cards (any future expiry, any CVV)
| Card | Result |
|---|---|
| 4111 1111 1111 1111 | Approved |
| 5555 5555 5555 4444 | Approved (Mastercard) |
| 4000 0000 0000 0002 | Declined: card_declined |
| 4000 0000 0000 9995 | Declined: insufficient_funds |
| 4000 0000 0000 0119 | Bank error -> payment stays PROCESSING until reconciled |

Failure injection: start bank-simulator with `$env:BANK_FAILURE_RATE=0.3` or `$env:BANK_LATENCY_MS=4000`
(longer than the 3s timeout) to watch timeouts, the circuit breaker and the reconciler.

## API

All `/v1` endpoints need `Authorization: Bearer sk_test_...`.

| Method | Path | Notes |
|---|---|---|
| POST | `:8081/v1/merchants/signup` | `{name, email}` returns the API key once |
| PUT | `:8081/v1/merchants/me/webhook` | `{url}` returns the signing secret |
| POST | `:8082/v1/payments` | `Idempotency-Key` header. `{amount, currency, orderReference, card, capture}` |
| POST | `:8082/v1/payments/{id}/capture` | |
| POST | `:8082/v1/payments/{id}/refunds` | `{amount, reason}` returns 202, then the saga runs |
| GET | `:8082/v1/payments/{id}`, `/v1/refunds/{id}` | |
| GET | `:8084/v1/webhook-deliveries?status=DEAD` | |
| POST | `:8084/v1/webhook-deliveries/{id}/replay` | |
| GET | `:8083/ledger/verify` | Internal: books must balance |

Amounts are in **paise** (`50000` = Rs 500.00). Money is never stored as a floating-point number.

## Security notes
- API keys are stored as SHA-256 hashes; the raw key is shown once.
- Only the card brand and last 4 digits are stored. The full number and CVV are never persisted or logged
  (`CardDetails.toString()` masks them). This is a learning project, **not** PCI-DSS certified.
- `/internal/**` and `/ledger/**` endpoints assume a private network; in production they'd sit behind mTLS or a gateway.

## Roadmap
- [x] Benchmark suite (`load-tests/run-benchmarks.ps1`)
- [ ] Integration tests with Testcontainers
- [ ] Kubernetes manifests
- [ ] Settlement (payouts to merchants) and a merchant dashboard
