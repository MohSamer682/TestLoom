import { expect, it } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import { Meter, TraceMatrix, Weave } from './coverage'
import type { CoverageReport } from '../types'

const report: CoverageReport = {
  requirements: { covered: 1, total: 2 },
  items: { covered: 2, total: 3 },
  techniques: [],
  matrix: [
    { code: 'REQ-001', title: 'Submit a leave request', priority: 'HIGH', testCaseCodes: ['TC-001', 'TC-003'] },
    { code: 'REQ-002', title: 'Manager approval', priority: 'MEDIUM', testCaseCodes: [] },
  ],
  testCaseCodes: ['TC-001', 'TC-002', 'TC-003'],
  uncoveredItems: [],
}

it('says in words which requirement has no test, not only by colour', () => {
  render(<TraceMatrix report={report} />)

  const uncovered = screen.getByRole('row', { name: /REQ-002/ })
  expect(within(uncovered).getByText('No test')).toBeInTheDocument()
  const covered = screen.getByRole('row', { name: /REQ-001/ })
  expect(within(covered).getByText('2 tests')).toBeInTheDocument()
})

it('gives every link a text alternative naming both ends', () => {
  render(<TraceMatrix report={report} />)

  const covered = screen.getByRole('row', { name: /REQ-001/ })
  expect(within(covered).getByText('Covered by TC-003')).toBeInTheDocument()
  expect(within(covered).queryByText('Covered by TC-002')).not.toBeInTheDocument()
})

it('describes a weave strip as a count', () => {
  render(<Weave items={[{ covered: true }, { covered: true }, { covered: false }]} />)

  expect(screen.getByText('2 of 3')).toBeInTheDocument()
})

it('shows no weave before any coverage item exists', () => {
  const { container } = render(<Weave items={[]} />)

  expect(container).toHaveTextContent('Not designed yet')
})

it('labels a meter with the count and does not print NaN for an empty total', () => {
  render(<Meter label="Partitions" ratio={{ covered: 0, total: 0 }} />)

  expect(screen.getByText('Nothing to cover yet')).toBeInTheDocument()
  expect(screen.queryByRole('progressbar')).not.toBeInTheDocument()
})
