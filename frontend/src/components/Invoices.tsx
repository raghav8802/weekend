import { useEffect, useRef, useState } from 'react'
import { download, type InvoiceSummary } from '../api'
import { inr, prettyDateTime } from '../format'
import { Icon } from './Icon'

/** A list of our tax invoices with a PDF download for each. pdfPath turns an invoice id into its URL. */
export function InvoiceList({
  load,
  pdfPath,
  empty = 'No invoices yet.',
}: {
  load: () => Promise<InvoiceSummary[]>
  pdfPath: (id: string) => string
  empty?: string
}) {
  const [rows, setRows] = useState<InvoiceSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  // Load once: callers often pass an inline function.
  const loader = useRef(load)
  useEffect(() => {
    loader.current().then(setRows).catch((e: Error) => setError(e.message))
  }, [])
  if (error) return <p className="alert alert-error">{error}</p>
  if (!rows) return <p className="muted">Loading…</p>
  if (rows.length === 0) return <p className="muted">{empty}</p>
  return (
    <ul className="list">
      {rows.map((i) => (
        <li key={i.id}>
          <span>
            {i.description}
            <span className="muted small"> · {i.number} · {prettyDateTime(i.issuedAt)}</span>
          </span>
          <span className="row">
            <strong>{inr(i.total)}</strong>
            <button
              type="button"
              className="btn btn-ghost btn-sm"
              aria-label={`Download invoice ${i.number}`}
              onClick={() => download(pdfPath(i.id), `invoice-${i.number.replace(/\//g, '-')}.pdf`).catch((e: Error) => setError(e.message))}
            >
              <Icon name="download" size={16} /> PDF
            </button>
          </span>
        </li>
      ))}
    </ul>
  )
}

/** Last 12 months, newest first, as YYYY-MM. */
export function recentMonths(n = 12): string[] {
  const out: string[] = []
  const now = new Date()
  for (let i = 0; i < n; i++) {
    const d = new Date(now.getFullYear(), now.getMonth() - i, 1)
    out.push(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`)
  }
  return out
}

export function monthLabel(ym: string): string {
  const [y, m] = ym.split('-').map(Number)
  return new Date(y, m - 1, 1).toLocaleDateString('en-IN', { month: 'long', year: 'numeric' })
}
