import { afterEach, expect, it, vi } from 'vitest'
import { screen } from '@testing-library/react'
import { ReportStation } from './Report'
import { riskLevel } from './Requirements'
import { jsonReply, renderScreen } from '../../test/render'
import type { ExecutionReport, ReportView } from '../../types'

const execution: ExecutionReport = {
  summary: {
    total: 4, executed: 3, passed: 2, failed: 1, blocked: 0, notRun: 1, executionRatePct: 75, passRatePct: 67, durationMs: 4200,
    unresolvedDefects: 1, flakyTests: 1, regressions: 1, builds: ['1.0', '1.1'], environments: ['staging'],
    firstResult: '2026-12-01T10:00:00Z', lastResult: '2026-12-02T10:00:00Z',
  },
  readiness: { verdict: 'NOT_READY', reasons: ['Exit criterion not met: Failed high-priority tests (1, target <= 0).'] },
  defectChecks: [{ name: 'Unresolved critical defects', target: '<= 0', actual: '0', met: true }],
  breakdowns: { 'Risk level': [{ name: 'High', total: 4, passed: 2, failed: 1, blocked: 0, notRun: 1, passRatePct: 67 }] },
  requirements: [{ code: 'REQ-001', title: 'Submit', feature: 'Leave', priority: 'HIGH', verdict: 'FAILED', tests: 4, passed: 2, failed: 1, blocked: 0, notRun: 1, defects: ['DEF-001'] }],
  failures: [{ code: 'TC-003', title: 'Zero days', priority: 'HIGH', suite: 'Leave', actualResult: 'Accepted 0 days', defects: [], regression: true, needsTriage: true }],
  impediments: [],
  trend: [
    { build: '1.0', at: '2026-12-01T10:00:00Z', passed: 3, failed: 0, blocked: 0, notRun: 0, passRatePct: 100 },
    { build: '1.1', at: '2026-12-02T10:00:00Z', passed: 2, failed: 1, blocked: 0, notRun: 0, passRatePct: 67 },
  ],
  flaky: [{ code: 'TC-002', title: 'Low', flips: 2, passedOnRetry: false, recent: ['PASSED', 'FAILED', 'PASSED'] }],
  slowest: [{ code: 'TC-001', title: 'Valid', durationMs: 1500 }],
  defects: {
    total: 1, unresolvedBySeverity: { CRITICAL: 0, HIGH: 1, MEDIUM: 0, LOW: 0 },
    byStatus: { OPEN: 1, FIXED: 0, REOPENED: 0, DEFERRED: 0, CLOSED: 0, REJECTED: 0, DUPLICATE: 0 }, notFixed: [], awaitingConfirmation: [],
  },
  metrics: [{ group: 'Defects', name: 'Defects per executed test', value: '0.33' }],
}

const report: ReportView = {
  markdown: '# Test report',
  execution,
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
    url === '/api/projects/p1/test-report' ? jsonReply(200, report)
      : url === '/api/projects/p1/defects' ? jsonReply(200, [])
      : jsonReply(200, { id: 'p1', name: 'Leave' })))
  renderScreen(<ReportStation projectId="p1" runs={{} as never} />)

  expect(await screen.findByText('Not ready to release.')).toBeInTheDocument()
  expect(screen.getByText('Not met')).toBeInTheDocument()
  expect(screen.getAllByText('Met')).toHaveLength(2)
  expect(screen.getByText('TC-003 (high priority) failed.')).toBeInTheDocument()
  expect(screen.getByText('Coverage items')).toBeInTheDocument()
  expect(screen.getByText('3 of 3')).toBeInTheDocument()
  expect(screen.getByText('≥ 100%')).toBeInTheDocument()
})

it('shows readiness, results per requirement, failures to triage and flaky tests', async () => {
  vi.stubGlobal('fetch', vi.fn(async (url: string) =>
    url === '/api/projects/p1/test-report' ? jsonReply(200, report)
      : url === '/api/projects/p1/defects' ? jsonReply(200, [])
      : jsonReply(200, { id: 'p1', name: 'Leave' })))
  renderScreen(<ReportStation projectId="p1" runs={{} as never} />)

  expect(await screen.findByText('Results by requirement')).toBeInTheDocument()
  expect(screen.getAllByText('67%').length).toBeGreaterThan(0)
  expect(screen.getByRole('img', { name: 'REQ-001: 2 passed, 1 failed, 0 blocked, 1 not run' })).toBeInTheDocument()
  expect(screen.getByText('Regression')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Log defect' })).toBeInTheDocument()
  expect(screen.getByText(/2 flips \(P F P\)/)).toBeInTheDocument()
  expect(screen.getByText('Defects per executed test')).toBeInTheDocument()
  expect(screen.getByRole('link', { name: 'Download HTML' })).toHaveAttribute('href', '/api/projects/p1/test-report.html')
})

it('computes risk the same way as the server', () => {
  expect(riskLevel('HIGH', 'MEDIUM')).toBe('HIGH')
  expect(riskLevel('LOW', 'HIGH')).toBe('MEDIUM')
  expect(riskLevel('MEDIUM', 'MEDIUM')).toBe('MEDIUM')
  expect(riskLevel('LOW', 'MEDIUM')).toBe('LOW')
})
