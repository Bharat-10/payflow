# PayFlow design notes

This document explains *why* PayFlow is built the way it is: the request flows, what happens when each
piece fails, and the trade-offs I chose. Read the README first for the overview.

---

## 1. Creating a payment

```
Client ──POST /v1/payments (Idempotency-Key: K)──> payment-service
  1. ApiKeyAuthFilter     key -> merchantId (Redis cache, else merchant-service)
  2. RateLimitFilter      Redis Lua token bucket for this merchant -> 429 if empty
  3. IdempotencyService   INSERT (merchantId, K) IN_PROGRESS  -- UNIQUE constraint
  4. TX 1                 INSERT payment, status PROCESSING
  5. (no transaction)     POST bank /authorize   (timeouts + circuit breaker)
  6. TX 2                 status AUTHORIZED or FAILED  +  INSERT outbox row (same transaction)
  7. IdempotencyService   store the response for K
  8. OutboxRelay          outbox row -> Kafka payment.events -> ledger-service, webhook-service
```

**Why three short transactions instead of one?** Step 5 can take up to 3 seconds. Holding a DB connection
that long would let 20 slow bank calls exhaust the whole connection pool and stall every other request.

### What if something fails?

| Failure | What happens | Why it's safe |
|---|---|---|
| Client times out and retries | Step 3 finds key K: same body -> stored response is replayed (`Idempotent-Replayed: true`); first request still running -> 409 "retry shortly" | The UNIQUE constraint lets exactly one request through, even with 50 arriving at once |
| Same key, different body | 422 `idempotency_key_reused` | A reused key is a client bug. Silently returning another payment's result would be worse |
| Bank times out (step 5) | Payment stays **PROCESSING**, HTTP 202 | The bank may have approved it. Failing it could make the customer pay again elsewhere while the first charge still goes through. The `Reconciler` asks the bank later |
| Bank keeps failing | After 5 failures in a row the circuit breaker opens for 10 s; new payments fail fast as `bank_unavailable` | When the breaker is open the request never reached the bank, so failing is safe (unlike a timeout) |
| Our server crashes between 5 and 6 | Payment stuck in PROCESSING | Reconciler: bank says approved -> AUTHORIZED; bank has no record -> FAILED |
| Kafka is down at step 8 | Outbox rows wait in MySQL, published when Kafka returns | The event was saved in the same transaction as the payment, so it can't be lost |
| Relay sends, then crashes before marking published | The event is sent twice | Every consumer de-duplicates by `eventId` (UNIQUE column) |

---

## 2. Capturing a payment

`AUTHORIZED -> CAPTURING` (TX) -> bank `/capture` -> `CAPTURED` + outbox `payment.captured` (TX)

- **Two capture requests at the same moment:** both load version 3; the first saves version 4; the second's
  `UPDATE ... WHERE version = 3` matches 0 rows -> `OptimisticLockingFailureException` -> 409. One capture only.
- **Bank capture fails:** back to `AUTHORIZED` and 502. The merchant can retry; the bank's capture is idempotent.
- **Crash while CAPTURING:** the Reconciler checks the bank's captured amount and finishes or reverts.

**Why optimistic, not pessimistic (`SELECT ... FOR UPDATE`) locking?** Conflicts on one payment are rare.
Optimistic locking costs nothing when there's no conflict and never holds row locks while we wait on the bank.

---

## 3. Refunds: an orchestrated SAGA

A refund must change our ledger *and* move money at an external bank. They can't share one ACID transaction,
so the refund is a chain of local transactions, each with an undo step.

```
payment-service (orchestrator)          Kafka                     ledger-service
  reserveRefund() on Payment (TX)
  Refund PENDING_LEDGER + outbox ──ledger.commands RESERVE──>     available >= amount?
                                                                    yes: available -> refund_hold
                                  <─ledger.replies RESERVED──       no:  REJECTED
  PENDING_BANK, call bank /refund
    ok      -> COMMITTING ───────────ledger.commands COMMIT──>     refund_hold -> bank_clearing
                                  <─ledger.replies COMMITTED─
            -> SUCCEEDED, payment PARTIALLY_REFUNDED/REFUNDED, webhook refund.succeeded
    refused -> COMPENSATING ─────────ledger.commands RELEASE─>     refund_hold -> available (undo)
                                  <─ledger.replies RELEASED──
            -> FAILED, webhook refund.failed
```

| Question | Answer |
|---|---|
| Why orchestration, not choreography? | One place (`RefundSaga`) holds the whole flow and its state, which is easier to reason about and debug than events bouncing between services |
| How do two refunds not exceed the captured amount? | `Payment.reserveRefund()` counts pending refunds too, under `@Version` optimistic locking |
| What if a ledger command is delivered twice? | `ledger_processed_commands.command_id` is UNIQUE; the second copy is ignored |
| What if a reply arrives twice or late? | Each saga handler checks the refund's current state first and ignores messages for a state it already left |
| RESERVE arrives before the ledger has seen `payment.captured`? | They're on different topics, so ordering isn't guaranteed. The ledger throws, Kafka's error handler retries after 1 s |
| Bank times out during the refund? | Stays `PENDING_BANK`; the Reconciler retries (bank refunds are idempotent by refund id). We must not compensate, because the bank may have paid the customer |

---

## 4. The ledger

Double-entry: every entry's debits equal its credits, and every account's `balance = credits - debits`.
So the sum of **all** balances is always exactly 0, which `GET /ledger/verify` checks.

| Event | Debit | Credit |
|---|---|---|
| Capture Rs 100 | bank_clearing 100 | merchant available 98, platform_fees 2 |
| Refund reserve 50 | merchant available 50 | merchant refund_hold 50 |
| Refund commit 50 | merchant refund_hold 50 | bank_clearing 50 |
| Refund release 50 | merchant refund_hold 50 | merchant available 50 |

Money is always a `long` in paise. `0.1 + 0.2 != 0.3` in floating point, and that error is unacceptable for money.

---

## 5. Webhooks

- **At-least-once:** the merchant may receive an event twice, so they must de-duplicate by `X-PayFlow-Event-Id`.
  Exactly-once delivery over HTTP is impossible: if their 200 response is lost, we must resend.
- **Signed:** `X-PayFlow-Signature = v1=HMAC-SHA256(secret, timestamp + "." + body)`. The timestamp is part of the
  signed data so old webhooks can't be replayed.
- **Retries in the database, not memory:** `status + next_attempt_at` survive restarts. Backoff is 2 s, 4 s, 8 s, 16 s,
  32 s with ±20% jitter so thousands of retries don't hit a recovering server at the same instant.
- **Dead letters:** after 6 attempts the delivery is `DEAD`, copied to `webhook.dlq`, and can be replayed via the API.
- **Multiple instances:** due rows are claimed with `FOR UPDATE SKIP LOCKED` plus a 60 s lease.

---

## 6. Rate limiting

A token bucket per merchant: capacity 100 (burst), refilled at 50 tokens/s. The Lua script runs atomically
in Redis, so "read, refill, take, write" can't interleave between two instances. It uses Redis `TIME`, so
servers with different clocks agree. It runs **after** authentication, so the limit is per merchant and one
noisy merchant can't starve the others. If Redis is down, it **fails open**: accepting payments beats
rejecting every merchant.

---

## 7. Performance: gap locks in the outbox

The first load test showed p95 = 1.8 s. Reading MySQL's locking rules explained it: the relay's
`SELECT ... WHERE published_at IS NULL ORDER BY id LIMIT 100 FOR UPDATE` scans to the end of the "unpublished"
range of the index. Under REPEATABLE READ, InnoDB locks the **gap** after the last row it reads, which is exactly
where every new unpublished event gets inserted. So each payment's outbox `INSERT` waited for the relay's
transaction, and that transaction was slow because it sent to Kafka one event at a time.

Fixes: READ COMMITTED (InnoDB takes no gap locks for these reads), and sending the whole batch to Kafka
asynchronously before waiting for acks. Result: 89 -> 147 payments/s, p95 1,768 -> 421 ms.
Is READ COMMITTED safe here? Yes: correctness never relied on repeatable reads. Double spending is prevented by
UNIQUE constraints, `@Version` optimistic locking and `SKIP LOCKED` row claims, all of which work the same way under
READ COMMITTED.

## 8. Trade-offs and what I'd change at scale

| Today | At real scale |
|---|---|
| One MySQL server with 4 schemas | One database cluster per service, read replicas |
| `ddl-auto: update` | Flyway migrations |
| Outbox polling every 200 ms | Change Data Capture (Debezium reading the binlog) |
| Internal endpoints unauthenticated | mTLS / service mesh, or a gateway with service tokens |
| Card number passes through our service | A PCI-certified vault/tokenization; our services only ever see tokens |
| Logs per service | Distributed tracing (OpenTelemetry) with one trace id across all 5 services |
| Single Kafka broker | 3+ brokers, replication factor 3, `min.insync.replicas=2` |
