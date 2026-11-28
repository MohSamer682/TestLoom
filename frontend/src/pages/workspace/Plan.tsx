import { Download } from 'lucide-react'
import { Link } from 'react-router-dom'
import { levelLabel, techniqueLabel, testTypeLabel } from '../../lib/format'
import { downloadText } from '../../lib/download'
import { useTestPlan } from '../../lib/queries'
import type { Technique } from '../../types'
import { Empty, ErrorNotice, PriorityTag, Skeleton } from '../../components/ui'
import type { StationProps } from './Workspace'

/** The ISTQB test plan (CTFL 5.1.1), assembled by the server from this project's data. */
export function PlanStation({ projectId }: StationProps) {
  const query = useTestPlan(projectId)
  if (query.isPending) return <Skeleton rows={8} label="Building the test plan" />
  if (query.isError) return <ErrorNotice error={query.error} />
  const { plan, markdown } = query.data

  if (plan.inScope.length === 0) {
    return (
      <div className="sheet">
        <Empty title="No test plan yet"
          action={<Link className="btn btn-primary" to={`/projects/${projectId}/requirements`}>Go to Requirements</Link>}>
          The plan is built from approved requirements and their risk. Approve at least one requirement and it appears here.
        </Empty>
      </div>
    )
  }

  const techniques = Object.entries(plan.techniques) as [Technique, string[]][]
  return (
    <>
      <div className="page-head spread" style={{ alignItems: 'flex-start' }}>
        <div>
          <h1>Test plan</h1>
          <p>Built from the test basis, the approved requirements, their risk and the techniques chosen. It updates as the project changes.</p>
        </div>
        <button className="btn btn-small" onClick={() => downloadText(`test-plan-${slug(plan.project.name)}.md`, markdown)}>
          <Download className="icon" aria-hidden="true" />Download as Markdown
        </button>
      </div>

      <Section title="1. Context and test basis">
        <p>{plan.project.description}</p>
        <ul className="bullets">{plan.testBasis.map((b) => <li key={b}>{b}</li>)}</ul>
      </Section>

      <Section title="2. Scope">
        <p><strong style={{ display: 'inline' }}>In scope:</strong> {plan.inScope.join(', ')}</p>
        <p className="soft">Out of scope:</p>
        <ul className="bullets">{plan.outOfScope.map((o) => <li key={o}>{o}</li>)}</ul>
      </Section>

      <Section title="3. Test objectives">
        <ul className="bullets">{plan.objectives.map((o) => <li key={o}>{o}</li>)}</ul>
      </Section>

      <section className="sheet" aria-labelledby="plan-risk">
        <div className="sheet-head"><h2 id="plan-risk">4. Risk register</h2></div>
        <div className="table-wrap">
          <table className="table table-stack">
            <thead><tr><th>Requirement</th><th>Title</th><th>Risk level</th><th>Mitigation</th></tr></thead>
            <tbody>
              {plan.riskRegister.map((r) => (
                <tr key={r.code}><td className="code-id cell-title">{r.code}</td><td data-label="Title">{r.title}</td><td><PriorityTag priority={r.risk} /></td><td className="small" data-label="Mitigation">{r.mitigation}</td></tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <Section title="5. Test approach">
        <dl className="defs">
          <dt>Test levels</dt><dd>{plan.levels.map(levelLabel).join(', ')}</dd>
          <dt>Test types</dt><dd>{plan.types.map(testTypeLabel).join(', ')}</dd>
          <dt>Techniques</dt>
          <dd>
            {techniques.length
              ? <ul className="bullets">{techniques.map(([t, codes]) => <li key={t}>{techniqueLabel(t)}: {codes.join(', ')}</li>)}</ul>
              : <span className="soft">Chosen when test cases are generated.</span>}
          </dd>
          <dt>Automation</dt><dd>{plan.automationApproach}</dd>
        </dl>
      </Section>

      <div className="form-grid">
        <Section title="6. Entry criteria"><ul className="bullets">{plan.entryCriteria.map((e) => <li key={e}>{e}</li>)}</ul></Section>
        <Section title="7. Exit criteria">
          <ul className="bullets">
            <li>Requirement coverage of at least {plan.exitCriteria.minRequirementCoveragePct}%.</li>
            <li>Coverage item coverage of at least {plan.exitCriteria.minItemCoveragePct}%.</li>
            {plan.exitCriteria.allHighRiskCovered && <li>Every high-risk requirement has at least one test.</li>}
            <li>{atMost(plan.exitCriteria.maxOpenHighFindings, 'open high-severity review findings')}</li>
            {plan.exitCriteria.allHighPriorityExecuted && <li>Every high-priority test has been executed.</li>}
            <li>{atMost(plan.exitCriteria.maxFailedHighPriority, 'failed high-priority tests')}</li>
          </ul>
        </Section>
      </div>

      <Section title="8. Deliverables"><ul className="bullets">{plan.deliverables.map((d) => <li key={d}>{d}</li>)}</ul></Section>
      <Section title="9. Environment and test data"><p className="break">{plan.project.sutNotes || 'Not described yet. Add notes about the system under test to the project.'}</p></Section>
    </>
  )
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="sheet sheet-pad stack-tight">
      <h2>{title}</h2>
      {children}
    </section>
  )
}

export const slug = (name: string) => name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'project'

const atMost = (max: number, what: string) => `${max === 0 ? 'No' : `No more than ${max}`} ${what}.`
