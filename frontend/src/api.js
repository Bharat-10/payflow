const URLS = {
  merchant: import.meta.env.VITE_MERCHANT_URL || 'http://localhost:8081',
  payment: import.meta.env.VITE_PAYMENT_URL || 'http://localhost:8082',
  ledger: import.meta.env.VITE_LEDGER_URL || 'http://localhost:8083',
  webhook: import.meta.env.VITE_WEBHOOK_URL || 'http://localhost:8084',
  bank: import.meta.env.VITE_BANK_URL || 'http://localhost:8085',
}

export const BANK_URL = URLS.bank

// sessionStorage: the key is gone when the tab closes
const KEY_STORAGE = 'payflow.apiKey'
export const getApiKey = () => sessionStorage.getItem(KEY_STORAGE)
export const setApiKey = (key) => sessionStorage.setItem(KEY_STORAGE, key)
export const clearApiKey = () => sessionStorage.removeItem(KEY_STORAGE)

export class ApiError extends Error {
  constructor(status, body) {
    super(body?.message || `Request failed (${status})`)
    this.status = status
    this.code = body?.error
  }
}

async function request(service, path, { method = 'GET', body, auth = true, idempotencyKey } = {}) {
  const headers = { 'Content-Type': 'application/json' }
  if (auth) headers.Authorization = `Bearer ${getApiKey()}`
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey
  const res = await fetch(`${URLS[service]}${path}`, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  const data = text ? JSON.parse(text) : null
  if (!res.ok) throw new ApiError(res.status, data)
  return { data, replayed: res.headers.get('Idempotent-Replayed') === 'true', status: res.status }
}

export const api = {
  signup: (name, email) => request('merchant', '/v1/merchants/signup', { method: 'POST', body: { name, email }, auth: false }),
  me: () => request('merchant', '/v1/merchants/me').then((r) => r.data),
  setWebhook: (url) => request('merchant', '/v1/merchants/me/webhook', { method: 'PUT', body: { url } }).then((r) => r.data),
  apiKeys: () => request('merchant', '/v1/merchants/me/api-keys').then((r) => r.data),

  payments: () => request('payment', '/v1/payments').then((r) => r.data),
  createPayment: (body, idempotencyKey) => request('payment', '/v1/payments', { method: 'POST', body, idempotencyKey }),
  capture: (id) => request('payment', `/v1/payments/${id}/capture`, { method: 'POST', idempotencyKey: crypto.randomUUID() }),
  refund: (id, amount, reason) =>
    request('payment', `/v1/payments/${id}/refunds`, { method: 'POST', body: { amount, reason }, idempotencyKey: crypto.randomUUID() }),
  refundsOf: (id) => request('payment', `/v1/payments/${id}/refunds`).then((r) => r.data),

  balance: (merchantId) => request('ledger', `/ledger/merchants/${merchantId}/balance`, { auth: false }).then((r) => r.data),
  verifyLedger: () => request('ledger', '/ledger/verify', { auth: false }).then((r) => r.data),

  deliveries: (status) =>
    request('webhook', `/v1/webhook-deliveries${status ? `?status=${status}` : ''}`).then((r) => r.data),
  replay: (id) => request('webhook', `/v1/webhook-deliveries/${id}/replay`, { method: 'POST' }).then((r) => r.data),
}

// paise -> "₹500.00"
export const rupees = (paise) =>
  `₹${(paise / 100).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

export const timeAgo = (iso) => {
  if (!iso) return '-'
  const seconds = Math.round((Date.now() - new Date(iso).getTime()) / 1000)
  if (seconds < 60) return `${seconds}s ago`
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`
  return new Date(iso).toLocaleDateString('en-IN')
}
