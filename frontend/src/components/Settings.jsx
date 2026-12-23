import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, BANK_URL, timeAgo } from '../api'
import { Button, Card, ErrorText, Input, Mono } from './ui'

export default function Settings({ merchant }) {
  const queryClient = useQueryClient()
  const [url, setUrl] = useState(merchant.webhookUrl || `${BANK_URL}/test-merchant/webhook`)
  const keys = useQuery({ queryKey: ['apiKeys'], queryFn: api.apiKeys })
  const save = useMutation({
    mutationFn: () => api.setWebhook(url),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['me'] }),
  })

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <Card title="Webhook endpoint">
        <form onSubmit={(e) => { e.preventDefault(); save.mutate() }} className="space-y-4">
          <Input label="URL" value={url} onChange={(e) => setUrl(e.target.value)}
            hint="The default points at the bank-simulator's test merchant, which rejects ~30% of deliveries on purpose so you can watch retries." />
          <Button disabled={save.isPending}>Save</Button>
        </form>
        <ErrorText error={save.error} />
        {save.data && (
          <div className="mt-4 text-sm">
            <p className="text-slate-600">Signing secret (verify the <Mono>X-PayFlow-Signature</Mono> header with it):</p>
            <div className="mt-2 break-all rounded-lg bg-slate-900 p-3 font-mono text-xs text-emerald-300">{save.data.secret}</div>
          </div>
        )}
      </Card>
      <Card title="API keys">
        <p className="mb-3 text-sm text-slate-600">Only a SHA-256 hash of each key is stored, so a key can never be shown again.</p>
        <ErrorText error={keys.error} />
        <ul className="divide-y divide-slate-100 text-sm">
          {keys.data?.map((k) => (
            <li key={k.keyId} className="flex items-center justify-between py-2">
              <Mono>{k.prefix}••••••••</Mono>
              <span className="text-slate-500">{k.active ? 'active' : 'revoked'} · {timeAgo(k.createdAt)}</span>
            </li>
          ))}
        </ul>
      </Card>
    </div>
  )
}
