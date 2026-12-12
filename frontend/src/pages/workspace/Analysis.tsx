import { Link } from 'react-router-dom'
import { plural, priorityLabel } from '../../lib/format'
import { useDocuments, useWorkflow } from '../../lib/queries'
import type { ReactNode } from 'react'
import type { AnalysisFeature, AnalysisModule, BusinessAnalysis, WorkflowDraft } from '../../types'
import { ErrorNotice, PriorityTag, Skeleton } from '../../components/ui'
import { RunLauncher } from '../../components/RunLauncher'
import { Comments, commentsByTarget, FirstDraft, ReviewBar } from '../../components/Review'
import type { StationProps } from './Workspace'

/** The business analyst's draft: modules, their features and the functionalities each feature needs. */
export function AnalysisStation({ projectId, runs }: StationProps) {
  const workflow = useWorkflow(projectId)
  const documents = useDocuments(projectId)
  if (workflow.isPending) return <Skeleton rows={6} label="Loading the analysis" />
  if (workflow.isError) return <ErrorNotice error={workflow.error} />

  const draft = workflow.data.analysis
  const noDocuments = documents.data?.length === 0
  const launcher = (label: string) => (
    <RunLauncher projectId={projectId} label={label} request={{ kind: 'BUSINESS_ANALYSIS' }} busy={runs.active} onStarted={runs.setRun}
      blocked={noDocuments ? 'Upload a requirements document first.' : undefined} />
  )

  return (
    <>
      <div className="page-head">
        <h1>Business analysis</h1>
        <p>
          The AI reads your requirements as a business analyst: it extracts what the system must do, groups those
          functionalities into features and the features into modules. Comment on anything that is wrong or missing,
          let the AI apply your comments, and approve the analysis when it is right. The test plan is built on it.
        </p>
      </div>

      {!draft
        ? (
          <FirstDraft title="Analyse the requirements" action={launcher('Analyse the requirements')}>
            {noDocuments
              ? <>Start by uploading the requirements on the <Link to={`/projects/${projectId}/documents`}>Documents</Link> step.</>
              : 'Every uploaded document is read. Unclear or missing points come back as open questions instead of guesses.'}
          </FirstDraft>
        )
        : <Draft projectId={projectId} runs={runs} draft={draft} launcher={launcher} />}
    </>
  )
}

function Draft({ projectId, runs, draft, launcher }: StationProps & {
  draft: WorkflowDraft<BusinessAnalysis>; launcher: (label: string) => ReactNode
}) {
  const analysis = draft.content
  const byTarget = commentsByTarget(draft.comments)
  const features = analysis.modules.flatMap((m) => m.features)
  const functionalities = features.flatMap((f) => f.functionalities)
  const say = (target: string, label: string) => (
    <Comments projectId={projectId} stage="ANALYSIS" targetId={target} label={label} comments={byTarget.get(target) ?? []} />
  )

  return (
    <>
      <ReviewBar projectId={projectId} stage="ANALYSIS" draft={draft} runs={runs} reviseKind="REVISE_ANALYSIS" what="analysis">
        <p className="small">
          {plural(analysis.modules.length, 'module')}, {plural(features.length, 'feature')} and {plural(functionalities.length, 'functionality', 'functionalities')}.
          {draft.status === 'APPROVED' && <> <Link to={`/projects/${projectId}/suites`}>Build the test plan</Link> on it.</>}
        </p>
      </ReviewBar>

      <section className="sheet sheet-pad stack" aria-labelledby="analysis-summary">
        <h2 id="analysis-summary">Summary</h2>
        <p>{analysis.summary}</p>
        {analysis.openQuestions.length > 0 && (
          <div className="stack-tight">
            <h3>Open questions</h3>
            <ul className="bullets">{analysis.openQuestions.map((q) => <li key={q}>{q}</li>)}</ul>
          </div>
        )}
        <Comments projectId={projectId} stage="ANALYSIS" targetId={null} label="the whole analysis" comments={byTarget.get('') ?? []} />
      </section>

      {analysis.modules.map((module) => <ModuleSheet key={module.id} module={module} say={say} />)}

      <details className="sheet sheet-pad">
        <summary>Start over</summary>
        <div className="stack-tight" style={{ marginTop: 'var(--s3)' }}>
          <p className="small soft">Analyses the documents again from scratch. The current draft and its comments are replaced.</p>
          {launcher('Analyse again')}
        </div>
      </details>
    </>
  )
}

function ModuleSheet({ module, say }: { module: AnalysisModule; say: (target: string, label: string) => ReactNode }) {
  return (
    <section className="sheet" aria-labelledby={`m-${module.id}`}>
      <div className="sheet-head module-head">
        <div className="stack-tight">
          <h2 id={`m-${module.id}`}><span className="code-id soft">{module.id}</span> {module.name}</h2>
          {module.description && <p className="small soft">{module.description}</p>}
        </div>
      </div>
      <div className="row">{say(module.id, `module ${module.id}`)}</div>
      <ul className="rows">
        {module.features.map((feature) => <FeatureRow key={feature.id} feature={feature} say={say} />)}
      </ul>
    </section>
  )
}

function FeatureRow({ feature, say }: { feature: AnalysisFeature; say: (target: string, label: string) => ReactNode }) {
  return (
    <li className="feature stack">
      <div className="spread">
        <h3><span className="code-id soft">{feature.id}</span> {feature.name}</h3>
        <span>
          {feature.likelihood && feature.impact && (
            <span className="small soft">Likelihood {priorityLabel(feature.likelihood)}, impact {priorityLabel(feature.impact)} </span>
          )}
          <PriorityTag priority={feature.priority} />
        </span>
      </div>
      {feature.description && <p className="soft">{feature.description}</p>}
      {say(feature.id, `feature ${feature.id}`)}
      <ol className="functionalities">
        {feature.functionalities.map((fn) => (
          <li key={fn.id} className="functionality stack-tight">
            <p><span className="code-id">{fn.id}</span> <strong>{fn.name}</strong></p>
            <p>{fn.description}</p>
            {fn.businessRules.length > 0 && <ul className="bullets small">{fn.businessRules.map((r) => <li key={r}>{r}</li>)}</ul>}
            <p className="small soft">{fn.actor && <>Actor: {fn.actor} · </>}Source: {fn.sourceRef}</p>
            {say(fn.id, `functionality ${fn.id}`)}
          </li>
        ))}
      </ol>
    </li>
  )
}
