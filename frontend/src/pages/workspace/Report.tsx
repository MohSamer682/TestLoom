import { lazy, Suspense, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { Braces, Bug, FileCode2, Upload } from 'lucide-react'
import { api } from '../../api'
import {
  defectStatusLabel, durationLabel, executionLabel, percent, plural, priorityLabel, severityLabel, slug, techniqueLabel,
} from '../../lib/format'
import { downloadText } from '../../lib/download'
import { useDefects, useProject, useProjectMutation, useTestReport } from '../../lib/queries'
import type {
  CriterionResult, Defect, DefectSeverity, DefectStatus, ExecutionReport, ImportSummary, NewDefect, RequirementVerdict, ResultGroup, Verdict,
} from '../../types'
import { DownloadMarkdown, Empty, ErrorNotice, Field, Notice, Skeleton } from '../../components/ui'
import type { StationProps } from './Workspace'

const TrendChart = lazy(() => import('../../components/TrendChart'))

const verdictText: Record<Verdict, { tone: 'ok' | 'gap' | 'bad'; title: string }> = {
  READY: { tone: 'ok', title: 'Ready to release.' },
  READY_WITH_RISKS: { tone: 'gap', title: 'Ready only if the stakeholders accept the risks below.' },
  NOT_READY: { tone: 'bad', title: 'Not ready to release.' },
}
const requirementVerdict: Record<RequirementVerdict, [string, string]> = {
  PASSED: ['Passed', 'badge-ok'], FAILED: ['Failed', 'badge-bad'], BLOCKED: ['Blocked', 'badge-gap'],
  IN_PROGRESS: ['In progress', 'badge-gap'], NOT_RUN: ['Not run', 'badge-gap'], NOT_COVERED: ['No test', 'badge-bad'],
}
const severities: DefectSeverity[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW']
const defectStatuses: DefectStatus[] = ['OPEN', 'FIXED', 'REOPENED', 'DEFERRED', 'CLOSED', 'REJECTED', 'DUPLICATE']

/**
 * The test report: release readiness, results against the exit criteria (CTFL 5.3.2), results per requirement and
 * group, failures with their defects (5.5), stability across builds, metrics (5.3.1) and residual risks.
 */
export function ReportStation({ projectId }: StationProps) {
  const query = useTestReport(projectId)
  const project = useProject(projectId)
  if (query.isPending) return <Skeleton rows={6} label="Counting results" />
  if (query.isError) return <ErrorNotice error={query.error} />
  const { report, execution, markdown } = query.data
  const name = slug(project.data?.name ?? 'project')

  if (execution.summary.total === 0) {
    return (
      <div className="sheet">
        <Empty title="Nothing to report yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/tests`}>Go to Test cases</Link>}>
          The report counts test cases and their results. Generate test cases, then record results on the Test cases page or import them from a CI run here.
        </Empty>
      </div>
    )
  }

  const verdict = verdictText[execution.readiness.verdict]
  return (
    <>
      <div className="page-head spread" style={{ alignItems: 'flex-start' }}>
        <div>
          <h1>Test report</h1>
          <p>Every number is counted from recorded results, coverage links and defect reports, never estimated.</p>
        </div>
        <div className="form-actions">
          <a className="btn btn-small" href={`/api/projects/${projectId}/test-report.html`} download={`test-report-${name}.html`}>
            <FileCode2 className="icon" aria-hidden="true" />Download HTML
          </a>
          <DownloadMarkdown filename={`test-report-${name}.md`} markdown={markdown} />
          <button className="btn btn-small" onClick={() => downloadText(`test-report-${name}.json`, JSON.stringify({ report, execution }, null, 2), 'application/json')}>
            <Braces className="icon" aria-hidden="true" />JSON
          </button>
        </div>
      </div>

      <Notice tone={verdict.tone} title={verdict.title}>
        <ul className="bullets">{execution.readiness.reasons.map((r) => <li key={r}>{symbols(r)}</li>)}</ul>
        <p className="small soft">The release decision belongs to the stakeholders. This report gives them the facts.</p>
      </Notice>

      <ImportResults projectId={projectId} />
      <Summary execution={execution} />
      <Trend execution={execution} />
      <ExitCriteria criteria={[...report.criteria, ...execution.defectChecks]} />
      <Requirements execution={execution} />
      <Groups breakdowns={execution.breakdowns} />
      <Failures projectId={projectId} execution={execution} />
      <Defects projectId={projectId} execution={execution} />
      <Stability execution={execution} />

      <section className="sheet" aria-labelledby="report-cov">
        <div className="sheet-head"><h2 id="report-cov">Coverage</h2></div>
        <div className="table-wrap">
          <table className="table table-stack">
            <thead><tr><th>Measure</th><th>Covered</th><th>Percent</th></tr></thead>
            <tbody>
              <CoverageRow label="Requirements" covered={report.coverage.requirements.covered} total={report.coverage.requirements.total} />
              <CoverageRow label="Coverage items" covered={report.coverage.items.covered} total={report.coverage.items.total} />
              {report.coverage.techniques.flatMap((t) => t.measures.map((m) => (
                <CoverageRow key={`${t.technique}-${m.label}`} label={`${techniqueLabel(t.technique)}: ${m.label}`} covered={m.covered} total={m.total} />
              )))}
            </tbody>
          </table>
        </div>
      </section>

      <section className="sheet" aria-labelledby="report-metrics">
        <div className="sheet-head"><h2 id="report-metrics">Metrics</h2></div>
        <div className="table-wrap">
          <table className="table table-stack">
            <thead><tr><th>Metric</th><th>Group</th><th>Value</th></tr></thead>
            <tbody>
              {execution.metrics.map((m) => (
                <tr key={`${m.group}-${m.name}`}>
                  <td className="cell-title">{m.name}</td>
                  <td data-label="Group" className="soft">{m.group}</td>
                  <td data-label="Value">{m.value}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <section className="sheet sheet-pad stack-tight" aria-labelledby="report-risk">
        <h2 id="report-risk">Residual risks</h2>
        {report.residualRisks.length
          ? <ul className="bullets">{report.residualRisks.map((r) => <li key={r}>{r}</li>)}</ul>
          : <p className="soft">None found.</p>}
      </section>
    </>
  )
}

/** Passed, failed, blocked and not run as one bar, so the mix reads at a glance. */
export function ResultBar({ passed, failed, blocked, notRun, label }: { passed: number; failed: number; blocked: number; notRun: number; label?: string }) {
  const total = passed + failed + blocked + notRun
  const text = `${passed} passed, ${failed} failed, ${blocked} blocked, ${notRun} not run`
  return (
    <div className="result-bar" role="img" aria-label={label ? `${label}: ${text}` : text}>
      {total > 0 && ([['pass', passed], ['fail', failed], ['block', blocked], ['none', notRun]] as const).map(([kind, n]) =>
        n > 0 ? <i key={kind} className={kind} style={{ width: `${(n / total) * 100}%` }} /> : null)}
    </div>
  )
}

function Summary({ execution }: { execution: ExecutionReport }) {
  const s = execution.summary
  const tiles: { label: string; value: string; note?: string; tone?: string }[] = [
    { label: 'Executed', value: `${s.executed} of ${s.total}`, note: s.executionRatePct === null ? undefined : `${s.executionRatePct}%` },
    { label: 'Pass rate', value: s.passRatePct === null ? 'None yet' : `${s.passRatePct}%`, note: `${s.passed} passed`, tone: s.passRatePct !== null && s.passRatePct < 100 ? 'gap' : 'ok' },
    { label: 'Failed', value: String(s.failed), note: s.regressions ? plural(s.regressions, 'regression') : undefined, tone: s.failed ? 'bad' : undefined },
    { label: 'Blocked', value: String(s.blocked), tone: s.blocked ? 'gap' : undefined },
    { label: 'Unresolved defects', value: String(s.unresolvedDefects), tone: s.unresolvedDefects ? 'bad' : undefined },
    { label: 'Flaky tests', value: String(s.flakyTests), tone: s.flakyTests ? 'gap' : undefined },
  ]
  return (
    <section className="sheet" aria-labelledby="report-exec">
      <div className="sheet-head">
        <h2 id="report-exec">Results</h2>
        <span className="small soft">
          {s.builds.length ? `Builds ${s.builds.join(', ')}` : 'No build recorded'}
          {s.environments.length ? ` · ${s.environments.join(', ')}` : ''}
          {s.durationMs !== null ? ` · run time ${durationLabel(s.durationMs)}` : ''}
        </span>
      </div>
      <dl className="stat-row">
        {tiles.map((t) => (
          <div key={t.label} className="stat">
            <dt>{t.label}</dt>
            <dd className={`stat-value${t.tone ? ` tone-${t.tone}` : ''}`}>{t.value}</dd>
            {t.note && <dd className="small soft">{t.note}</dd>}
          </div>
        ))}
      </dl>
      <div className="sheet-pad stack-tight">
        <ResultBar passed={s.passed} failed={s.failed} blocked={s.blocked} notRun={s.notRun} label="All tests" />
        <Legend />
      </div>
    </section>
  )
}

const Legend = () => (
  <p className="legend" aria-hidden="true">
    <span><i style={{ background: 'var(--ok)' }} />Passed</span><span><i style={{ background: 'var(--bad)' }} />Failed</span>
    <span><i style={{ background: 'var(--gap)' }} />Blocked</span><span><i style={{ background: 'var(--control-edge)' }} />Not run</span>
  </p>
)

function Trend({ execution }: { execution: ExecutionReport }) {
  if (execution.trend.length < 2) return null
  const label = execution.trend.map((b) => `${b.build}: ${b.passed} passed, ${b.failed} failed`).join('; ')
  return (
    <section className="sheet" aria-labelledby="report-trend">
      <div className="sheet-head"><h2 id="report-trend">Trend by build</h2><span className="small soft">Last {execution.trend.length} builds</span></div>
      <div className="sheet-pad">
        <div className="chart" role="img" aria-label={`Results by build: ${label}`}>
          <Suspense fallback={null}><TrendChart rows={execution.trend} /></Suspense>
        </div>
      </div>
    </section>
  )
}

function ExitCriteria({ criteria }: { criteria: CriterionResult[] }) {
  return (
    <section className="sheet" aria-labelledby="report-exit">
      <div className="sheet-head"><h2 id="report-exit">Exit criteria and defect checks</h2></div>
      <div className="table-wrap">
        <table className="table table-stack">
          <thead><tr><th>Criterion</th><th>Target</th><th>Actual</th><th>Result</th></tr></thead>
          <tbody>
            {criteria.map((c) => (
              <tr key={c.name}>
                <td className="cell-title">{c.name}</td>
                <td data-label="Target">{symbols(c.target)}</td>
                <td data-label="Actual">{c.actual}</td>
                <td><span className={`badge ${c.met ? 'badge-ok' : 'badge-gap'}`}>{c.met ? 'Met' : 'Not met'}</span></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function Requirements({ execution }: { execution: ExecutionReport }) {
  if (execution.requirements.length === 0) return null
  return (
    <section className="sheet" aria-labelledby="report-reqs">
      <div className="sheet-head"><h2 id="report-reqs">Results by requirement</h2></div>
      <div className="table-wrap">
        <table className="table table-stack">
          <thead><tr><th>Requirement</th><th>Risk</th><th>Verdict</th><th>Results</th><th>Open defects</th></tr></thead>
          <tbody>
            {execution.requirements.map((r) => {
              const [text, tone] = requirementVerdict[r.verdict]
              return (
                <tr key={r.code}>
                  <td className="cell-title"><span className="code-id">{r.code}</span> {r.title}</td>
                  <td data-label="Risk">{priorityLabel(r.priority)}</td>
                  <td data-label="Verdict"><span className={`badge ${tone}`}>{text}</span></td>
                  <td data-label="Results" style={{ minWidth: 160 }}>
                    {r.tests > 0 ? <ResultBar passed={r.passed} failed={r.failed} blocked={r.blocked} notRun={r.notRun} label={r.code} /> : <span className="soft">No test</span>}
                  </td>
                  <td data-label="Open defects">{r.defects.length ? r.defects.join(', ') : <span className="soft">None</span>}</td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function Groups({ breakdowns }: { breakdowns: Record<string, ResultGroup[]> }) {
  const keys = Object.keys(breakdowns).filter((k) => breakdowns[k].length > 0)
  const [by, setBy] = useState(keys[0])
  const rows = breakdowns[by] ?? []
  if (keys.length === 0) return null
  return (
    <section className="sheet" aria-labelledby="report-groups">
      <div className="sheet-head">
        <h2 id="report-groups">Results by group</h2>
        <label className="cluster small soft" htmlFor="group-by">
          Group by
          <select id="group-by" className="select" style={{ width: 'auto' }} value={by} onChange={(e) => setBy(e.target.value)}>
            {keys.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
        </label>
      </div>
      <div className="table-wrap">
        <table className="table table-stack">
          <thead><tr><th>{by}</th><th>Tests</th><th>Results</th><th>Pass rate</th></tr></thead>
          <tbody>
            {rows.map((g) => (
              <tr key={g.name}>
                <td className="cell-title">{g.name}</td>
                <td data-label="Tests">{g.total}</td>
                <td data-label="Results" style={{ minWidth: 160 }}><ResultBar passed={g.passed} failed={g.failed} blocked={g.blocked} notRun={g.notRun} label={g.name} /></td>
                <td data-label="Pass rate">{g.passRatePct === null ? 'Not run' : `${g.passRatePct}%`}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function Failures({ projectId, execution }: { projectId: string; execution: ExecutionReport }) {
  const [logging, setLogging] = useState<string | null>(null)
  return (
    <section className="sheet" aria-labelledby="report-fail">
      <div className="sheet-head"><h2 id="report-fail">Failures and impediments</h2></div>
      {execution.failures.length === 0 && execution.impediments.length === 0 && <p className="row soft">No test fails and none is blocked.</p>}
      <ul className="rows">
        {execution.failures.map((f) => (
          <li key={f.code} className="row stack-tight">
            <div className="spread" style={{ alignItems: 'baseline' }}>
              <div className="cluster">
                <span className="badge badge-bad">Failed</span>
                <span className="code-id">{f.code}</span><strong>{f.title}</strong>
                <span className="tag">{priorityLabel(f.priority)} risk</span>
                {f.regression && <span className="tag">Regression</span>}
              </div>
              {f.defects.length
                ? <span className="small soft">Defect {f.defects.join(', ')}</span>
                : <button className="btn btn-small" onClick={() => setLogging(logging === f.code ? null : f.code)} aria-expanded={logging === f.code}>
                    <Bug className="icon" aria-hidden="true" />Log defect
                  </button>}
            </div>
            <p className="small break">{f.actualResult}</p>
            {logging === f.code && <LogDefect projectId={projectId} testCaseCode={f.code} title={f.title} onDone={() => setLogging(null)} />}
          </li>
        ))}
        {execution.impediments.map((i) => (
          <li key={i.code} className="row stack-tight">
            <div className="cluster">
              <span className="badge badge-gap">Blocked</span>
              <span className="code-id">{i.code}</span><strong>{i.title}</strong>
              <span className="tag">{priorityLabel(i.priority)} risk</span>
            </div>
            <p className="small break">{i.reason}</p>
          </li>
        ))}
      </ul>
    </section>
  )
}

function LogDefect({ projectId, testCaseCode, title, onDone }: { projectId: string; testCaseCode: string; title: string; onDone: () => void }) {
  const [summary, setSummary] = useState(`${title} fails`)
  const [severity, setSeverity] = useState<DefectSeverity>('HIGH')
  const create = useProjectMutation(projectId, (body: NewDefect) => api(`/projects/${projectId}/defects`, { method: 'POST', json: body }), onDone)
  const id = `defect-${testCaseCode}`
  function onSubmit(e: FormEvent) {
    e.preventDefault()
    if (summary.trim()) create.mutate({ title: summary.trim(), severity, testCaseCode })
  }
  return (
    <form className="sheet sheet-pad stack-tight" onSubmit={onSubmit}>
      <p className="small soft">The defect report starts with this test's steps, its expected result and the actual result recorded above.</p>
      <div className="form-grid">
        <Field label="Defect title" htmlFor={`${id}-title`}>
          <input id={`${id}-title`} className="input" value={summary} maxLength={200} required onChange={(e) => setSummary(e.target.value)} />
        </Field>
        <Field label="Severity" htmlFor={`${id}-sev`} hint="How badly the failure hurts the people who use the system.">
          <select id={`${id}-sev`} className="select" value={severity} onChange={(e) => setSeverity(e.target.value as DefectSeverity)}>
            {severities.map((s) => <option key={s} value={s}>{severityLabel(s)}</option>)}
          </select>
        </Field>
      </div>
      <ErrorNotice error={create.error} />
      <div className="form-actions">
        <button className="btn btn-primary btn-small" disabled={create.isPending}>Log defect</button>
        <button type="button" className="btn btn-quiet btn-small" onClick={onDone}>Cancel</button>
      </div>
    </form>
  )
}

function Defects({ projectId, execution }: { projectId: string; execution: ExecutionReport }) {
  const defects = useDefects(projectId)
  const awaiting = new Map(execution.defects.awaitingConfirmation.map((d) => [d.code, d.confirmation]))
  if (defects.isPending) return null
  if (defects.isError) return <ErrorNotice error={defects.error} />
  const list = defects.data
  return (
    <section className="sheet" aria-labelledby="report-defects">
      <div className="sheet-head">
        <h2 id="report-defects">Defects</h2>
        {list.length > 0 && (
          <span className="small soft">
            Unresolved: {severities.map((s) => `${severityLabel(s)} ${execution.defects.unresolvedBySeverity[s]}`).join(' · ')}
          </span>
        )}
      </div>
      {list.length === 0
        ? <p className="row soft">No defects reported. Log one from a failed test above.</p>
        : (
          <div className="table-wrap">
            <table className="table table-stack">
              <thead><tr><th>Defect</th><th>Severity</th><th>Test case</th><th>Status</th><th>Re-test</th></tr></thead>
              <tbody>{list.map((d) => <DefectRow key={d.id} projectId={projectId} defect={d} confirmation={awaiting.get(d.code) ?? null} />)}</tbody>
            </table>
          </div>
        )}
    </section>
  )
}

function DefectRow({ projectId, defect, confirmation }: { projectId: string; defect: Defect; confirmation: string | null }) {
  const patch = useProjectMutation(projectId, (status: DefectStatus) => api(`/defects/${defect.id}`, { method: 'PATCH', json: { status } }))
  const retest = defect.status !== 'FIXED' ? <span className="soft">-</span>
    : confirmation === 'CONFIRMED' ? <span className="badge badge-ok">Passed, can be closed</span>
    : confirmation === 'FAILED_AGAIN' ? <span className="badge badge-bad">Failed again</span>
    : <span className="badge badge-gap">Not re-tested</span>
  return (
    <tr>
      <td className="cell-title"><span className="code-id">{defect.code}</span> {defect.title}</td>
      <td data-label="Severity">{severityLabel(defect.severity)}</td>
      <td data-label="Test case">{defect.testCaseCode ?? <span className="soft">None</span>}</td>
      <td data-label="Status">
        <label className="visually-hidden" htmlFor={`status-${defect.id}`}>Status of {defect.code}</label>
        <select id={`status-${defect.id}`} className="select" style={{ width: 'auto' }} value={defect.status} disabled={patch.isPending}
          onChange={(e) => patch.mutate(e.target.value as DefectStatus)}>
          {defectStatuses.map((s) => <option key={s} value={s}>{defectStatusLabel(s)}</option>)}
        </select>
      </td>
      <td data-label="Re-test">{retest}</td>
    </tr>
  )
}

function Stability({ execution }: { execution: ExecutionReport }) {
  if (execution.flaky.length === 0 && execution.slowest.length === 0) return null
  return (
    <section className="sheet" aria-labelledby="report-stable">
      <div className="sheet-head"><h2 id="report-stable">Stability and timing</h2></div>
      <div className="sheet-pad form-grid">
        <div className="stack-tight">
          <h3>Flaky tests</h3>
          {execution.flaky.length === 0
            ? <p className="small soft">None found in the last 10 results of each test.</p>
            : (
              <ul className="bullets small">
                {execution.flaky.map((f) => (
                  <li key={f.code}>
                    <span className="code-id">{f.code}</span> {f.title}: {f.flips > 0 && `${plural(f.flips, 'flip')} (${f.recent.map((s) => (s === 'PASSED' ? 'P' : 'F')).join(' ')})`}
                    {f.flips > 0 && f.passedOnRetry && ', '}{f.passedOnRetry && 'passed only on a retry'}
                  </li>
                ))}
              </ul>
            )}
        </div>
        <div className="stack-tight">
          <h3>Slowest tests</h3>
          {execution.slowest.length === 0
            ? <p className="small soft">Durations come from imported CI results.</p>
            : (
              <ul className="bullets small">
                {execution.slowest.map((t) => <li key={t.code}><span className="code-id">{t.code}</span> {t.title}: {durationLabel(t.durationMs)}</li>)}
              </ul>
            )}
        </div>
      </div>
    </section>
  )
}

const formatNames: Record<string, string> = {
  JUNIT_XML: 'JUnit XML', TESTNG_XML: 'TestNG', MOCHAWESOME_JSON: 'Mochawesome', ALLURE_JSON: 'Allure',
}

/** Uploads result files from a CI run of the generated suites and matches each test to its test case by the TC code. */
function ImportResults({ projectId }: { projectId: string }) {
  const [open, setOpen] = useState(false)
  const [files, setFiles] = useState<File[]>([])
  const [build, setBuild] = useState('')
  const [environment, setEnvironment] = useState('')
  const [summary, setSummary] = useState<ImportSummary | null>(null)
  const upload = useProjectMutation(projectId, async () => {
    const body = new FormData()
    files.forEach((f) => body.append('files', f))
    if (build.trim()) body.append('build', build.trim())
    if (environment.trim()) body.append('environment', environment.trim())
    setSummary(await api<ImportSummary>(`/projects/${projectId}/results/import`, { method: 'POST', body }))
  }, () => setFiles([]))

  return (
    <section className="sheet" aria-labelledby="report-import">
      <div className="sheet-head">
        <h2 id="report-import">Import results</h2>
        <button className="btn btn-small" aria-expanded={open} aria-controls="import-form" onClick={() => setOpen(!open)}>
          <Upload className="icon" aria-hidden="true" />{open ? 'Close' : 'Import from a CI run'}
        </button>
      </div>
      {open && (
        <form id="import-form" className="sheet-pad stack-tight" onSubmit={(e) => { e.preventDefault(); if (files.length) upload.mutate() }}>
          <p className="small soft">
            JUnit XML (Cypress, Surefire), testng-results.xml, Mochawesome JSON or Allure result JSON. Tests are matched to test cases by
            the TC code at the start of their name, as the generated suites write it.
          </p>
          <div className="form-grid">
            <Field label="Result files" htmlFor="import-files">
              <input id="import-files" className="input" type="file" multiple accept=".xml,.json,application/xml,application/json"
                onChange={(e) => setFiles(Array.from(e.target.files ?? []))} />
            </Field>
            <Field label="Build or version" htmlFor="import-build" hint="Groups the results in the trend, for example 1.4.0 or a commit.">
              <input id="import-build" className="input" value={build} maxLength={80} onChange={(e) => setBuild(e.target.value)} />
            </Field>
            <Field label="Environment" htmlFor="import-env">
              <input id="import-env" className="input" value={environment} maxLength={80} placeholder="staging" onChange={(e) => setEnvironment(e.target.value)} />
            </Field>
          </div>
          <ErrorNotice error={upload.error} />
          <div><button className="btn btn-primary btn-small" disabled={!files.length || upload.isPending}>Import {files.length ? plural(files.length, 'file') : ''}</button></div>
          {summary && (
            <Notice tone={summary.matched ? 'ok' : 'gap'} title={`Matched ${summary.matched} of ${plural(summary.tests, 'test')} (${summary.formats.map((f) => formatNames[f] ?? f).join(', ')}).`}>
              <p className="small">
                {executionLabel('PASSED')} {summary.results.PASSED}, {executionLabel('FAILED').toLowerCase()} {summary.results.FAILED},
                {' '}{executionLabel('BLOCKED').toLowerCase()} {summary.results.BLOCKED}, skipped {summary.results.NOT_RUN}.
                {summary.flaky.length > 0 && ` Flaky: ${summary.flaky.join(', ')}.`}
                {summary.rejected.length > 0 && ` Left out because they are rejected: ${summary.rejected.join(', ')}.`}
              </p>
              {summary.unmatched.length > 0 && (
                <details className="small"><summary>{plural(summary.unmatched.length, 'test')} not matched</summary>
                  <ul className="bullets">{summary.unmatched.map((u) => <li key={u}>{u}</li>)}</ul>
                </details>
              )}
            </Notice>
          )}
        </form>
      )}
    </section>
  )
}

/** Shows >= and <= from the report data as the proper symbols. */
const symbols = (target: string) => target.replace('>=', '≥').replace('<=', '≤')

function CoverageRow({ label, covered, total }: { label: string; covered: number; total: number }) {
  const value = percent({ covered, total })
  return (
    <tr>
      <td className="cell-title">{label}</td>
      <td data-label="Covered">{covered} of {total}</td>
      <td data-label="Percent">{value === null ? 'Nothing to cover' : `${value}%`}</td>
    </tr>
  )
}
