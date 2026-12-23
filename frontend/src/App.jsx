import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api, clearApiKey, getApiKey, rupees } from './api'
import AuthScreen from './components/AuthScreen'
import NewPaymentForm from './components/NewPaymentForm'
import PaymentsTable from './components/PaymentsTable'
import Settings from './components/Settings'
import WebhooksTable from './components/WebhooksTable'
import { Card } from './components/ui'

const TABS = ['Overview', 'Payments', 'Webhooks', 'Settings']

function Stat({ label, value, sub }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
      <p className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className="mt-2 text-2xl font-semibold tabular-nums">{value}</p>
      {sub && <p className="mt-1 text-xs text-slate-500">{sub}</p>}
    </div>
  )
}

function Overview({ merchant }) {
  const balance = useQuery({ queryKey: ['balance', merchant.merchantId], queryFn: () => api.balance(merchant.merchantId), refetchInterval: 3000 })
  const payments = useQuery({ queryKey: ['payments'], queryFn: api.payments, refetchInterval: 3000 })
  const ledger = useQuery({ queryKey: ['ledger'], queryFn: api.verifyLedger, refetchInterval: 5000 })

  const list = payments.data || []
  const volume = list.reduce((sum, p) => sum + p.capturedAmount, 0)
  const succeeded = list.filter((p) => p.status !== 'FAILED').length

  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Available balance" value={rupees(balance.data?.available ?? 0)} sub="after the 2% platform fee" />
        <Stat label="Held for refunds" value={rupees(balance.data?.refundHold ?? 0)} sub="refunds still in progress" />
        <Stat label="Captured volume" value={rupees(volume)} sub="last 50 payments" />
        <Stat label="Success rate" value={list.length ? `${Math.round((100 * succeeded) / list.length)}%` : '-'} sub={`${list.length} recent payments`} />
      </div>
      <div className="grid gap-6 lg:grid-cols-5">
        <Card title="New test payment" className="lg:col-span-2"><NewPaymentForm /></Card>
        <Card
          title="Recent payments"
          className="lg:col-span-3"
          action={ledger.data && (
            <span className={`text-xs font-medium ${ledger.data.consistent ? 'text-emerald-700' : 'text-rose-700'}`}>
              {ledger.data.consistent ? '● Ledger balanced' : '● Ledger inconsistent'}
            </span>
          )}
        >
          <PaymentsTable limit={6} />
        </Card>
      </div>
    </div>
  )
}

export default function App() {
  const queryClient = useQueryClient()
  const [loggedIn, setLoggedIn] = useState(Boolean(getApiKey()))
  const [tab, setTab] = useState('Overview')
  const me = useQuery({ queryKey: ['me'], queryFn: api.me, enabled: loggedIn })

  if (!loggedIn || me.error?.status === 401) {
    return <AuthScreen onLogin={() => { queryClient.clear(); setLoggedIn(true) }} />
  }

  function logout() {
    clearApiKey()
    queryClient.clear()
    setLoggedIn(false)
  }

  return (
    <div className="min-h-screen">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-3">
          <div className="flex items-center gap-3">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-600 text-sm font-bold text-white">P</div>
            <span className="font-semibold">PayFlow</span>
            <span className="rounded-md bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800">Test mode</span>
          </div>
          <div className="flex items-center gap-4 text-sm">
            <span className="text-slate-600">{me.data?.name}</span>
            <button onClick={logout} className="text-slate-500 hover:text-slate-900">Sign out</button>
          </div>
        </div>
        <nav className="mx-auto flex max-w-6xl gap-6 px-6">
          {TABS.map((t) => (
            <button key={t} onClick={() => setTab(t)}
              className={`border-b-2 pb-2.5 text-sm font-medium ${tab === t ? 'border-indigo-600 text-indigo-700' : 'border-transparent text-slate-500 hover:text-slate-800'}`}>
              {t}
            </button>
          ))}
        </nav>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-8">
        {me.isLoading && <p className="text-sm text-slate-500">Loading...</p>}
        {me.error && me.error.status !== 401 && (
          <p className="rounded-lg bg-rose-50 p-4 text-sm text-rose-700">Can't reach the services. Are all 5 running? ({me.error.message})</p>
        )}
        {me.data && (
          <>
            {tab === 'Overview' && <Overview merchant={me.data} />}
            {tab === 'Payments' && <Card title="Payments (click a row for capture, refunds and SAGA progress)"><PaymentsTable /></Card>}
            {tab === 'Webhooks' && <Card title="Webhook deliveries"><WebhooksTable /></Card>}
            {tab === 'Settings' && <Settings merchant={me.data} />}
          </>
        )}
      </main>
    </div>
  )
}
