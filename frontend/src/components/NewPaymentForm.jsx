import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api, rupees } from '../api'
import { Button, ErrorText, Input, Mono, Select, StatusBadge } from './ui'

const TEST_CARDS = [
  { number: '4111 1111 1111 1111', label: 'Visa: approved' },
  { number: '5555 5555 5555 4444', label: 'Mastercard: approved' },
  { number: '4000 0000 0000 0002', label: 'Declined: card_declined' },
  { number: '4000 0000 0000 9995', label: 'Declined: insufficient_funds' },
  { number: '4000 0000 0000 0119', label: 'Bank error: stays PROCESSING, then reconciled' },
]

export default function NewPaymentForm() {
  const queryClient = useQueryClient()
  const [amount, setAmount] = useState('500')
  const [card, setCard] = useState(TEST_CARDS[0].number)
  const [capture, setCapture] = useState(true)
  const [sendTwice, setSendTwice] = useState(true)

  const mutation = useMutation({
    mutationFn: async () => {
      const body = {
        amount: Math.round(Number(amount) * 100), // rupees -> paise
        currency: 'INR',
        orderReference: `order-${Date.now()}`,
        capture,
        card: { number: card, expMonth: 12, expYear: 2030, cvv: '123' },
      }
      const key = crypto.randomUUID()
      const first = await api.createPayment(body, key)
      // same body + same key, like a client retrying after a timeout
      const second = sendTwice ? await api.createPayment(body, key) : null
      return { first, second, key }
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['payments'] })
      queryClient.invalidateQueries({ queryKey: ['balance'] })
    },
  })

  const result = mutation.data
  return (
    <form onSubmit={(e) => { e.preventDefault(); mutation.mutate() }} className="space-y-4">
      <div className="grid grid-cols-2 gap-3">
        <Input label="Amount (₹)" type="number" min="1" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} required />
        <Select label="Test card" value={card} onChange={(e) => setCard(e.target.value)}>
          {TEST_CARDS.map((c) => <option key={c.number} value={c.number}>{c.label}</option>)}
        </Select>
      </div>
      <div className="space-y-2 text-sm text-slate-700">
        <label className="flex items-center gap-2">
          <input type="checkbox" checked={capture} onChange={(e) => setCapture(e.target.checked)} className="accent-indigo-600" />
          Capture immediately
        </label>
        <label className="flex items-center gap-2">
          <input type="checkbox" checked={sendTwice} onChange={(e) => setSendTwice(e.target.checked)} className="accent-indigo-600" />
          Simulate a retry (send the request twice with the same Idempotency-Key)
        </label>
      </div>
      <Button className="w-full" disabled={mutation.isPending}>{mutation.isPending ? 'Processing...' : `Pay ${rupees(Math.round(Number(amount || 0) * 100))}`}</Button>
      <ErrorText error={mutation.error} />

      {result && (
        <div className="space-y-2 rounded-lg bg-slate-50 p-3 text-sm">
          <div className="flex items-center justify-between">
            <span>First request <Mono>{result.first.data.id}</Mono></span>
            <StatusBadge status={result.first.data.status} />
          </div>
          {result.second && (
            <div className="flex items-center justify-between">
              <span>Retry <Mono>{result.second.data.id}</Mono></span>
              {result.second.replayed && result.second.data.id === result.first.data.id ? (
                <span className="text-xs font-medium text-emerald-700">✓ same payment, replayed, not charged twice</span>
              ) : (
                <StatusBadge status={result.second.data.status} />
              )}
            </div>
          )}
          {result.first.data.failureReason && (
            <p className="text-xs text-rose-700">Reason: {result.first.data.failureReason}</p>
          )}
        </div>
      )}
    </form>
  )
}
