import { useState, type FormEvent, type ReactNode } from 'react'
import { Check, MessageSquarePlus, Trash2 } from 'lucide-react'
import { api } from '../api'
import { groupBy } from '../lib/collections'
import { plural } from '../lib/format'
import { useProjectMutation } from '../lib/queries'
import type { RunController } from '../lib/useRun'
import type { RunKind, WorkflowComment, WorkflowDraft, WorkflowStage } from '../types'
import { ErrorNotice, Notice } from './ui'
import { RunLauncher, useRunStarter } from './RunLauncher'

/** Comments grouped by the item they are about; the whole-draft ones under ''. */
export const commentsByTarget = (comments: WorkflowComment[]) => groupBy(comments, (c) => c.targetId ?? '')

export const openCount = (comments: WorkflowComment[]) => comments.filter((c) => c.status === 'OPEN').length

/**
 * The review bar of a draft: where it stands, and the two ways forward. Open comments go to the model, which
 * returns a new version; a draft with no open comments can be approved.
 */
export function ReviewBar({ projectId, stage, draft, runs, reviseKind, what, blocked, then, children }: {
  projectId: string; stage: WorkflowStage; draft: WorkflowDraft<unknown>; runs: RunController
  reviseKind: RunKind; what: string
  /** Why approval is not possible yet, beyond open comments. */
  blocked?: string
  /** A run that approving starts straight away, and what to do once it has started. */
  then?: { label: string; kind: RunKind; onStarted: () => void }
  children?: ReactNode
}) {
  const open = openCount(draft.comments)
  const approve = useProjectMutation(projectId, () => api(`/projects/${projectId}/workflow/${stage}/approve`, { method: 'POST' }))
  const { keyId, start } = useRunStarter(projectId, (run) => { runs.setRun(run); then?.onStarted() })
  // Without an AI key the run cannot start, so approving is all the button offers.
  const next = keyId ? then : undefined
  const approved = draft.status === 'APPROVED'
  const reason = open ? `Apply or withdraw the ${plural(open, 'open comment')} first.` : blocked

  return (
    <section className="sheet sheet-pad stack review-bar" aria-label={`Review the ${what}`}>
      <div className="spread">
        <div className="cluster">
          <span className={`badge ${approved ? 'badge-thread' : 'badge-gap'}`}>{approved ? 'Approved' : 'Draft'}</span>
          <span className="small soft">Version {draft.version}</span>
          {open > 0 && <span className="small">{plural(open, 'open comment')}</span>}
        </div>
        {!approved && (
          <button className="btn btn-primary" disabled={!!reason || approve.isPending || start.isPending || runs.active}
            aria-busy={approve.isPending || start.isPending}
            onClick={() => approve.mutate(undefined, { onSuccess: () => { if (next) start.mutate({ kind: next.kind }) } })}>
            <Check className="icon" aria-hidden="true" />{next?.label ?? `Approve the ${what}`}
          </button>
        )}
      </div>
      {!approved && reason && <p className="small soft">{reason}</p>}
      <ErrorNotice error={approve.error ?? start.error} />
      {children}
      {open > 0 && (
        <div className="stack-tight">
          <p className="small soft">
            Send your comments to the AI. It edits, adds or removes what you asked for, answers each comment, and
            gives you a new version to review.
          </p>
          <RunLauncher projectId={projectId} label={`Apply ${plural(open, 'comment')}`} request={{ kind: reviseKind }}
            busy={runs.active} onStarted={runs.setRun} />
        </div>
      )}
    </section>
  )
}

/** Comments on one item, and the form to add one. */
export function Comments({ projectId, stage, targetId, label, comments }: {
  projectId: string; stage: WorkflowStage; targetId: string | null; label: string; comments: WorkflowComment[]
}) {
  const [writing, setWriting] = useState(false)
  const [body, setBody] = useState('')
  const add = useProjectMutation(projectId,
    (text: string) => api(`/projects/${projectId}/workflow/${stage}/comments`, { method: 'POST', json: { targetId, body: text } }),
    () => { setBody(''); setWriting(false) })
  const fieldId = `comment-${stage}-${targetId ?? 'all'}`

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (body.trim()) add.mutate(body.trim())
  }

  return (
    <div className="comments stack-tight">
      {comments.length > 0 && (
        <ul className="comment-list">
          {comments.map((c) => <CommentItem key={c.id} projectId={projectId} comment={c} />)}
        </ul>
      )}
      {writing
        ? (
          <form className="stack-tight" onSubmit={submit}>
            <label htmlFor={fieldId} className="small">Comment on {label}</label>
            <textarea id={fieldId} className="textarea" value={body} autoFocus maxLength={4000}
              placeholder="What should change? Ask for an edit, an addition, a removal, or write the exact text you want."
              onChange={(e) => setBody(e.target.value)} />
            <div className="form-actions">
              <button className="btn btn-small btn-primary" disabled={!body.trim() || add.isPending} aria-busy={add.isPending}>Add comment</button>
              <button type="button" className="btn btn-small btn-quiet" onClick={() => setWriting(false)}>Cancel</button>
            </div>
            <ErrorNotice error={add.error} />
          </form>
        )
        : (
          <button className="btn btn-small btn-quiet comment-add" onClick={() => setWriting(true)}
            aria-label={`Comment on ${label}`}>
            <MessageSquarePlus className="icon" aria-hidden="true" />Comment
          </button>
        )}
    </div>
  )
}

function CommentItem({ projectId, comment }: { projectId: string; comment: WorkflowComment }) {
  const withdraw = useProjectMutation(projectId,
    () => api(`/projects/${projectId}/workflow/comments/${comment.id}`, { method: 'DELETE' }))
  const open = comment.status === 'OPEN'
  return (
    <li className={`comment ${open ? 'comment-open' : 'comment-applied'}`}>
      <div className="spread">
        <span className={`badge ${open ? 'badge-gap' : 'badge-ok'}`}>{open ? 'Open' : `Applied in version ${comment.appliedVersion}`}</span>
        {open && (
          <button className="btn btn-small btn-quiet" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>
            <Trash2 className="icon" aria-hidden="true" />Withdraw
          </button>
        )}
      </div>
      <p className="break">{comment.body}</p>
      {comment.resolution && <p className="small soft break"><strong>AI:</strong> {comment.resolution}</p>}
      <ErrorNotice error={withdraw.error} />
    </li>
  )
}

/** Shown when a stage has never been drafted. */
export function FirstDraft({ title, children, action }: { title: string; children: ReactNode; action: ReactNode }) {
  return (
    <section className="sheet sheet-pad stack">
      <div className="prose stack-tight">
        <h2>{title}</h2>
        <p className="soft">{children}</p>
      </div>
      {action}
    </section>
  )
}

export function StaleNotice({ children }: { children: ReactNode }) {
  return <Notice tone="gap" title="The analysis changed after this plan was drafted.">{children}</Notice>
}
