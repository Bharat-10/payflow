import { Fragment, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, rupees, timeAgo } from '../api'
import { Button, ErrorText, Input, Mono, StatusBadge } from './ui'

function PaymentDetails({ payment }) {
  const queryClient = useQueryClient()
  const refundable = payment.capturedAmount - payment.refundedAmount
  const [amount, setAmount] = useState(String(Math.floor(refundable / 2) / 100))

  const refunds = useQuery({
    queryKey: ['refunds', payment.id],
    queryFn: () => api.refundsOf(payment.id),
    refetchInterval: 2000,
  })
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['payments'] })
    queryClient.invalidateQueries({ queryKey: ['refunds', payment.id] })
    queryClient.invalidateQueries({ queryKey: ['balance'] })
  }
  const capture = useMutation({ mutationFn: () => api.capture(payment.id), onSuccess: refresh })
  const refund = useMutation({
    mutationFn: () => api.refund(payment.id, Math.round(Number(amount) * 100), 'requested from dashboard'),
    onSuccess: refresh,
  })

  return (
    <div className="grid gap-5 bg-slate-50 px-5 py-4 md:grid-cols-2">
      <div className="space-y-1 text-sm">
        <p><span className="text-slate-500">Payment id:</span> <Mono>{payment.id}</Mono></p>
        <p><span className="text-slate-500">Order:</span> {payment.orderReference || '-'}</p>
        <p><span className="text-slate-500">Captured:</span> {rupees(payment.capturedAmount)} · <span className="text-slate-500">Refunded:</span> {rupees(payment.refundedAmount)}</p>
        {payment.failureReason && <p className="text-rose-700">Failure: {payment.failureReason}</p>}
        {payment.status === 'AUTHORIZED' && (
          <div className="pt-2">
            <Button onClick={() => capture.mutate()} disabled={capture.isPending}>Capture {rupees(payment.amount)}</Button>
            <ErrorText error={capture.error} />
          </div>
        )}
        {['CAPTURED', 'PARTIALLY_REFUNDED'].includes(payment.status) && refundable > 0 && (
          <form className="flex items-end gap-2 pt-2" onSubmit={(e) => { e.preventDefault(); refund.mutate() }}>
            <div className="w-36"><Input label="Refund (₹)" type="number" min="0.01" step="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} /></div>
            <Button variant="secondary" disabled={refund.isPending}>Refund</Button>
          </form>
        )}
        <ErrorText error={refund.error} />
        <p className="pt-1 text-xs text-slate-500">Refunds come out of your available balance, and the 2% fee isn't returned.</p>
      </div>
      <div>
        <p className="mb-2 text-xs font-medium text-slate-500">Refunds (SAGA progress, live)</p>
        {refunds.data?.length ? (
          <ul className="space-y-1.5 text-sm">
            {refunds.data.map((r) => (
              <li key={r.id} className="rounded-md bg-white px-3 py-1.5 ring-1 ring-slate-200">
                <div className="flex items-center justify-between">
                  <span>{rupees(r.amount)} <Mono>{r.id}</Mono></span>
                  <StatusBadge status={r.status} />
                </div>
                {r.failureReason && <p className="mt-0.5 text-xs text-rose-700">{r.failureReason.replaceAll('_', ' ')}</p>}
              </li>
            ))}
          </ul>
        ) : <p className="text-sm text-slate-400">No refunds</p>}
      </div>
    </div>
  )
}

export default function PaymentsTable({ limit }) {
  const [open, setOpen] = useState(null)
  const { data, isLoading, error } = useQuery({ queryKey: ['payments'], queryFn: api.payments, refetchInterval: 3000 })
  const rows = limit ? data?.slice(0, limit) : data

  if (isLoading) return <p className="text-sm text-slate-500">Loading payments...</p>
  if (error) return <ErrorText error={error} />
  if (!rows?.length) return <p className="text-sm text-slate-500">No payments yet. Create one with a test card.</p>

  return (
    <div className="-mx-5 -my-5 overflow-x-auto">
      <table className="min-w-full text-sm">
        <thead className="bg-slate-50 text-left text-xs uppercase tracking-wide text-slate-500">
          <tr><th className="px-5 py-2.5 font-medium">Amount</th><th className="px-3 py-2.5 font-medium">Status</th><th className="px-3 py-2.5 font-medium">Card</th><th className="px-3 py-2.5 font-medium">Payment id</th><th className="px-5 py-2.5 text-right font-medium">Created</th></tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {rows.map((p) => (
            <Fragment key={p.id}>
              <tr className="cursor-pointer hover:bg-slate-50" onClick={() => setOpen(open === p.id ? null : p.id)}>
                <td className="px-5 py-3 font-medium tabular-nums">{rupees(p.amount)}</td>
                <td className="px-3 py-3"><StatusBadge status={p.status} /></td>
                <td className="px-3 py-3 text-slate-600">{p.cardBrand} •••• {p.cardLast4}</td>
                <td className="px-3 py-3"><Mono>{p.id}</Mono></td>
                <td className="px-5 py-3 text-right text-slate-500">{timeAgo(p.createdAt)}</td>
              </tr>
              {open === p.id && <tr><td colSpan={5} className="p-0"><PaymentDetails payment={p} /></td></tr>}
            </Fragment>
          ))}
        </tbody>
      </table>
    </div>
  )
}
