import { afterEach, expect, it, vi } from 'vitest'
import { screen } from '@testing-library/react'
import { ReportStation } from './Report'
import { riskLevel } from './Requirements'
import { jsonReply, renderScreen } from '../../test/render'
import type { ReportView } from '../../types'

const report: ReportView = {
  markdown: '# Test completion report',
  report: {
    execution: { PASSED: 2, FAILED: 1, BLOCKED: 0, NOT_RUN: 1 },
    criteria: [
      { name: 'Requirement coverage', target: '>= 100%', actual: '100%', met: true },
      { name: 'Failed high-priority tests', target: '<= 0', actual: '1', met: false },
    ],
    residualRisks: ['TC-003 (high priority) failed.'],
    exitCriteriaMet: false,
    coverage: { requirements: { covered: 1, total: 1 }, items: { covered: 3, total: 3 }, techniques: [], matrix: [], testCaseCodes: [], uncoveredItems: [] },
  },
}

afterEach(() => vi.unstubAllGlobals())

it('shows each exit criterion in words and the residual risks', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) =>
    url === '/api/projects/p1/test-report' ? jsonReply(200, report) : jsonReply(200, { id: 'p1', name: 'Leave' })))
  renderScreen(<ReportStation projectId="p1" runs={{} as never} />)

  expect(await screen.findByText('Exit criteria are not met.')).toBeInTheDocument()
  expect(screen.getByText('Not met')).toBeInTheDocument()
  expect(screen.getByText('Met')).toBeInTheDocument()
  expect(screen.getByText('TC-003 (high priority) failed.')).toBeInTheDocument()
  expect(screen.getByText('Coverage items')).toBeInTheDocument()
  expect(screen.getByText('3 of 3')).toBeInTheDocument()
  expect(screen.getByText('≥ 100%')).toBeInTheDocument()
})

it('computes risk the same way as the server', () => {
  expect(riskLevel('HIGH', 'MEDIUM')).toBe('HIGH')
  expect(riskLevel('LOW', 'HIGH')).toBe('MEDIUM')
  expect(riskLevel('MEDIUM', 'MEDIUM')).toBe('MEDIUM')
  expect(riskLevel('LOW', 'MEDIUM')).toBe('LOW')
})
