const STATUS_STYLES = {
  AUTHORIZED: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  CAPTURED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  PARTIALLY_REFUNDED: 'bg-violet-50 text-violet-700 ring-violet-600/20',
  REFUNDED: 'bg-violet-50 text-violet-700 ring-violet-600/20',
  FAILED: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  PROCESSING: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  CAPTURING: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  SUCCEEDED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  DELIVERED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  PENDING: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  DEAD: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  SKIPPED: 'bg-slate-100 text-slate-600 ring-slate-500/20',
}

export function StatusBadge({ status }) {
  const style = STATUS_STYLES[status] || 'bg-amber-50 text-amber-700 ring-amber-600/20' 
  return (
    <span className={`inline-flex items-center rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset ${style}`}>
      {status.replaceAll('_', ' ').toLowerCase()}
    </span>
  )
}

export function Card({ title, action, children, className = '' }) {
  return (
    <section className={`rounded-xl border border-slate-200 bg-white shadow-sm ${className}`}>
      {(title || action) && (
        <header className="flex items-center justify-between border-b border-slate-100 px-5 py-3">
          <h2 className="text-sm font-semibold text-slate-800">{title}</h2>
          {action}
        </header>
      )}
      <div className="p-5">{children}</div>
    </section>
  )
}

export function Button({ variant = 'primary', className = '', ...props }) {
  const styles = {
    primary: 'bg-indigo-600 text-white hover:bg-indigo-500 disabled:bg-indigo-300',
    secondary: 'bg-white text-slate-700 ring-1 ring-inset ring-slate-300 hover:bg-slate-50 disabled:text-slate-400',
    danger: 'bg-white text-rose-600 ring-1 ring-inset ring-rose-200 hover:bg-rose-50',
  }
  return (
    <button
      className={`inline-flex items-center justify-center rounded-lg px-3.5 py-2 text-sm font-medium transition disabled:cursor-not-allowed ${styles[variant]} ${className}`}
      {...props}
    />
  )
}

export function Input({ label, hint, ...props }) {
  return (
    <label className="block">
      {label && <span className="mb-1 block text-xs font-medium text-slate-600">{label}</span>}
      <input
        className="block w-full rounded-lg border-0 px-3 py-2 text-sm text-slate-900 ring-1 ring-inset ring-slate-300 placeholder:text-slate-400 focus:ring-2 focus:ring-indigo-600 focus:outline-none"
        {...props}
      />
      {hint && <span className="mt-1 block text-xs text-slate-500">{hint}</span>}
    </label>
  )
}

export function Select({ label, children, ...props }) {
  return (
    <label className="block">
      {label && <span className="mb-1 block text-xs font-medium text-slate-600">{label}</span>}
      <select
        className="block w-full rounded-lg border-0 px-3 py-2 text-sm text-slate-900 ring-1 ring-inset ring-slate-300 focus:ring-2 focus:ring-indigo-600 focus:outline-none"
        {...props}
      >
        {children}
      </select>
    </label>
  )
}

export function ErrorText({ error }) {
  if (!error) return null
  return <p className="mt-2 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700">{error.message}</p>
}

export function Mono({ children }) {
  return <span className="font-mono text-xs text-slate-600">{children}</span>
}
