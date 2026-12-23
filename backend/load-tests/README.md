# Load tests

k6 scripts plus a PowerShell runner. With all services running:

```powershell
.\run-benchmarks.ps1
```

| Script | What it does |
|---|---|
| `idempotency-race.js` | 50 VUs send the same payment with the same Idempotency-Key at once; the runner then counts rows in MySQL |
| `throughput.js` | 50 VUs (one merchant each) authorize + capture for 30 s |
| `rate-limit.js` | one merchant sends 300 requests in a burst |
| `run-benchmarks.ps1` | runs the three above, then 100 payments + 100 refunds with the test merchant rejecting ~30% of webhooks, then checks the ledger |

## Results (2026-12-23, laptop, everything on one machine, 50 ms simulated bank latency)

| Test | Result |
|---|---|
| Idempotency race | 50 concurrent identical requests -> 1 payment (1 created, 49 got 409, 0 errors) |
| Throughput | 147 payments/s, p50 319 ms, p95 421 ms, p99 506 ms, 100% success |
| Rate limiting | 106 allowed, 194 rejected with 429, 0 server errors |
| Refund saga | 100/100 succeeded |
| Webhooks | 300/300 delivered; the test merchant rejected 125 of 425 attempts |
| Ledger | balanced, 0 unbalanced entries |

Before the isolation-level fix (see `docs/DESIGN.md`, section 7) the same throughput test gave
89 payments/s with p95 1,768 ms.
