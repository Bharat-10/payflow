import { useState } from 'react'
import { api, setApiKey } from '../api'
import { Button, Card, ErrorText, Input } from './ui'

export default function AuthScreen({ onLogin }) {
  const [mode, setMode] = useState('signup')
  const [name, setName] = useState('Demo Store')
  const [email, setEmail] = useState('')
  const [key, setKey] = useState('')
  const [created, setCreated] = useState(null)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)

  async function signup(e) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const { data } = await api.signup(name, email || `store${Date.now()}@payflow.dev`)
      setCreated(data)
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  async function login(apiKey) {
    setBusy(true)
    setError(null)
    setApiKey(apiKey.trim())
    try {
      await api.me()
      onLogin()
    } catch (err) {
      setError(err.status === 401 ? new Error('That API key is not valid.') : err)
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <div className="w-full max-w-md">
        <div className="mb-8 text-center">
          <div className="mx-auto mb-3 flex h-11 w-11 items-center justify-center rounded-xl bg-indigo-600 text-lg font-bold text-white">P</div>
          <h1 className="text-2xl font-semibold tracking-tight">PayFlow Dashboard</h1>
          <p className="mt-1 text-sm text-slate-500">Test-mode merchant console for the PayFlow gateway</p>
        </div>

        {created ? (
          <Card title="Your API key">
            <p className="text-sm text-slate-600">This key is shown <b>only once</b>. PayFlow stores just its SHA-256 hash.</p>
            <div className="mt-3 break-all rounded-lg bg-slate-900 p-3 font-mono text-xs text-emerald-300">{created.apiKey}</div>
            <div className="mt-4 flex gap-2">
              <Button variant="secondary" onClick={() => navigator.clipboard.writeText(created.apiKey)}>Copy</Button>
              <Button className="flex-1" onClick={() => login(created.apiKey)} disabled={busy}>Open dashboard</Button>
            </div>
          </Card>
        ) : (
          <Card>
            <div className="mb-5 grid grid-cols-2 rounded-lg bg-slate-100 p-1 text-sm font-medium">
              {[['signup', 'Create test merchant'], ['login', 'I have an API key']].map(([id, label]) => (
                <button key={id} onClick={() => { setMode(id); setError(null) }}
                  className={`rounded-md py-1.5 ${mode === id ? 'bg-white shadow-sm' : 'text-slate-500'}`}>{label}</button>
              ))}
            </div>
            {mode === 'signup' ? (
              <form onSubmit={signup} className="space-y-4">
                <Input label="Business name" value={name} onChange={(e) => setName(e.target.value)} required />
                <Input label="Email" type="email" value={email} onChange={(e) => setEmail(e.target.value)}
                  placeholder="optional, a random one is used if empty" />
                <Button className="w-full" disabled={busy}>{busy ? 'Creating...' : 'Create merchant'}</Button>
              </form>
            ) : (
              <form onSubmit={(e) => { e.preventDefault(); login(key) }} className="space-y-4">
                <Input label="Secret API key" value={key} onChange={(e) => setKey(e.target.value)} placeholder="sk_test_..." required />
                <Button className="w-full" disabled={busy}>{busy ? 'Checking...' : 'Sign in'}</Button>
              </form>
            )}
            <ErrorText error={error} />
          </Card>
        )}
      </div>
    </div>
  )
}
