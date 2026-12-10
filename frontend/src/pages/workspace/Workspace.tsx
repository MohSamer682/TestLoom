import { useEffect } from 'react'
import { ClipboardCheck, ClipboardList, Code2, Network, FileCheck2, FileText, Grid3x3, ListChecks, NotebookPen, type LucideIcon } from 'lucide-react'
import { Link, Navigate, NavLink, useParams } from 'react-router-dom'
import { percent, plural } from '../../lib/format'
import { initials } from '../../components/AppShell'
import { useBundles, useCoverage, useDocuments, useProject, useRequirements, useTestCases, useWorkflow } from '../../lib/queries'
import { PlanStation } from './Plan'
import { ReportStation } from './Report'
import { useRun, type RunController } from '../../lib/useRun'
import { ErrorNotice, Skeleton } from '../../components/ui'
import { RunPanel } from '../../components/RunPanel'
import { openCount } from '../../components/Review'
import type { RunKind, WorkflowDraft } from '../../types'
import { DocumentsStation } from './Documents'
import { RequirementsStation } from './Requirements'
import { TestsStation } from './Tests'
import { CoverageStation } from './Coverage'
import { AutomationStation } from './Automation'
import { AnalysisStation } from './Analysis'
import { SuitesStation } from './Suites'

export interface StationProps { projectId: string; runs: RunController }

const stations = [
  { slug: 'documents', name: 'Documents', Component: DocumentsStation, Icon: FileText },
  { slug: 'analysis', name: 'Business analysis', Component: AnalysisStation, Icon: Network },
  { slug: 'suites', name: 'Test suites', Component: SuitesStation, Icon: ClipboardList },
  { slug: 'requirements', name: 'Requirements', Component: RequirementsStation, Icon: ListChecks },
  { slug: 'plan', name: 'Test plan', Component: PlanStation, Icon: NotebookPen },
  { slug: 'tests', name: 'Test cases', Component: TestsStation, Icon: ClipboardCheck },
  { slug: 'coverage', name: 'Coverage', Component: CoverageStation, Icon: Grid3x3 },
  { slug: 'automation', name: 'Automation', Component: AutomationStation, Icon: Code2 },
  { slug: 'report', name: 'Test report', Component: ReportStation, Icon: FileCheck2 },
] as const satisfies readonly { slug: string; name: string; Component: (props: StationProps) => unknown; Icon: LucideIcon }[]

const nextStep: Record<RunKind, { slug: string; label: string } | null> = {
  ANALYSE: { slug: 'requirements', label: 'Review the requirements' },
  GENERATE_TESTS: { slug: 'tests', label: 'Review the test cases' },
  AUTOMATE: null,
  BUSINESS_ANALYSIS: { slug: 'analysis', label: 'Review the analysis' },
  REVISE_ANALYSIS: { slug: 'analysis', label: 'Review the new version' },
  PLAN_TESTS: { slug: 'suites', label: 'Review the test plan' },
  REVISE_TEST_PLAN: { slug: 'suites', label: 'Review the new version' },
}

export function Workspace() {
  const { projectId = '', station } = useParams()
  const project = useProject(projectId)
  const runs = useRun(projectId)
  const current = stations.find((s) => s.slug === station)
  // A finished run's summary is shown once: leaving the step it finished on clears it.
  const { acknowledge } = runs
  useEffect(() => acknowledge, [station, acknowledge])

  if (!current) return <Navigate to={`/projects/${projectId}/documents`} replace />
  if (project.isPending) return <div className="page"><Skeleton rows={6} label="Opening project" /></div>
  if (project.isError) {
    return (
      <main className="page stack">
        <ErrorNotice error={project.error} title="This project could not be opened." />
        <Link to="/">Back to projects</Link>
      </main>
    )
  }

  const { run } = runs
  // A run in progress or a failure always shows; a success shows until the user has seen it finish.
  const showRun = run && (run.status !== 'SUCCEEDED' || runs.justFinished)
  const next = run && nextStep[run.kind]
  return (
    <div className="workspace">
      <aside className="rail">
        <p className="rail-project" data-initials={initials(project.data.name)}>{project.data.name}</p>
        <Link to="/" className="rail-back">All projects</Link>
        <p className="stations-label" aria-hidden="true">Stations</p>
        <Rail projectId={projectId} />
      </aside>
      <main className="station-pane stack" id="main" tabIndex={-1}>
        {showRun && (
          <RunPanel run={run} next={next && next.slug !== current.slug
            ? <Link to={`/projects/${projectId}/${next.slug}`}>{next.label}</Link> : undefined} />
        )}
        <current.Component projectId={projectId} runs={runs} />
      </main>
    </div>
  )
}

/** The test process as a thread through the stations, each showing where it stands. */
function Rail({ projectId }: { projectId: string }) {
  const documents = useDocuments(projectId).data
  const requirements = useRequirements(projectId).data
  const testCases = useTestCases(projectId).data
  const coverage = useCoverage(projectId).data
  const bundles = useBundles(projectId).data
  const workflow = useWorkflow(projectId).data

  const approved = requirements?.filter((r) => r.status === 'APPROVED').length ?? 0
  const waiting = requirements?.filter((r) => r.status === 'NEEDS_REVIEW').length ?? 0
  const covered = coverage ? percent(coverage.requirements) : null
  const executed = testCases?.filter((t) => t.status !== 'REJECTED' && t.executionStatus !== 'NOT_RUN').length ?? 0

  const state: Record<(typeof stations)[number]['slug'], { text: string; done: boolean }> = {
    documents: {
      text: documents?.length ? `${documents.length} uploaded` : 'Start here',
      done: !!documents?.length,
    },
    analysis: draftState(workflow?.analysis, 'Not analysed yet'),
    suites: draftState(workflow?.testPlan, workflow?.analysis?.status === 'APPROVED' ? 'Not planned yet' : 'Needs an approved analysis'),
    requirements: {
      text: requirements?.length ? `${approved} of ${requirements.length} approved` : 'Not analysed yet',
      done: !!requirements?.length && waiting === 0 && approved > 0,
    },
    tests: {
      text: testCases?.length ? plural(testCases.length, 'test case') : 'Not generated yet',
      done: !!testCases?.length,
    },
    plan: {
      text: approved ? `Covers ${plural(approved, 'requirement')}` : 'Needs approved requirements',
      done: approved > 0,
    },
    coverage: {
      text: covered === null ? 'Nothing to measure yet' : `${covered}% of requirements`,
      done: covered === 100,
    },
    automation: {
      text: bundles?.length ? plural(bundles.length, 'project') : 'Not generated yet',
      done: !!bundles?.length,
    },
    report: {
      text: executed ? `${executed} of ${plural(testCases?.length ?? 0, 'test')} run` : 'No results yet',
      done: !!testCases?.length && executed === testCases.length,
    },
  }

  return (
    <nav className="stations" aria-label="Project steps">
      {stations.map(({ slug, name, Icon }) => (
        <NavLink key={slug} to={`/projects/${projectId}/${slug}`}
          className={`station${state[slug].done ? ' done' : ''}`}>
          <span className="station-node" aria-hidden="true" />
          <span>
            <span className="station-name"><Icon className="icon" aria-hidden="true" />{name}</span>
            <span className="station-state">{state[slug].text}</span>
          </span>
        </NavLink>
      ))}
    </nav>
  )
}

function draftState(draft: WorkflowDraft<unknown> | null | undefined, empty: string) {
  if (!draft) return { text: empty, done: false }
  const open = openCount(draft.comments)
  if (draft.status === 'APPROVED') return { text: `Version ${draft.version} approved`, done: true }
  return { text: open ? `${plural(open, 'open comment')}` : `Draft version ${draft.version}`, done: false }
}
