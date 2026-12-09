import { lazy, Suspense } from 'react'
import { Link } from 'react-router-dom'
import { itemKindLabel, percent, plural, techniqueLabel } from '../../lib/format'
import { useCoverage } from '../../lib/queries'
import type { Ratio } from '../../types'
import { Empty, ErrorNotice, Notice, Skeleton } from '../../components/ui'
import { Meter, TraceMatrix } from '../../components/coverage'
import { RunLauncher } from '../../components/RunLauncher'
import type { StationProps } from './Workspace'

const CoverageChart = lazy(() => import('../../components/CoverageChart'))

export function CoverageStation({ projectId, runs }: StationProps) {
  const coverage = useCoverage(projectId)

  if (coverage.isPending) return <Skeleton rows={4} label="Counting coverage" />
  if (coverage.isError) return <ErrorNotice error={coverage.error} />

  const report = coverage.data
  if (report.requirements.total === 0) {
    return (
      <div className="sheet">
        <Empty title="Nothing to measure yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/requirements`}>Go to Requirements</Link>}>
          Coverage is counted over approved requirements. Approve some and generate test cases first.
        </Empty>
      </div>
    )
  }

  const uncoveredRequirements = report.matrix.filter((row) => row.testCaseCodes.length === 0)
  return (
    <>
      <div className="page-head">
        <h1>Coverage</h1>
        <p>
          Every figure here is counted by TestLoom from the links between requirements, coverage items
          and test cases. None of it comes from the AI model. Rejected requirements and rejected test
          cases are left out.
        </p>
      </div>

      <section className="sheet sheet-pad form-grid" aria-label="Summary">
        <Figure title="Requirements with at least one test" ratio={report.requirements} />
        <Figure title="Coverage items exercised by a test" ratio={report.items} />
      </section>

      {report.techniques.length > 0 && (
        <section className="sheet">
          <div className="sheet-head"><h2>By test technique</h2></div>
          <div className="sheet-pad stack-tight" style={{ borderBottom: '1px solid var(--line)' }}>
            <div className="chart" role="img" aria-label={`Coverage items by technique: ${report.techniques.map(({ technique, measures }) => {
              const covered = measures.reduce((sum, m) => sum + m.covered, 0), total = measures.reduce((sum, m) => sum + m.total, 0)
              return `${techniqueLabel(technique)} ${covered} of ${total}`
            }).join('; ')}`}>
              <Suspense fallback={null}>
                <CoverageChart rows={report.techniques.map(({ technique, measures }) => {
                  const covered = measures.reduce((sum, m) => sum + m.covered, 0)
                  return { name: techniqueLabel(technique), covered, open: measures.reduce((sum, m) => sum + m.total, 0) - covered }
                })} />
              </Suspense>
            </div>
            <p className="legend" aria-hidden="true"><span><i style={{ background: 'var(--thread)' }} />Covered</span><span><i style={{ background: 'var(--gap)' }} />No test yet</span></p>
          </div>
          <ul className="rows">
            {report.techniques.map(({ technique, measures }) => (
              <li key={technique} className="row cols-technique">
                <strong>{techniqueLabel(technique)}</strong>
                <div className="stack-tight">
                  {measures.map((measure) => <Meter key={measure.label} label={measure.label} ratio={measure} />)}
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="sheet">
        <div className="sheet-head">
          <h2>Traceability matrix</h2>
          <span className="small soft">
            {plural(report.matrix.length, 'requirement')} down, {plural(report.testCaseCodes.length, 'test case')} across
          </span>
        </div>
        {uncoveredRequirements.length > 0 && (
          <div className="sheet-pad" style={{ borderBottom: '1px solid var(--line)' }}>
            <Notice tone="gap" title={`${plural(uncoveredRequirements.length, 'requirement has', 'requirements have')} no test.`}>
              {uncoveredRequirements.map((row) => row.code).join(', ')}
            </Notice>
          </div>
        )}
        <TraceMatrix report={report} />
      </section>

      <section className="sheet">
        <div className="sheet-head"><h2>Coverage items without a test</h2></div>
        {report.uncoveredItems.length === 0
          ? <p className="row soft">Every coverage item is exercised by at least one test.</p>
          : (
            <>
              <ul className="rows">
                {report.uncoveredItems.map((item) => (
                  <li key={item.code} className="row small" style={{ gridTemplateColumns: '72px 72px minmax(0, 1fr)', alignItems: 'baseline' }}>
                    <span className="code-id">{item.code}</span>
                    <span className="soft">{item.requirementCode}</span>
                    <span className="break">{itemKindLabel(item.kind)} ({techniqueLabel(item.technique)}): {item.description}</span>
                  </li>
                ))}
              </ul>
              <div className="sheet-pad" style={{ borderTop: '1px solid var(--line)' }}>
                <RunLauncher projectId={projectId} label={`Write tests for these ${plural(report.uncoveredItems.length, 'gap')}`}
                  request={{ kind: 'GENERATE_TESTS' }} busy={runs.active} onStarted={runs.setRun} />
              </div>
            </>
          )}
      </section>
    </>
  )
}

function Figure({ title, ratio }: { title: string; ratio: Ratio }) {
  const value = percent(ratio)
  return (
    <div className="stack-tight">
      <p className={`figure-value${value !== null && value < 100 ? ' partial' : ''}`}>{value === null ? 'None yet' : `${value}%`}</p>
      <Meter label={title} ratio={ratio} />
    </div>
  )
}
