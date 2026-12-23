import { useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { allPlanTestTypes, levelLabel, planTestTypeLabel, plural, priorityLabel, techniqueLabel, testTypeLabel } from '../../lib/format'
import { useWorkflow } from '../../lib/queries'
import type { AnalysisModule, BusinessAnalysis, PlanCase, PlanCaseType, PlanSuite, PlanTestType, SuitePlan, WorkflowDraft } from '../../types'
import { Chevron, Empty, ErrorNotice, Notice, Skeleton } from '../../components/ui'
import { RunLauncher } from '../../components/RunLauncher'
import { Comments, commentsByTarget, FirstDraft, openCount, ReviewBar, StaleNotice } from '../../components/Review'
import type { StationProps } from './Workspace'

const caseTypes: Record<PlanCaseType, string> = { POSITIVE: 'Positive', NEGATIVE: 'Negative', BOUNDARY: 'Boundary', EDGE: 'Edge case' }

/** The test manager's plan: suites per feature, grouped by module, each with test cases traced to functionalities. */
export function SuitesStation({ projectId, runs }: StationProps) {
  const workflow = useWorkflow(projectId)
  if (workflow.isPending) return <Skeleton rows={6} label="Loading the test plan" />
  if (workflow.isError) return <ErrorNotice error={workflow.error} />

  const { analysis, testPlan } = workflow.data
  const approved = analysis?.status === 'APPROVED'
  const head = (
    <div className="page-head">
      <h1>Test suites</h1>
      <p>
        The test plan for every module you approved: a suite for each feature, with normal, negative, boundary and edge
        cases. Each case names the test types it runs in, so you can pick out the regression, integration or API tests.
        Comment on any suite or case, let the AI apply your comments, then approve the plan.
      </p>
    </div>
  )

  if (!analysis || (!approved && !testPlan)) {
    return (
      <>
        {head}
        <div className="sheet">
          <Empty title="Approve the business analysis first"
            action={<Link className="btn btn-primary" to={`/projects/${projectId}/analysis`}>Go to Business analysis</Link>}>
            The test plan is built on the modules, features and functionalities you approved, so it only starts once the analysis is approved.
          </Empty>
        </div>
      </>
    )
  }

  const plan = (label: string) => (
    <RunLauncher projectId={projectId} label={label} request={{ kind: 'PLAN_TESTS' }} busy={runs.active} onStarted={runs.setRun}
      blocked={approved ? undefined : 'Approve the business analysis first.'} />
  )
  return (
    <>
      {head}
      {!testPlan && runs.active ? <Skeleton rows={6} label="Writing the test plan" /> : !testPlan
        ? (
          <FirstDraft title="Build the test plan" action={plan('Build the test plan')}>
            {plural(analysis.content.modules.length, 'module')} and {plural(analysis.content.modules.flatMap((m) => m.features).length, 'feature')} are
            planned one module at a time. Every functionality gets a normal case and an edge case.
          </FirstDraft>
        )
        : <Draft projectId={projectId} runs={runs} draft={testPlan} analysis={analysis} plan={plan} />}
    </>
  )
}

function Draft({ projectId, runs, draft, analysis, plan }: StationProps & {
  draft: WorkflowDraft<SuitePlan>; analysis: WorkflowDraft<BusinessAnalysis>; plan: (label: string) => ReactNode
}) {
  const content = draft.content
  const byTarget = commentsByTarget(draft.comments)
  const say = (target: string, label: string) => (
    <Comments projectId={projectId} stage="TEST_PLAN" targetId={target} label={label} comments={byTarget.get(target) ?? []} />
  )
  const cases = content.suites.flatMap((s) => s.cases)
  const [type, setType] = useState<PlanTestType | 'ALL'>('ALL')
  const [kind, setKind] = useState<PlanCaseType | 'ALL'>('ALL')
  const shown = (c: PlanCase) => (type === 'ALL' || c.testTypes.includes(type)) && (kind === 'ALL' || c.type === kind)
  const typed = cases.some((c) => c.testTypes.length > 0)
  const shownCount = cases.filter(shown).length
  const openOn = (target: string) => openCount(byTarget.get(target) ?? [])
  const coverage = draft.coverage
  const analysisApproved = analysis.status === 'APPROVED'
  const open = openCount(draft.comments) > 0
  const blocked = !analysisApproved ? 'Approve the changed analysis first.' : draft.stale ? 'Update the plan to the changed analysis first.' : undefined

  return (
    <>
      <ReviewBar projectId={projectId} stage="TEST_PLAN" draft={draft} runs={runs} reviseKind="REVISE_TEST_PLAN" what="test plan" blocked={blocked}>
        <p className="small">
          {plural(content.suites.length, 'suite')} and {plural(cases.length, 'test case')}.
          {coverage && <> Covers {coverage.covered} of {plural(coverage.functionalities, 'functionality', 'functionalities')}.</>}
        </p>
        {draft.stale && (
          <StaleNotice>
            {analysisApproved
              ? <>The AI can bring the plan in line with the analysis{open ? ' while it applies your comments' : ''}.</>
              : <>Approve the analysis again on the <Link to={`/projects/${projectId}/analysis`}>Business analysis</Link> step, then update the plan.</>}
          </StaleNotice>
        )}
        {draft.stale && analysisApproved && !open && (
          <RunLauncher projectId={projectId} label="Update the plan to the analysis" request={{ kind: 'REVISE_TEST_PLAN' }}
            busy={runs.active} onStarted={runs.setRun} />
        )}
      </ReviewBar>

      <section className="sheet sheet-pad stack" aria-labelledby="plan-head">
        <h2 id="plan-head">Plan</h2>
        <dl className="defs">
          <dt>Objective</dt><dd>{content.objective}</dd>
          <dt>Scope</dt><dd>{content.scope}</dd>
          <dt>Approach</dt><dd>{content.approach}</dd>
          <dt>Entry criteria</dt><dd><ul className="bullets">{content.entryCriteria.map((c) => <li key={c}>{c}</li>)}</ul></dd>
          <dt>Exit criteria</dt><dd><ul className="bullets">{content.exitCriteria.map((c) => <li key={c}>{c}</li>)}</ul></dd>
        </dl>
        <Comments projectId={projectId} stage="TEST_PLAN" targetId={null} label="the whole plan" comments={byTarget.get('') ?? []} />
      </section>

      <section className="sheet" aria-labelledby="types-head">
        <div className="sheet-head"><h2 id="types-head">Test cases by type</h2></div>
        {typed
          ? <TypeTable modules={analysis.content.modules} suites={content.suites} />
          : <div className="row"><Notice tone="gap" title="These cases have no test types yet.">This plan was written before cases had them. Build the plan again, below, to add them.</Notice></div>}
        <div className="row stack-tight">
          {typed && (
            <div className="filters" role="group" aria-label="Filter by test type">
              <button className="filter" aria-pressed={type === 'ALL'} onClick={() => setType('ALL')}>All types {cases.length}</button>
              {usedTypes(cases).map((t) => (
                <button key={t} className="filter" aria-pressed={type === t} onClick={() => setType(t)}>
                  {planTestTypeLabel(t)} {countOf(cases, t)}
                </button>
              ))}
            </div>
          )}
          <div className="filters" role="group" aria-label="Filter by kind of case">
            <button className="filter" aria-pressed={kind === 'ALL'} onClick={() => setKind('ALL')}>All cases</button>
            {(Object.keys(caseTypes) as PlanCaseType[]).map((k) => (
              <button key={k} className="filter" aria-pressed={kind === k} onClick={() => setKind(k)}>
                {caseTypes[k]} {cases.filter((c) => c.type === k).length}
              </button>
            ))}
          </div>
          <p className="small soft" role="status">
            Showing {shownCount} of {plural(cases.length, 'test case')}.
            {kind === 'EDGE' && ' Edge cases are situations that rarely happen to users, or that nobody expects to happen.'}
          </p>
        </div>
      </section>

      {analysis.content.modules.map((module) => {
        const suites = module.features.flatMap((f) => content.suites.filter((s) => s.featureId === f.id && s.cases.some(shown)))
        if (suites.length === 0) return null
        return (
          <section key={module.id} className="stack-tight" aria-labelledby={`pm-${module.id}`}>
            <h2 id={`pm-${module.id}`} className="module-title"><span className="code-id soft">{module.id}</span> {module.name}</h2>
            {suites.map((suite) => (
              <SuiteSheet key={suite.id} suite={suite} cases={suite.cases.filter(shown)} say={say} openOn={openOn}
                feature={module.features.find((f) => f.id === suite.featureId)?.name ?? suite.featureId} />
            ))}
          </section>
        )
      })}

      <details className="sheet sheet-pad">
        <summary>Start over</summary>
        <div className="stack-tight" style={{ marginTop: 'var(--s3)' }}>
          <p className="small soft">Writes the plan again from the approved analysis. The current draft and its comments are replaced.</p>
          {plan('Build the plan again')}
        </div>
      </details>
    </>
  )
}

const countOf = (cases: PlanCase[], type: PlanTestType) => cases.filter((c) => c.testTypes.includes(type)).length
const usedTypes = (cases: PlanCase[]) => allPlanTestTypes.filter((t) => countOf(cases, t) > 0)

/** How many cases of each test type every module has. A case in two runs counts in both, so a row can add up to more than its total. */
function TypeTable({ modules, suites }: { modules: AnalysisModule[]; suites: PlanSuite[] }) {
  const casesOf = (m: AnalysisModule) => suites.filter((s) => m.features.some((f) => f.id === s.featureId)).flatMap((s) => s.cases)
  const types = usedTypes(suites.flatMap((s) => s.cases))
  return (
    <div className="table-wrap">
      <table className="table type-table">
        <thead>
          <tr><th scope="col">Module</th>{types.map((t) => <th key={t} scope="col">{planTestTypeLabel(t)}</th>)}<th scope="col">Edge</th><th scope="col">Total</th></tr>
        </thead>
        <tbody>
          {modules.map((m) => {
            const cases = casesOf(m)
            return (
              <tr key={m.id}>
                <th scope="row">{m.name}</th>
                {types.map((t) => <td key={t}>{countOf(cases, t)}</td>)}
                <td>{cases.filter((c) => c.type === 'EDGE').length}</td>
                <td>{cases.length}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

function SuiteSheet({ suite, cases, feature, say, openOn }: {
  suite: PlanSuite; cases: PlanCase[]; feature: string; say: (target: string, label: string) => ReactNode; openOn: (target: string) => number
}) {
  const [open, setOpen] = useState<string | null>(null)
  return (
    <section className="sheet" aria-labelledby={`s-${suite.id}`}>
      <div className="sheet-head module-head">
        <div className="stack-tight">
          <h3 id={`s-${suite.id}`}><span className="code-id soft">{suite.id}</span> {suite.name}</h3>
          <p className="small soft">Feature {suite.featureId}: {feature}{suite.description && <> · {suite.description}</>}</p>
        </div>
        <span className="small soft">{cases.length === suite.cases.length ? plural(cases.length, 'case') : `${cases.length} of ${plural(suite.cases.length, 'case')}`}</span>
      </div>
      <div className="row">{say(suite.id, `suite ${suite.id}`)}</div>
      <ul className="rows">
        {cases.map((c) => (
          <CaseRow key={c.id} testCase={c} comments={openOn(c.id)} open={open === c.id} onToggle={() => setOpen(open === c.id ? null : c.id)} say={say} />
        ))}
      </ul>
    </section>
  )
}

function CaseRow({ testCase, comments, open, onToggle, say }: {
  testCase: PlanCase; comments: number; open: boolean; onToggle: () => void; say: (target: string, label: string) => ReactNode
}) {
  const bodyId = `case-${testCase.id}`
  return (
    <li>
      <button className="row-toggle cols-plan-case" aria-expanded={open} aria-controls={bodyId} onClick={onToggle}>
        <Chevron />
        <span className="code-id">{testCase.id}</span>
        <span className="row-title">
          {testCase.title}
          {comments > 0 && <span className="badge badge-gap" style={{ marginLeft: 8 }}>{plural(comments, 'open comment')}</span>}
          {testCase.testTypes.length > 0 && <span className="case-types">{testCase.testTypes.map(planTestTypeLabel).join(', ')}</span>}
        </span>
        <span className="tag">{caseTypes[testCase.type]}</span>
        <span className="tag">{priorityLabel(testCase.priority)}</span>
      </button>
      {open && (
        <div className="row-body stack" id={bodyId}>
          <dl className="defs">
            <dt>Checks</dt><dd>{testCase.functionalityIds.join(', ')}</dd>
            {testCase.testTypes.length > 0 && <><dt>Runs in</dt><dd>{testCase.testTypes.map(planTestTypeLabel).join(', ')}</dd></>}
            {testCase.level && <><dt>ISTQB level</dt><dd>{levelLabel(testCase.level)}</dd></>}
            {testCase.istqbTypes && testCase.istqbTypes.length > 0 && <><dt>ISTQB types</dt><dd>{testCase.istqbTypes.map(testTypeLabel).join(', ')}</dd></>}
            {testCase.edgeReason && <><dt>Why it is rare</dt><dd>{testCase.edgeReason}</dd></>}
            {testCase.technique && <><dt>Technique</dt><dd>{techniqueLabel(testCase.technique)}</dd></>}
            {testCase.preconditions && <><dt>Preconditions</dt><dd>{testCase.preconditions}</dd></>}
            {testCase.testData && <><dt>Test data</dt><dd>{testCase.testData}</dd></>}
          </dl>
          <div className="table-wrap">
            <table className="table">
              <thead><tr><th scope="col">#</th><th scope="col">Action</th><th scope="col">Expected result</th></tr></thead>
              <tbody>
                {testCase.steps.map((step, i) => (
                  <tr key={i}><td>{i + 1}</td><td>{step.action}</td><td>{step.expected}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
          {say(testCase.id, `test case ${testCase.id}`)}
        </div>
      )}
    </li>
  )
}
