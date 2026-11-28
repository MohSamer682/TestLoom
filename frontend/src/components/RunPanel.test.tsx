import { expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import { RunPanel } from './RunPanel'
import type { Run } from '../types'

const run = (patch: Partial<Run>): Run => ({
  id: 'r1', kind: 'GENERATE_TESTS', status: 'RUNNING', error: null, startedAt: '2026-11-16T10:00:00Z', finishedAt: null,
  stages: [
    { name: 'DESIGN', status: 'SUCCEEDED', detail: '14 test conditions', inputTokens: 5200, outputTokens: 1800 },
    { name: 'WRITE', status: 'RUNNING', detail: 'Batch 2 of 5', inputTokens: 900, outputTokens: 300 },
    { name: 'GAP_FILL', status: 'QUEUED', detail: '', inputTokens: 0, outputTokens: 0 },
  ],
  ...patch,
})

it('lists each stage with its state in words', () => {
  render(<RunPanel run={run({})} />)

  expect(screen.getByText('Design test conditions')).toBeInTheDocument()
  expect(screen.getByText('Done. 14 test conditions')).toBeInTheDocument()
  expect(screen.getByText('In progress. Batch 2 of 5')).toBeInTheDocument()
  expect(screen.getByText('Waiting')).toBeInTheDocument()
})

it('shows why a run failed and what was kept', () => {
  render(<RunPanel run={run({ status: 'FAILED', error: 'The provider rejected the API key (401).' })} />)

  expect(screen.getByRole('alert')).toHaveTextContent('The provider rejected the API key (401).')
  expect(screen.getByRole('alert')).toHaveTextContent('Finished stages are kept. Start the run again to continue.')
})

it('totals the tokens the run used on the user’s key', () => {
  render(<RunPanel run={run({ status: 'SUCCEEDED' })} />)

  expect(screen.getByText('Used 6,100 input and 2,100 output tokens.')).toBeInTheDocument()
})

it('offers the next step once a run has finished', () => {
  render(<RunPanel run={run({ status: 'SUCCEEDED' })} next={<a href="/tests">Review the test cases</a>} />)

  expect(screen.getByRole('link', { name: 'Review the test cases' })).toBeInTheDocument()
})

it('does not offer the next step while the run is still going', () => {
  render(<RunPanel run={run({})} next={<a href="/tests">Review the test cases</a>} />)

  expect(screen.queryByRole('link', { name: 'Review the test cases' })).not.toBeInTheDocument()
})
