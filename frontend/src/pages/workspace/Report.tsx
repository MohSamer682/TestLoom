import { Download } from 'lucide-react'
import { Link } from 'react-router-dom'
import { executionLabel, percent, techniqueLabel } from '../../lib/format'
import { downloadText } from '../../lib/download'
import { useProject, useTestReport } from '../../lib/queries'
import type { ExecutionStatus } from '../../types'
import { Empty, ErrorNotice, Notice, Skeleton } from '../../components/ui'
import { slug } from './Plan'
import type { StationProps } from './Workspace'

const order: ExecutionStatus[] = ['PASSED', 'FAILED', 'BLOCKED', 'NOT_RUN']

/** Test completion report (CTFL 5.3.2): results, exit criteria one by one, and the risks left. */
export function ReportStation({ projectId }: StationProps) {
  const query = useTestReport(projectId)
  const project = useProject(projectId)
  if (query.isPending) return <Skeleton rows={6} label="Counting results" />
  if (query.isError) return <ErrorNotice error={query.error} />
  const { report, markdown } = query.data
  const total = order.reduce((n, s) => n + report.execution[s], 0)

  if (total === 0) {
    return (
      <div className="sheet">
        <Empty title="Nothing to report yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/tests`}>Go to Test cases</Link>}>
          The report counts test cases and their results. Generate test cases, run them, and record each result on the Test cases page.
        </Empty>
      </div>
    )
  }

  return (
    <>
      <div className="page-head spread" style={{ alignItems: 'flex-start' }}>
        <div>
          <h1>Test completion report</h1>
          <p>Every number is counted from the recorded results and the coverage links, never estimated.</p>
        </div>
        <button className="btn btn-small" onClick={() => downloadText(`test-report-${slug(project.data?.name ?? 'project')}.md`, markdown)}>
          <Download className="icon" aria-hidden="true" />Download as Markdown
        </button>
      </div>

      {report.exitCriteriaMet
        ? <Notice tone="ok" title="All exit criteria are met.">Testing can be closed for this scope.</Notice>
        : <Notice tone="gap" title="Exit criteria are not met.">Keep testing, or have the stakeholders accept the residual risks listed below.</Notice>}

      <section className="sheet" aria-labelledby="report-exec">
        <div className="sheet-head"><h2 id="report-exec">Execution</h2></div>
        <dl className="stat-row">
          {order.map((s) => (
            <div key={s} className="stat">
              <dt>{executionLabel(s)}</dt>
              <dd className="stat-value">{report.execution[s]}</dd>
            </div>
          ))}
        </dl>
      </section>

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

      <section className="sheet" aria-labelledby="report-exit">
        <div className="sheet-head"><h2 id="report-exit">Exit criteria</h2></div>
        <div className="table-wrap">
          <table className="table table-stack">
            <thead><tr><th>Criterion</th><th>Target</th><th>Actual</th><th>Result</th></tr></thead>
            <tbody>
              {report.criteria.map((c) => (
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

      <section className="sheet sheet-pad stack-tight" aria-labelledby="report-risk">
        <h2 id="report-risk">Residual risks</h2>
        {report.residualRisks.length
          ? <ul className="bullets">{report.residualRisks.map((r) => <li key={r}>{r}</li>)}</ul>
          : <p className="soft">None found.</p>}
      </section>
    </>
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
