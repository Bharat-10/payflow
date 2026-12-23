// Throughput + latency of the full "authorize and capture" path (two bank calls, each with 50 ms simulated latency).
// 50 merchants, one per virtual user, so we measure the gateway and not one merchant's rate limit.
import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 50,
  duration: __ENV.DURATION || '30s',
  setupTimeout: '120s',
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

const P = __ENV.PAYMENT_URL || 'http://localhost:8082';
const M = __ENV.MERCHANT_URL || 'http://localhost:8081';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

export function setup() {
  const run = Date.now();
  const keys = [];
  for (let i = 0; i < 50; i++) {
    const r = http.post(`${M}/v1/merchants/signup`,
      JSON.stringify({ name: `Bench ${i}`, email: `bench-${run}-${i}@payflow.dev` }), { headers: JSON_HEADERS });
    keys.push(r.json('apiKey'));
  }
  return { keys };
}

export default function (data) {
  const key = data.keys[(__VU - 1) % data.keys.length];
  const res = http.post(`${P}/v1/payments`, JSON.stringify({
    amount: 49900, currency: 'INR', orderReference: `load-${__VU}-${__ITER}`, capture: true,
    card: { number: '4111111111111111', expMonth: 12, expYear: 2030, cvv: '123' },
  }), {
    headers: { ...JSON_HEADERS, Authorization: `Bearer ${key}`, 'Idempotency-Key': `load-${__VU}-${__ITER}-${Date.now()}` },
  });
  check(res, { captured: (r) => r.status === 201 && r.json('status') === 'CAPTURED' });
}

export function handleSummary(data) {
  const d = data.metrics.http_req_duration.values;
  const result = {
    requestsPerSecond: Number(data.metrics.http_reqs.values.rate.toFixed(1)),
    totalPayments: data.metrics.http_reqs.values.count,
    successRate: Number((data.metrics.checks.values.rate * 100).toFixed(2)),
    p50ms: Number(d['p(50)'].toFixed(1)), p95ms: Number(d['p(95)'].toFixed(1)), p99ms: Number(d['p(99)'].toFixed(1)),
  };
  return { 'results/throughput.json': JSON.stringify(result), stdout: `Throughput: ${JSON.stringify(result)}\n` };
}
