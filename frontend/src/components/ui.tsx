import { useEffect, useRef, type ReactNode } from 'react'
import { Check, Download, Pencil, X } from 'lucide-react'
import type { Priority, ReviewStatus } from '../types'
import { downloadText } from '../lib/download'
import { priorityLabel, statusLabel } from '../lib/format'
import { CircleAlert, CircleCheck, Info, TriangleAlert, type LucideIcon } from 'lucide-react'

export function Wordmark() {
  return (
    <>
      <svg width="22" height="22" viewBox="0 0 22 22" aria-hidden="true">
        <path d="M4 1v20M11 1v20M18 1v20" stroke="currentColor" strokeWidth="2" opacity="0.5" />
        <path d="M1 5h7m6 0h7M1 11h3m4 0h6m4 0h3M1 17h7m6 0h7" stroke="currentColor" strokeWidth="3" />
      </svg>
      TestLoom
    </>
  )
}

/** Placeholder rows shaped like the content that is loading, so nothing jumps when it arrives. */
export function Skeleton({ rows = 5, label }: { rows?: number; label: string }) {
  return (
    <div className="sheet skeleton" role="status" aria-busy="true">
      <span className="visually-hidden">{label}</span>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="skeleton-row" aria-hidden="true">
          <span className="skeleton-bar" style={{ width: 56 }} />
          <span className="skeleton-bar" style={{ width: `${46 + ((i * 17) % 34)}%` }} />
          <span className="skeleton-bar skeleton-pill" />
        </div>
      ))}
    </div>
  )
}

export function Loading({ label = 'Loading' }: { label?: string }) {
  return (
    <div className="loading" role="status">
      <span className="spinner" aria-hidden="true" />
      {label}
    </div>
  )
}

type Tone = 'info' | 'ok' | 'gap' | 'bad'
const toneIcon = { info: Info, ok: CircleCheck, gap: TriangleAlert, bad: CircleAlert } satisfies Record<Tone, LucideIcon>
export function Notice({ tone = 'info', title, children }: { tone?: Tone; title?: string; children?: ReactNode }) {
  const Icon = toneIcon[tone]
  return (
    <div className={`notice${tone === 'info' ? '' : ` notice-${tone}`}`} role={tone === 'bad' ? 'alert' : undefined}>
      <Icon className="icon notice-icon" aria-hidden="true" />
      <div>
        {title && <strong>{title}</strong>}
        {children}
      </div>
    </div>
  )
}

/** Shows a failed request. The API client already produces messages meant for people. */
export function ErrorNotice({ error, title }: { error: unknown; title?: string }) {
  if (!error) return null
  return <Notice tone="bad" title={title}>{error instanceof Error ? error.message : 'Something went wrong.'}</Notice>
}

export function Empty({ title, children, action }: { title: string; children: ReactNode; action?: ReactNode }) {
  return (
    <div className="empty">
      <h2>{title}</h2>
      <p>{children}</p>
      {action}
    </div>
  )
}

export function Field({ label, hint, error, htmlFor, children }: {
  label: string; hint?: string; error?: string; htmlFor: string; children: ReactNode
}) {
  return (
    <div className="field">
      <label htmlFor={htmlFor}>{label}</label>
      {children}
      {hint && <span className="field-hint" id={`${htmlFor}-hint`}>{hint}</span>}
      {error && <span className="field-error">{error}</span>}
    </div>
  )
}

const statusTone: Record<ReviewStatus, string> = { NEEDS_REVIEW: 'badge-gap', APPROVED: 'badge-thread', REJECTED: 'badge-bad' }
export const StatusBadge = ({ status }: { status: ReviewStatus }) => (
  <span className={`badge ${statusTone[status]}`}>{statusLabel(status)}</span>
)

/** Approve, reject and edit buttons shared by requirements and test cases. */
export function ReviewActions({ status, busy, onReview, onEdit }: {
  status: ReviewStatus; busy: boolean; onReview: (status: ReviewStatus) => void; onEdit: () => void
}) {
  return (
    <div className="form-actions">
      {status !== 'APPROVED' && (
        <button className="btn btn-primary btn-small" disabled={busy}
          onClick={() => onReview('APPROVED')}><Check className="icon" aria-hidden="true" />Approve</button>
      )}
      {status !== 'REJECTED' && (
        <button className="btn btn-small btn-danger" disabled={busy}
          onClick={() => onReview('REJECTED')}><X className="icon" aria-hidden="true" />Reject</button>
      )}
      <button className="btn btn-small" onClick={onEdit}><Pencil className="icon" aria-hidden="true" />Edit</button>
    </div>
  )
}

/** Saves Markdown the page already has, such as the test plan or the report. */
export const DownloadMarkdown = ({ filename, markdown }: { filename: string; markdown: string }) => (
  <button className="btn btn-small" onClick={() => downloadText(filename, markdown)}>
    <Download className="icon" aria-hidden="true" />Download as Markdown
  </button>
)

export const PriorityTag = ({ priority }: { priority: Priority }) => (
  <span className="tag">{priorityLabel(priority)} risk</span>
)

export const Chevron = () => (
  <svg className="chevron" viewBox="0 0 10 10" aria-hidden="true">
    <path d="M3 1l4 4-4 4" fill="none" stroke="currentColor" strokeWidth="1.8" />
  </svg>
)

export function ConfirmDialog({ open, title, body, confirmLabel, busy, onConfirm, onCancel }: {
  open: boolean; title: string; body: string; confirmLabel: string; busy?: boolean
  onConfirm: () => void; onCancel: () => void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (open && !dialog.open) dialog.showModal()
    if (!open && dialog.open) dialog.close()
  }, [open])
  return (
    <dialog ref={ref} className="confirm" onClose={onCancel} aria-labelledby="confirm-title">
      <div className="stack">
        <h2 id="confirm-title">{title}</h2>
        <p className="soft">{body}</p>
        <div className="form-actions">
          <button className="btn btn-danger" onClick={onConfirm} disabled={busy}>{confirmLabel}</button>
          <button className="btn btn-quiet" onClick={onCancel}>Cancel</button>
        </div>
      </div>
    </dialog>
  )
}
