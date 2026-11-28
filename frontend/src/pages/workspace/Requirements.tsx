import { useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api'
import {
  findingLabel, itemKindLabel, plural, priorityLabel, qualityLabel, requirementTypeLabel, statusLabel, techniqueLabel,
} from '../../lib/format'
import { keys, useConditions, useFindings, useRequirements } from '../../lib/queries'
import type { Finding, Priority, Requirement, ReviewStatus, TestCondition } from '../../types'
import { Check, CheckCheck, Pencil, X } from 'lucide-react'
import { Chevron, Empty, ErrorNotice, Field, Notice, PriorityTag, Skeleton, StatusBadge } from '../../components/ui'
import { Weave } from '../../components/coverage'
import { RunLauncher } from '../../components/RunLauncher'
import type { StationProps } from './Workspace'

type Filter = 'ALL' | ReviewStatus
const filters: Filter[] = ['ALL', 'NEEDS_REVIEW', 'APPROVED', 'REJECTED']

export function RequirementsStation({ projectId, runs }: StationProps) {
  const requirements = useRequirements(projectId)
  const findings = useFindings(projectId)
  const conditions = useConditions(projectId)
  const [filter, setFilter] = useState<Filter>('ALL')
  const [open, setOpen] = useState<string | null>(null)
  const queryClient = useQueryClient()

  const approveAll = useMutation({
    mutationFn: () => api(`/projects/${projectId}/requirements/approve-all`, { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) }),
  })

  const findingsByCode = useMemo(() => groupBy(findings.data ?? [], (f) => f.requirementCode ?? ''), [findings.data])
  const conditionsByCode = useMemo(() => groupBy(conditions.data ?? [], (c) => c.requirementCode), [conditions.data])

  if (requirements.isPending) return <Skeleton rows={6} label="Loading requirements" />
  if (requirements.isError) return <ErrorNotice error={requirements.error} />

  const all = requirements.data
  if (all.length === 0) {
    return (
      <div className="sheet">
        <Empty title="No requirements yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/documents`}>Go to Documents</Link>}>
          Requirements appear here after the documents are analysed. Upload a document and choose
          “Analyse documents”.
        </Empty>
      </div>
    )
  }

  const count = (status: ReviewStatus) => all.filter((r) => r.status === status).length
  const approved = count('APPROVED')
  const waiting = count('NEEDS_REVIEW')
  const shown = filter === 'ALL' ? all : all.filter((r) => r.status === filter)
  const general = findingsByCode.get('') ?? []

  return (
    <>
      <div className="page-head">
        <h1>Requirements</h1>
        <p>
          Check each requirement against the source document, fix what the analysis got wrong, then
          approve it. Test cases are designed for approved requirements only.
        </p>
      </div>

      {general.length > 0 && (
        <section className="sheet" aria-label="Findings about the documents as a whole">
          <div className="sheet-head"><h2>{plural(general.length, 'finding')} about the documents as a whole</h2></div>
          <ul className="rows">{general.map((f) => <li key={f.id} className="row"><FindingNotice projectId={projectId} finding={f} plain /></li>)}</ul>
        </section>
      )}

      <section className="sheet">
        <div className="sheet-head">
          <div className="filters" role="group" aria-label="Filter by review status">
            {filters.map((value) => (
              <button key={value} className="filter" aria-pressed={filter === value} onClick={() => setFilter(value)}>
                {value === 'ALL' ? `All ${all.length}` : `${statusLabel(value)} ${count(value)}`}
              </button>
            ))}
          </div>
          <button className="btn btn-small" disabled={waiting === 0 || approveAll.isPending} onClick={() => approveAll.mutate()}>
            <CheckCheck className="icon" aria-hidden="true" />{waiting ? `Approve the ${waiting} that need review` : 'Nothing left to review'}
          </button>
        </div>
        <ErrorNotice error={approveAll.error} />
        {shown.length === 0
          ? <p className="row soft">No requirement has this status.</p>
          : (
            <ul className="rows">
              {shown.map((requirement) => (
                <RequirementRow key={requirement.id} projectId={projectId} requirement={requirement}
                  findings={findingsByCode.get(requirement.code) ?? []}
                  conditions={conditionsByCode.get(requirement.code) ?? []}
                  open={open === requirement.id}
                  onToggle={() => setOpen(open === requirement.id ? null : requirement.id)} />
              ))}
            </ul>
          )}
      </section>

      <section className="sheet sheet-pad stack">
        <div className="prose stack-tight">
          <h2>Generate test cases</h2>
          <p className="soft">
            For each approved requirement TestLoom picks the ISTQB technique that fits it, writes out the
            coverage items (partitions, boundary values, decision rules, transitions), then writes test
            cases until every item is covered. Requirements that already have tests are left as they are.
          </p>
        </div>
        <RunLauncher projectId={projectId} label={approved ? `Generate test cases for ${plural(approved, 'requirement')}` : 'Generate test cases'}
          request={{ kind: 'GENERATE_TESTS' }} busy={runs.active} onStarted={runs.setRun}
          blocked={approved === 0 ? 'Approve at least one requirement first.' : undefined} />
      </section>
    </>
  )
}

function RequirementRow({ projectId, requirement, findings, conditions, open, onToggle }: {
  projectId: string; requirement: Requirement; findings: Finding[]; conditions: TestCondition[]
  open: boolean; onToggle: () => void
}) {
  const [editing, setEditing] = useState(false)
  const queryClient = useQueryClient()
  const patch = useMutation({
    mutationFn: (body: Partial<Requirement>) => api(`/requirements/${requirement.id}`, { method: 'PATCH', json: body }),
    onSuccess: () => {
      setEditing(false)
      return queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) })
    },
  })
  const items = conditions.flatMap((c) => c.coverageItems)
  const bodyId = `req-${requirement.id}`

  return (
    <li>
      <button className="row-toggle cols-requirement" aria-expanded={open} aria-controls={bodyId} onClick={onToggle}>
        <Chevron />
        <span className="code-id">{requirement.code}</span>
        <span className="row-title">
          {requirement.title}
          {findings.some((f) => !f.resolved) && <span className="badge badge-gap" style={{ marginLeft: 8 }}>{plural(findings.filter((f) => !f.resolved).length, 'open finding')}</span>}
        </span>
        <span className="wide tag" style={{ justifySelf: 'start' }}>{requirementTypeLabel(requirement.type)}</span>
        <span className="wide"><Weave items={items} /></span>
        <StatusBadge status={requirement.status} />
      </button>

      {open && (
        <div className="row-body stack" id={bodyId}>
          {editing
            ? <EditRequirement requirement={requirement} saving={patch.isPending} error={patch.error}
                onSave={(body) => patch.mutate(body)} onCancel={() => setEditing(false)} />
            : (
              <>
                <dl className="defs">
                  <dt>Statement</dt><dd className="break">{requirement.statement}</dd>
                  <dt>Classification</dt>
                  <dd>
                    {requirementTypeLabel(requirement.type)}
                    {requirement.qualityCharacteristic && `, ${qualityLabel(requirement.qualityCharacteristic).toLowerCase()} (ISO 25010)`}
                    {requirement.feature && `, feature “${requirement.feature}”`}
                  </dd>
                  <dt>Risk</dt>
                  <dd className="stack-tight">
                    <span><PriorityTag priority={requirement.priority} />{' '}
                      <span className="small">likelihood {priorityLabel(requirement.likelihood).toLowerCase()} × impact {priorityLabel(requirement.impact).toLowerCase()}</span></span>
                    {requirement.priorityRationale && <span className="soft">{requirement.priorityRationale}</span>}
                  </dd>
                  <dt>Source</dt><dd className="soft break">{requirement.sourceRef || 'Not stated'}</dd>
                  <dt>Acceptance criteria</dt>
                  <dd>
                    {requirement.acceptanceCriteria.length
                      ? <ul className="bullets">{requirement.acceptanceCriteria.map((c, i) => <li key={i}>{c}</li>)}</ul>
                      : <span className="soft">None stated in the document.</span>}
                  </dd>
                </dl>

                {findings.map((f) => <FindingNotice key={f.id} projectId={projectId} finding={f} />)}

                {conditions.length > 0 && (
                  <div className="stack-tight">
                    <h3>Test conditions</h3>
                    {conditions.map((condition) => (
                      <div key={condition.id} className="sheet sheet-pad stack-tight">
                        <p><span className="code-id">{condition.code}</span> {condition.description}</p>
                        <p className="small soft">{techniqueLabel(condition.technique)}. {condition.rationale}</p>
                        <ul className="stack-tight small">
                          {condition.coverageItems.map((item) => (
                            <li key={item.code} className="cluster" style={{ flexWrap: 'nowrap', alignItems: 'baseline' }}>
                              <span className={`badge ${item.covered ? 'badge-ok' : 'badge-gap'}`}>{item.covered ? 'Covered' : 'No test'}</span>
                              <span className="break"><span className="code-id">{item.code}</span> {itemKindLabel(item.kind)}: {item.description}</span>
                            </li>
                          ))}
                        </ul>
                      </div>
                    ))}
                  </div>
                )}

                <ErrorNotice error={patch.error} />
                <div className="form-actions">
                  {requirement.status !== 'APPROVED' && (
                    <button className="btn btn-primary btn-small" disabled={patch.isPending}
                      onClick={() => patch.mutate({ status: 'APPROVED' })}><Check className="icon" aria-hidden="true" />Approve</button>
                  )}
                  {requirement.status !== 'REJECTED' && (
                    <button className="btn btn-small btn-danger" disabled={patch.isPending}
                      onClick={() => patch.mutate({ status: 'REJECTED' })}><X className="icon" aria-hidden="true" />Reject</button>
                  )}
                  <button className="btn btn-small" onClick={() => setEditing(true)}><Pencil className="icon" aria-hidden="true" />Edit</button>
                </div>
              </>
            )}
        </div>
      )}
    </li>
  )
}

function EditRequirement({ requirement, saving, error, onSave, onCancel }: {
  requirement: Requirement; saving: boolean; error: unknown
  onSave: (body: Partial<Requirement>) => void; onCancel: () => void
}) {
  const [title, setTitle] = useState(requirement.title)
  const [statement, setStatement] = useState(requirement.statement)
  const [likelihood, setLikelihood] = useState<Priority>(requirement.likelihood)
  const [impact, setImpact] = useState<Priority>(requirement.impact)
  const [criteria, setCriteria] = useState(requirement.acceptanceCriteria.join('\n'))
  const id = requirement.id

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    onSave({
      title: title.trim(), statement: statement.trim(), likelihood, impact,
      acceptanceCriteria: criteria.split('\n').map((line) => line.trim()).filter(Boolean),
    })
  }

  return (
    <form className="stack" onSubmit={onSubmit}>
      <Field label="Title" htmlFor={`title-${id}`}>
        <input id={`title-${id}`} className="input" value={title} required maxLength={200} onChange={(e) => setTitle(e.target.value)} />
      </Field>
      <Field label="Statement" htmlFor={`statement-${id}`} hint="One testable behaviour, in the words of the source document where possible.">
        <textarea id={`statement-${id}`} className="textarea" value={statement} required onChange={(e) => setStatement(e.target.value)} />
      </Field>
      <div className="form-grid">
        <Field label="Likelihood of a defect" htmlFor={`likelihood-${id}`} hint="Complexity, many rules or states, integrations, unclear behaviour.">
          <select id={`likelihood-${id}`} className="select" value={likelihood} onChange={(e) => setLikelihood(e.target.value as Priority)}>
            {(['HIGH', 'MEDIUM', 'LOW'] as const).map((p) => <option key={p} value={p}>{priorityLabel(p)}</option>)}
          </select>
        </Field>
        <Field label="Impact if it fails" htmlFor={`impact-${id}`} hint="Money, legal or safety, data loss, many users, core flow.">
          <select id={`impact-${id}`} className="select" value={impact} onChange={(e) => setImpact(e.target.value as Priority)}>
            {(['HIGH', 'MEDIUM', 'LOW'] as const).map((p) => <option key={p} value={p}>{priorityLabel(p)}</option>)}
          </select>
        </Field>
        <p className="small soft" aria-live="polite">Risk level: <strong>{priorityLabel(riskLevel(likelihood, impact))}</strong> (likelihood × impact)</p>
      </div>
      <Field label="Acceptance criteria" htmlFor={`criteria-${id}`} hint="One per line.">
        <textarea id={`criteria-${id}`} className="textarea" value={criteria} onChange={(e) => setCriteria(e.target.value)} />
      </Field>
      <ErrorNotice error={error} />
      <div className="form-actions">
        <button className="btn btn-primary btn-small" disabled={saving}>Save changes</button>
        <button type="button" className="btn btn-quiet btn-small" onClick={onCancel}>Cancel</button>
      </div>
    </form>
  )
}

const weight: Record<Priority, number> = { HIGH: 3, MEDIUM: 2, LOW: 1 }
/** Same rule as the server (core/risk/RiskLevel): 6 or more high, 3 to 4 medium, else low. */
export function riskLevel(likelihood: Priority, impact: Priority): Priority {
  const score = weight[likelihood] * weight[impact]
  return score >= 6 ? 'HIGH' : score >= 3 ? 'MEDIUM' : 'LOW'
}

function FindingNotice({ projectId, finding, plain }: { projectId: string; finding: Finding; plain?: boolean }) {
  const queryClient = useQueryClient()
  const resolve = useMutation({
    mutationFn: (resolved: boolean) => api(`/findings/${finding.id}`, { method: 'PATCH', json: { resolved } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) }),
  })
  const body = (
    <div className="spread" style={{ alignItems: 'flex-start', gap: 12 }}>
      <FindingText finding={finding} />
      <button className="btn btn-small btn-quiet" disabled={resolve.isPending} onClick={() => resolve.mutate(!finding.resolved)}>
        {finding.resolved ? 'Reopen' : 'Mark resolved'}
      </button>
    </div>
  )
  return (
    <>
      {plain ? body : <Notice tone={finding.resolved ? 'info' : 'gap'}>{body}</Notice>}
      <ErrorNotice error={resolve.error} />
    </>
  )
}

function FindingText({ finding }: { finding: Finding }) {
  return (
    <div className="stack-tight small">
      <p>
        <span className={`badge ${finding.resolved ? 'badge-ok' : finding.severity === 'HIGH' ? 'badge-gap' : ''}`}>
          {finding.resolved ? 'Resolved' : `${priorityLabel(finding.severity)} severity`}
        </span>{' '}
        <strong style={{ display: 'inline' }}>{findingLabel(finding.category)}.</strong> {finding.description}
      </p>
      {finding.suggestion && <p className="soft">Suggested fix: {finding.suggestion}</p>}
    </div>
  )
}

function groupBy<T>(list: T[], key: (item: T) => string): Map<string, T[]> {
  const groups = new Map<string, T[]>()
  for (const item of list) groups.set(key(item), [...(groups.get(key(item)) ?? []), item])
  return groups
}
