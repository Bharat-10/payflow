# PayFlow benchmark results (2026-12-23)
Laptop run: all 5 services + MySQL, Redis and Kafka on one machine; bank-simulator adds 50 ms latency per bank call.

| Test | Result |
|---|---|
| Idempotency race | 50 identical concurrent requests -> **1 payment** in the database (1 created, 0 replayed, 49 told to retry, 0 other) |
| Throughput (authorize + capture) | **147.4 payments/s**, p50 318.6 ms, **p95 420.7 ms**, p99 506.2 ms, success 100% (4613 payments) |
| Rate limiting | 300-request burst from one merchant: 106 allowed, **194 rejected with 429**, 0 server errors, in 0.21 s |
| Refund saga | **100/100 refunds** reached SUCCEEDED (ledger hold -> bank -> ledger commit) |
| Webhooks under failure | **300/300 events delivered** while the merchant rejected 125 of 425 attempts (29%); all settled in 131 s |
| Ledger | consistent = **True**, sum of all balances = 0, unbalanced entries = 0 |
