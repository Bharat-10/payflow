// One merchant fires 300 requests as fast as 50 users can. Bucket = 100 tokens, refills 50/s.
// Expected: about 100 + 50 x elapsed seconds succeed; the rest get 429 with Retry-After; zero 5xx.
import http from 'k6/http';
import { Counter } from 'k6/metrics';

const allowed = new Counter('allowed');
const limited = new Counter('limited_429');
const errors = new Counter('errors_5xx');

export const options = {
  scenarios: { burst: { executor: 'shared-iterations', vus: 50, iterations: 300, maxDuration: '30s' } },
};

const P = __ENV.PAYMENT_URL || 'http://localhost:8082';
const M = __ENV.MERCHANT_URL || 'http://localhost:8081';

export function setup() {
  const r = http.post(`${M}/v1/merchants/signup`,
    JSON.stringify({ name: 'Burst Store', email: `burst-${Date.now()}@payflow.dev` }),
    { headers: { 'Content-Type': 'application/json' } });
  return { key: r.json('apiKey') };
}

export default function (data) {
  // A cheap authenticated GET is enough to exercise the limiter (404 = allowed through, 429 = limited).
  const res = http.get(`${P}/v1/payments/pay_does_not_exist`, { headers: { Authorization: `Bearer ${data.key}` } });
  if (res.status === 429) limited.add(1);
  else if (res.status >= 500) errors.add(1);
  else allowed.add(1);
}

export function handleSummary(data) {
  const c = (n) => (data.metrics[n] ? data.metrics[n].values.count : 0);
  const result = { requests: 300, allowed: c('allowed'), limited429: c('limited_429'), errors5xx: c('errors_5xx'),
                   durationSeconds: Number((data.state.testRunDurationMs / 1000).toFixed(2)) };
  return { 'results/rate-limit.json': JSON.stringify(result), stdout: `Rate limit: ${JSON.stringify(result)}\n` };
}
