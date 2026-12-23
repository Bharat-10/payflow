// 50 virtual users send the SAME payment with the SAME Idempotency-Key at the same moment.
// Expected: exactly ONE payment exists afterwards (run-benchmarks.ps1 counts it in MySQL).
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const created = new Counter('created_201');
const replayed = new Counter('replayed');
const inProgress = new Counter('conflict_409');
const other = new Counter('other_status');

export const options = {
  scenarios: { race: { executor: 'per-vu-iterations', vus: 50, iterations: 1, maxDuration: '30s' } },
};

const BASE = __ENV.PAYMENT_URL || 'http://localhost:8082';

export default function () {
  const res = http.post(`${BASE}/v1/payments`, JSON.stringify({
    amount: 99900, currency: 'INR', orderReference: `race-${__ENV.RUN_ID}`, capture: true,
    card: { number: '4111111111111111', expMonth: 12, expYear: 2030, cvv: '123' },
  }), {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${__ENV.API_KEY}`,
      'Idempotency-Key': `race-key-${__ENV.RUN_ID}`,
    },
  });
  if (res.headers['Idempotent-Replayed'] === 'true') replayed.add(1);
  else if (res.status === 201) created.add(1);
  else if (res.status === 409) inProgress.add(1);
  else other.add(1);
  check(res, { 'no 5xx': (r) => r.status < 500 });
}

export function handleSummary(data) {
  const c = (name) => (data.metrics[name] ? data.metrics[name].values.count : 0);
  const result = { requests: 50, created: c('created_201'), replayed: c('replayed'),
                   inProgress409: c('conflict_409'), other: c('other_status') };
  return { 'results/race.json': JSON.stringify(result),
           stdout: `Race: ${JSON.stringify(result)}\n` };
}
