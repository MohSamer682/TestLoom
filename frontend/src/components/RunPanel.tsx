import type { ReactNode } from 'react'
import { stageLabel } from '../lib/format'
import type { Run, RunKind, RunStage } from '../types'
import { Notice } from './ui'

const titles: Record<RunKind, string> = {
  ANALYSE: 'Analysing documents',
  GENERATE_TESTS: 'Generating test cases',
  AUTOMATE: 'Generating automation project',
  BUSINESS_ANALYSIS: 'Analysing the requirements',
  REVISE_ANALYSIS: 'Revising the analysis',
  PLAN_TESTS: 'Building the test plan',
  REVISE_TEST_PLAN: 'Revising the test plan',
}

export const isActive = (run: Run | null | undefined): run is Run =>
  !!run && (run.status === 'QUEUED' || run.status === 'RUNNING')

function stageState({ status, detail }: RunStage): string {
  if (status === 'QUEUED') return 'Waiting'
  const word = status === 'RUNNING' ? 'In progress' : status === 'SUCCEEDED' ? 'Done' : 'Failed'
  return detail ? `${word}. ${detail}` : word
}

/** Progress of a pipeline run, stage by stage. */
export function RunPanel({ run, next }: { run: Run; next?: ReactNode }) {
  const tokens = run.stages.reduce(
    (sum, stage) => ({ input: sum.input + stage.inputTokens, output: sum.output + stage.outputTokens }),
    { input: 0, output: 0 },
  )
  return (
    <section className={`run${run.status === 'FAILED' ? ' failed' : ''}${isActive(run) ? ' active' : ''}`} aria-label={titles[run.kind]}>
      <div className="cluster">
        {isActive(run) && <span className="spinner" aria-hidden="true" />}
        <h2>{titles[run.kind]}{run.status === 'SUCCEEDED' && ': finished'}{run.status === 'FAILED' && ': stopped'}</h2>
      </div>
      <ol className="run-stages" aria-live="polite">
        {run.stages.map((stage) => (
          <li key={stage.name} className={`run-stage ${stage.status}`}>
            <span className="run-mark" aria-hidden="true" />
            <span>
              <strong>{stageLabel(stage.name)}</strong>
              <span className="soft" style={{ display: 'block' }}>{stageState(stage)}</span>
            </span>
          </li>
        ))}
      </ol>
      {run.status === 'FAILED' && (
        <div style={{ marginTop: 'var(--s3)' }}>
          <Notice tone="bad" title={run.error ?? 'The run stopped unexpectedly.'}>
            Finished stages are kept. Start the run again to continue.
          </Notice>
        </div>
      )}
      {run.status !== 'QUEUED' && tokens.input + tokens.output > 0 && (
        <p className="small soft" style={{ marginTop: 'var(--s3)' }}>
          Used {tokens.input.toLocaleString('en')} input and {tokens.output.toLocaleString('en')} output tokens.
        </p>
      )}
      {run.status === 'SUCCEEDED' && next && <p style={{ marginTop: 'var(--s3)' }}>{next}</p>}
    </section>
  )
}
