# PayFlow

A payment gateway in the style of Razorpay/Stripe, built as five Spring Boot services. Most of the work went into
the parts that are easy to get wrong in payments: retries must never charge twice, a refund that fails halfway
must not lose money, and nothing should break when the bank or Kafka is slow or down.

Design notes and failure scenarios are in [docs/DESIGN.md](docs/DESIGN.md).

![Java](https://img.shields.io/badge/Java_25-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_4-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Kafka](https://img.shields.io/badge/Kafka-231F20?style=flat-square&logo=apachekafka&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-DC382D?style=flat-square&logo=redis&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-4479A1?style=flat-square&logo=mysql&logoColor=white)
![React](https://img.shields.io/badge/React-20232A?style=flat-square&logo=react&logoColor=61DAFB)

![PayFlow dashboard](docs/dashboard.png)

## Architecture

```mermaid
flowchart LR
    Client([Merchant / dashboard]) -->|API key| PS[payment-service]
    Client --> MS[merchant-service]
    PS -->|verify key, cached in Redis| MS
    PS -->|authorize, capture, refund| BANK[bank-simulator]
    PS -->|outbox| K[(Kafka)]
    K -->|payment.events, ledger.commands| LS[ledger-service]
    LS -->|ledger.replies| K
    K -->|ledger.replies| PS
    K -->|payment.events| WS[webhook-service]
    WS -->|signed POST| Client
```

| Service | Port | Responsibility |
|---|---|---|
| merchant-service | 8081 | signup, API keys (stored hashed), webhook URL and signing secret |
| payment-service | 8082 | payments API, idempotency, rate limiting, refund saga, reconciliation |
| ledger-service | 8083 | double-entry ledger (merchant balances, fees) |
| webhook-service | 8084 | signed webhook delivery with retries and a dead-letter queue |
| bank-simulator | 8085 | fake acquirer with configurable latency/failures, plus a fake merchant webhook endpoint |
| frontend | 5173 | React dashboard: test payments, capture/refund, webhook log |

Each service owns its own schema (`merchant_db`, `payment_db`, ...). Services talk over REST and Kafka only.

## How it works

**Idempotency.** `POST /v1/payments` takes an `Idempotency-Key`. The key is inserted into a table with a unique
constraint before anything else happens, so only one request per key gets through, no matter how many arrive at
once. Retries get the stored response back (`Idempotent-Replayed: true`). The same key with a different body is
rejected with 422.

**Transactional outbox.** Events are written to an `outbox_events` table in the same transaction as the state
change, and a relay publishes them to Kafka. If Kafka is down, events wait in MySQL instead of being lost. Rows are
claimed with `FOR UPDATE SKIP LOCKED`, so the relay can run on several instances.

**Refund saga.** A refund spans the ledger and the bank, so it runs as a saga orchestrated by payment-service:
reserve the amount in the ledger, refund at the bank, commit in the ledger. If the bank refuses, the reservation is
released. Every step carries a unique id, so redelivered messages are ignored.

**Concurrency.** Payment state changes go through methods on the `Payment` entity and are protected by `@Version`.
Two captures at the same time, or two refunds that together exceed the captured amount, can't both succeed.

**Bank failures.** Calls to the bank have timeouts and a circuit breaker. A timeout leaves the payment `PROCESSING`
(the bank may have approved it), and a reconciler later asks the bank what actually happened.

**Rate limiting.** A token bucket per merchant in Redis, updated by a Lua script so refill-and-take is atomic across
instances. Over the limit you get 429 with `Retry-After`.

**Ledger.** Every movement is a balanced journal entry (2% platform fee on captures). `GET /ledger/verify` checks
that all balances sum to zero.

**Webhooks.** Signed with `HMAC-SHA256(secret, timestamp + "." + body)`. Failed deliveries retry with exponential
backoff and jitter. After 6 attempts they're marked `DEAD`, published to `webhook.dlq`, and can be replayed.

## Benchmarks

k6 on a laptop, with all services, MySQL, Redis and Kafka on one machine and 50 ms of simulated bank latency.
Scripts and details are in [backend/load-tests](backend/load-tests).

| Test | Result |
|---|---|
| 50 identical requests (same Idempotency-Key) at once | 1 payment created, 49 got 409, 0 errors |
| Authorize + capture, 50 users, 30 s | 147 payments/s, p95 421 ms, p99 506 ms, 100% success |
| 300-request burst from one merchant | 106 allowed, 194 rejected with 429 |
| 100 refunds through the saga | 100/100 succeeded |
| Webhooks with the merchant rejecting ~30% of requests | 300/300 delivered |
| Ledger after all of the above | balanced, 0 unbalanced entries |

The first throughput run gave 89 payments/s with p95 at 1.8 s. The outbox relay's `SELECT ... FOR UPDATE` was
taking InnoDB gap locks (default REPEATABLE READ), which blocked every concurrent insert of a new outbox row.
Switching to READ COMMITTED and batching the Kafka sends brought it to 147 payments/s and p95 421 ms.
The full write-up is in [docs/DESIGN.md](docs/DESIGN.md#7-performance-gap-locks-in-the-outbox).

## Running locally

Needs Java 25, Node.js and Docker Desktop. Redis and Kafka use the default ports (6379, 9092), so stop any other
containers using them first.

```powershell
# first run
cd backend; .\mvnw.cmd -DskipTests package; cd ..
cd frontend; npm install; cd ..

.\scripts\start-services.ps1    # or double-click start.bat: Docker infra, the 5 services and the dashboard
                                # then open http://localhost:5173
.\scripts\demo.ps1              # scripted walkthrough: pay, retry, capture, refund, ledger, webhooks
.\scripts\stop-services.ps1     # or double-click stop.bat

cd backend; .\mvnw.cmd test     # unit tests
```

Test cards (any future expiry and CVV):

| Card | Result |
|---|---|
| 4111 1111 1111 1111 | approved |
| 5555 5555 5555 4444 | approved (Mastercard) |
| 4000 0000 0000 0002 | declined (card_declined) |
| 4000 0000 0000 9995 | declined (insufficient_funds) |
| 4000 0000 0000 0119 | bank error, payment stays PROCESSING until reconciled |

Set `BANK_FAILURE_RATE=0.3` or `BANK_LATENCY_MS=4000` before starting bank-simulator to see the circuit breaker and
reconciler in action.

## API

All `/v1` endpoints use `Authorization: Bearer sk_test_...`. Amounts are in paise (`50000` = ₹500.00).

| Method | Path | |
|---|---|---|
| POST | `:8081/v1/merchants/signup` | `{name, email}`; returns the API key once |
| PUT | `:8081/v1/merchants/me/webhook` | `{url}`; returns the signing secret |
| POST | `:8082/v1/payments` | `{amount, currency, orderReference, card, capture}`, optional `Idempotency-Key` |
| GET | `:8082/v1/payments` | last 50 payments |
| POST | `:8082/v1/payments/{id}/capture` | |
| POST | `:8082/v1/payments/{id}/refunds` | `{amount, reason}`; 202, processed by the saga |
| GET | `:8082/v1/payments/{id}`, `:8082/v1/refunds/{id}` | |
| GET | `:8084/v1/webhook-deliveries?status=DEAD` | |
| POST | `:8084/v1/webhook-deliveries/{id}/replay` | |
| GET | `:8083/ledger/verify` | internal |

## Project layout

```
backend/            Maven multi-module build (merchant, payment, ledger, webhook, bank-simulator)
  db/               MySQL init script
  load-tests/       k6 scripts and benchmark runner
frontend/           React + Vite dashboard
docs/DESIGN.md      request flows, failure handling, trade-offs
scripts/            start, stop, demo
```

## Limitations

This is a learning project, not a certified payment system. Card numbers pass through payment-service (only brand
and last 4 digits are stored), `/internal` and `/ledger` endpoints assume a private network, schemas are created by
Hibernate rather than migrations, and everything runs on a single Kafka broker. `docs/DESIGN.md` lists what I would
change for production.
