import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api'
import { executionLabel, plural, statusLabel, techniqueLabel } from '../../lib/format'
import { keys, useSuites, useTestCases } from '../../lib/queries'
import type { ExecutionStatus, ReviewStatus, Technique, TestCase, TestStep } from '../../types'
import { Check, CheckCheck, FileSpreadsheet, Pencil, Plus, Trash2, X } from 'lucide-react'
import { Chevron, Empty, ErrorNotice, Field, PriorityTag, Skeleton, StatusBadge } from '../../components/ui'
import type { StationProps } from './Workspace'

export function TestsStation({ projectId }: StationProps) {
  const suites = useSuites(projectId)
  const testCases = useTestCases(projectId)
  const [suiteId, setSuiteId] = useState<string | null>(null)
  const [technique, setTechnique] = useState<Technique | 'ALL'>('ALL')
  const [status, setStatus] = useState<ReviewStatus | 'ALL'>('ALL')
  const [open, setOpen] = useState<string | null>(null)
  const queryClient = useQueryClient()

  const approveAll = useMutation({
    mutationFn: () => api(`/projects/${projectId}/test-cases/approve-all`, { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) }),
  })

  if (testCases.isPending || suites.isPending) return <Skeleton rows={6} label="Loading test cases" />
  if (testCases.isError || suites.isError) return <ErrorNotice error={testCases.error ?? suites.error} />

  const all = testCases.data
  if (all.length === 0) {
    return (
      <div className="sheet">
        <Empty title="No test cases yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/requirements`}>Go to Requirements</Link>}>
          Approve the requirements, then choose “Generate test cases”. The suites and their test cases appear here.
        </Empty>
      </div>
    )
  }

  const techniques = [...new Set(all.map((t) => t.technique))]
  const waiting = all.filter((t) => t.status === 'NEEDS_REVIEW').length
  const shown = all.filter((t) =>
    (suiteId === null || t.suiteId === suiteId) &&
    (technique === 'ALL' || t.technique === technique) &&
    (status === 'ALL' || t.status === status))

  return (
    <>
      <div className="page-head spread" style={{ alignItems: 'flex-start' }}>
        <div>
          <h1>Test cases</h1>
          <p>Read each test case as if you were about to run it. Edit what is wrong, then approve it.</p>
        </div>
        <div className="form-actions">
          <a className="btn btn-small" href={`/api/projects/${projectId}/export.csv`} download><FileSpreadsheet className="icon" aria-hidden="true" />Export CSV</a>
          <a className="btn btn-small" href={`/api/projects/${projectId}/export.xlsx`} download><FileSpreadsheet className="icon" aria-hidden="true" />Export Excel</a>
        </div>
      </div>

      <section className="sheet">
        <div className="sheet-head">
          <div className="form-actions">
            <label className="cluster small soft" htmlFor="filter-technique">
              Technique
              <select id="filter-technique" className="select" style={{ width: 'auto' }} value={technique}
                onChange={(e) => setTechnique(e.target.value as Technique | 'ALL')}>
                <option value="ALL">All techniques</option>
                {techniques.map((t) => <option key={t} value={t}>{techniqueLabel(t)}</option>)}
              </select>
            </label>
            <label className="cluster small soft" htmlFor="filter-status">
              Status
              <select id="filter-status" className="select" style={{ width: 'auto' }} value={status}
                onChange={(e) => setStatus(e.target.value as ReviewStatus | 'ALL')}>
                <option value="ALL">Any status</option>
                {(['NEEDS_REVIEW', 'APPROVED', 'REJECTED'] as const).map((s) => <option key={s} value={s}>{statusLabel(s)}</option>)}
              </select>
            </label>
          </div>
          <button className="btn btn-small" disabled={waiting === 0 || approveAll.isPending} onClick={() => approveAll.mutate()}>
            <CheckCheck className="icon" aria-hidden="true" />{waiting ? `Approve the ${waiting} that need review` : 'Nothing left to review'}
          </button>
        </div>
        <ErrorNotice error={approveAll.error} />

        <div className="split">
          <nav className="split-side" aria-label="Test suites">
            <span className="side-group">Suites</span>
            <button className="side-item" aria-pressed={suiteId === null} onClick={() => setSuiteId(null)}>
              All suites <span>{all.length}</span>
            </button>
            {suites.data.map((suite) => (
              <button key={suite.id} className="side-item" aria-pressed={suiteId === suite.id}
                title={suite.description} onClick={() => setSuiteId(suite.id)}>
                {suite.name} <span>{suite.caseCount}</span>
              </button>
            ))}
          </nav>
          {shown.length === 0
            ? <p className="row soft">No test case matches these filters.</p>
            : (
              <ul className="rows">
                {shown.map((testCase) => (
                  <CaseRow key={testCase.id} projectId={projectId} testCase={testCase} open={open === testCase.id}
                    onToggle={() => setOpen(open === testCase.id ? null : testCase.id)} />
                ))}
              </ul>
            )}
        </div>
      </section>
      <p className="small soft">Showing {shown.length} of {plural(all.length, 'test case')}.</p>
    </>
  )
}

function CaseRow({ projectId, testCase, open, onToggle }: {
  projectId: string; testCase: TestCase; open: boolean; onToggle: () => void
}) {
  const [editing, setEditing] = useState(false)
  const queryClient = useQueryClient()
  const patch = useMutation({
    mutationFn: (body: Partial<TestCase>) => api(`/test-cases/${testCase.id}`, { method: 'PATCH', json: body }),
    onSuccess: () => {
      setEditing(false)
      return queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) })
    },
  })
  const bodyId = `case-${testCase.id}`

  return (
    <li>
      <button className="row-toggle cols-case" aria-expanded={open} aria-controls={bodyId} onClick={onToggle}>
        <Chevron />
        <span className="code-id">{testCase.code}</span>
        <span className="row-title">
          {testCase.title}
          <span className="small soft" style={{ display: 'block', fontWeight: 400 }}>{techniqueLabel(testCase.technique)}</span>
        </span>
        <span className="wide tag" style={{ justifySelf: 'start' }}>{testCase.polarity === 'NEGATIVE' ? 'Negative' : 'Positive'}</span>
        <span className="cluster" style={{ gap: 6, justifyContent: 'flex-end' }}>
          {testCase.executionStatus !== 'NOT_RUN' && (
            <span className={`badge ${testCase.executionStatus === 'PASSED' ? 'badge-ok' : 'badge-gap'}`}>{executionLabel(testCase.executionStatus)}</span>
          )}
          <StatusBadge status={testCase.status} />
        </span>
      </button>

      {open && (
        <div className="row-body stack" id={bodyId}>
          {editing
            ? <EditCase testCase={testCase} saving={patch.isPending} error={patch.error}
                onSave={(body) => patch.mutate(body)} onCancel={() => setEditing(false)} />
            : (
              <>
                <dl className="defs">
                  <dt>Objective</dt><dd className="break">{testCase.objective}</dd>
                  <dt>Preconditions</dt><dd className="break">{testCase.preconditions || 'None'}</dd>
                  <dt>Postconditions</dt><dd className="break">{testCase.postconditions || 'None'}</dd>
                  <dt>Covers</dt>
                  <dd className="cluster">
                    {testCase.requirementCodes.map((code) => <span key={code} className="tag">{code}</span>)}
                    {testCase.coverageItemCodes.map((code) => <span key={code} className="tag">{code}</span>)}
                  </dd>
                  <dt>Risk</dt><dd><PriorityTag priority={testCase.priority} /></dd>
                  <dt>Automation</dt>
                  <dd>
                    <span className={`badge ${testCase.automationCandidate ? 'badge-ok' : ''}`}>
                      {testCase.automationCandidate ? 'Good candidate' : 'Keep manual'}
                    </span>{' '}
                    <span className="soft">{testCase.automationRationale}</span>
                  </dd>
                </dl>
                <div className="sheet table-wrap">
                  <table className="table">
                    <thead><tr><th className="num">Step</th><th>Action</th><th>Test data</th><th>Expected result</th></tr></thead>
                    <tbody>
                      {testCase.steps.map((step, index) => (
                        <tr key={index}>
                          <td className="num">{index + 1}</td>
                          <td>{step.action}</td>
                          <td>{step.testData || <span className="soft">None</span>}</td>
                          <td>{step.expectedResult || <span className="soft">No check at this step</span>}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <Execution testCase={testCase} saving={patch.isPending} onSave={(body) => patch.mutate(body)} />
                <ErrorNotice error={patch.error} />
                <div className="form-actions">
                  {testCase.status !== 'APPROVED' && (
                    <button className="btn btn-primary btn-small" disabled={patch.isPending}
                      onClick={() => patch.mutate({ status: 'APPROVED' })}><Check className="icon" aria-hidden="true" />Approve</button>
                  )}
                  {testCase.status !== 'REJECTED' && (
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

const blankStep: TestStep = { action: '', testData: '', expectedResult: '' }

function EditCase({ testCase, saving, error, onSave, onCancel }: {
  testCase: TestCase; saving: boolean; error: unknown
  onSave: (body: Partial<TestCase>) => void; onCancel: () => void
}) {
  const [title, setTitle] = useState(testCase.title)
  const [objective, setObjective] = useState(testCase.objective)
  const [preconditions, setPreconditions] = useState(testCase.preconditions)
  const [postconditions, setPostconditions] = useState(testCase.postconditions)
  const [steps, setSteps] = useState<TestStep[]>(testCase.steps)
  const id = testCase.id
  const setStep = (index: number, patch: Partial<TestStep>) =>
    setSteps((current) => current.map((step, i) => (i === index ? { ...step, ...patch } : step)))
  const kept = steps.filter((step) => step.action.trim())
  // ISTQB: every step needs an expected result (a test oracle), or that step checks nothing.
  const checksSomething = kept.length > 0 && kept.every((step) => step.expectedResult.trim())

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (checksSomething) onSave({ title: title.trim(), objective, preconditions, postconditions, steps: kept })
  }

  return (
    <form className="stack" onSubmit={onSubmit}>
      <Field label="Title" htmlFor={`case-title-${id}`}>
        <input id={`case-title-${id}`} className="input" value={title} required maxLength={200} onChange={(e) => setTitle(e.target.value)} />
      </Field>
      <Field label="Objective" htmlFor={`case-objective-${id}`}>
        <textarea id={`case-objective-${id}`} className="textarea" style={{ minHeight: 60 }} value={objective} onChange={(e) => setObjective(e.target.value)} />
      </Field>
      <Field label="Preconditions" htmlFor={`case-pre-${id}`}>
        <textarea id={`case-pre-${id}`} className="textarea" style={{ minHeight: 60 }} value={preconditions} onChange={(e) => setPreconditions(e.target.value)} />
      </Field>
      <Field label="Postconditions" htmlFor={`case-post-${id}`} hint="The state the system is left in after the test.">
        <textarea id={`case-post-${id}`} className="textarea" style={{ minHeight: 60 }} value={postconditions} onChange={(e) => setPostconditions(e.target.value)} />
      </Field>

      <fieldset className="stack-tight" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="field-label" style={{ padding: 0, marginBottom: 8 }}>Steps</legend>
        {steps.map((step, index) => (
          <div key={index} className="sheet sheet-pad stack-tight">
            <div className="spread">
              <strong>Step {index + 1}</strong>
              <button type="button" className="btn btn-quiet btn-small btn-danger" disabled={steps.length === 1}
                onClick={() => setSteps((current) => current.filter((_, i) => i !== index))}>
                <Trash2 className="icon" aria-hidden="true" />Remove<span className="visually-hidden"> step {index + 1}</span>
              </button>
            </div>
            <div className="form-grid">
              <Field label="Action" htmlFor={`step-a-${id}-${index}`}>
                <textarea id={`step-a-${id}-${index}`} className="textarea" style={{ minHeight: 60 }} value={step.action}
                  onChange={(e) => setStep(index, { action: e.target.value })} />
              </Field>
              <Field label="Test data" htmlFor={`step-d-${id}-${index}`}>
                <textarea id={`step-d-${id}-${index}`} className="textarea" style={{ minHeight: 60 }} value={step.testData}
                  onChange={(e) => setStep(index, { testData: e.target.value })} />
              </Field>
              <Field label="Expected result" htmlFor={`step-e-${id}-${index}`}>
                <textarea id={`step-e-${id}-${index}`} className="textarea" style={{ minHeight: 60 }} value={step.expectedResult}
                  onChange={(e) => setStep(index, { expectedResult: e.target.value })} />
              </Field>
            </div>
          </div>
        ))}
        <div><button type="button" className="btn btn-small" onClick={() => setSteps((current) => [...current, blankStep])}><Plus className="icon" aria-hidden="true" />Add a step</button></div>
      </fieldset>

      {!checksSomething && <p className="field-error">Give every step an action and an expected result, so each step can pass or fail.</p>}
      <ErrorNotice error={error} />
      <div className="form-actions">
        <button className="btn btn-primary btn-small" disabled={saving || !checksSomething}>Save changes</button>
        <button type="button" className="btn btn-quiet btn-small" onClick={onCancel}>Cancel</button>
      </div>
    </form>
  )
}

const executionStates: ExecutionStatus[] = ['NOT_RUN', 'PASSED', 'FAILED', 'BLOCKED']

/** Records a test run result. The completion report counts these. */
function Execution({ testCase, saving, onSave }: {
  testCase: TestCase; saving: boolean; onSave: (body: Partial<TestCase>) => void
}) {
  const [status, setStatus] = useState<ExecutionStatus>(testCase.executionStatus)
  const [actual, setActual] = useState(testCase.actualResult)
  const id = testCase.id
  const needsActual = status === 'FAILED' && !actual.trim()
  const changed = status !== testCase.executionStatus || actual !== testCase.actualResult
  return (
    <form className="sheet sheet-pad stack-tight" onSubmit={(e) => { e.preventDefault(); if (!needsActual) onSave({ executionStatus: status, actualResult: actual }) }}>
      <h3>Execution result</h3>
      {testCase.status === 'REJECTED'
        ? <p className="small soft">Rejected test cases are not executed.</p>
        : (
          <>
            <div className="form-grid">
              <Field label="Result" htmlFor={`exec-${id}`}>
                <select id={`exec-${id}`} className="select" value={status} onChange={(e) => setStatus(e.target.value as ExecutionStatus)}>
                  {executionStates.map((s) => <option key={s} value={s}>{executionLabel(s)}</option>)}
                </select>
              </Field>
              <Field label="Actual result" htmlFor={`actual-${id}`} hint="Required for a failed test, so the defect report shows what happened."
                error={needsActual ? 'Describe what actually happened.' : undefined}>
                <textarea id={`actual-${id}`} className="textarea" style={{ minHeight: 60 }} value={actual} onChange={(e) => setActual(e.target.value)} />
              </Field>
            </div>
            {testCase.executedAt && <p className="small soft">Last recorded {new Date(testCase.executedAt).toLocaleString()}.</p>}
            <div><button className="btn btn-small" disabled={saving || !changed || needsActual}>Save result</button></div>
          </>
        )}
    </form>
  )
}
