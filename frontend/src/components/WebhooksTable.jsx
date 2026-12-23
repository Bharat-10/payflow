import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, timeAgo } from '../api'
import { Button, ErrorText, Mono, Select, StatusBadge } from './ui'

export default function WebhooksTable() {
  const queryClient = useQueryClient()
  const [status, setStatus] = useState('')
  const { data, isLoading, error } = useQuery({
    queryKey: ['deliveries', status],
    queryFn: () => api.deliveries(status),
    refetchInterval: 3000,
  })
  const replay = useMutation({
    mutationFn: api.replay,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['deliveries'] }),
  })

  return (
    <div className="space-y-4">
      <div className="flex items-end justify-between gap-4">
        <p className="max-w-xl text-sm text-slate-600">
          Every payment and refund event is sent to your webhook URL, signed with HMAC-SHA256. Failed deliveries are retried
          with exponential backoff (2s, 4s, 8s...) and go <b>dead</b> after 6 attempts.
        </p>
        <div className="w-44">
          <Select label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All</option>
            <option value="PENDING">Pending</option>
            <option value="DELIVERED">Delivered</option>
            <option value="DEAD">Dead</option>
            <option value="SKIPPED">Skipped</option>
          </Select>
        </div>
      </div>
      {isLoading && <p className="text-sm text-slate-500">Loading...</p>}
      <ErrorText error={error || replay.error} />
      {data && !data.length && <p className="text-sm text-slate-500">No webhook deliveries yet. Set a webhook URL in Settings, then make a payment.</p>}
      {data?.length > 0 && (
        <div className="overflow-x-auto rounded-lg ring-1 ring-slate-200">
          <table className="min-w-full text-sm">
            <thead className="bg-slate-50 text-left text-xs uppercase tracking-wide text-slate-500">
              <tr><th className="px-4 py-2.5 font-medium">Event</th><th className="px-3 py-2.5 font-medium">Status</th><th className="px-3 py-2.5 font-medium">Attempts</th><th className="px-3 py-2.5 font-medium">Last response</th><th className="px-3 py-2.5 font-medium">Created</th><th className="px-4 py-2.5" /></tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {data.map((d) => (
                <tr key={d.id}>
                  <td className="px-4 py-2.5"><div className="font-medium">{d.eventType}</div><Mono>{d.eventId}</Mono></td>
                  <td className="px-3 py-2.5"><StatusBadge status={d.status} /></td>
                  <td className="px-3 py-2.5 tabular-nums">{d.attempts}</td>
                  <td className="px-3 py-2.5 text-slate-600">{d.lastStatusCode ? `HTTP ${d.lastStatusCode}` : d.lastError || '-'}</td>
                  <td className="px-3 py-2.5 text-slate-500">{timeAgo(d.createdAt)}</td>
                  <td className="px-4 py-2.5 text-right">
                    {d.status !== 'PENDING' && (
                      <Button variant="secondary" className="px-2.5 py-1 text-xs" onClick={() => replay.mutate(d.id)}>Replay</Button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
