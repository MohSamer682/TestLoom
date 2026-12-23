import { afterEach, expect, it, vi } from 'vitest'
import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AnalysisStation } from './Analysis'
import { DocumentsStation } from './Documents'
import { SuitesStation } from './Suites'
import { jsonReply, renderScreen } from '../../test/render'
import type { BusinessAnalysis, SuitePlan, WorkflowComment, WorkflowDraft, WorkflowView } from '../../types'

const analysis: BusinessAnalysis = {
  summary: 'A leave system for employees and managers.',
  openQuestions: ['Who decides when the manager is on leave?'],
  modules: [{
    id: 'MOD-1', name: 'Leave requests', description: 'Asking for leave',
    features: [{
      id: 'FEAT-1', name: 'Submit leave', description: 'Employee asks for days off', priority: 'HIGH',
      functionalities: [{ id: 'FN-1', name: 'Submit a request', description: 'The employee submits 1 to 20 days.', actor: 'Employee', sourceRef: '3.1', businessRules: ['1 to 20 working days'] }],
    }],
  }],
}

const plan: SuitePlan = {
  objective: 'Show leave can be requested.', scope: 'Leave requests', approach: 'System tests',
  entryCriteria: ['Analysis approved'], exitCriteria: ['Every HIGH case passed'],
  suites: [{
    id: 'TS-1', featureId: 'FEAT-1', name: 'Submit leave', description: '',
    cases: [{ id: 'TC-1', title: 'Submit 5 days', functionalityIds: ['FN-1'], type: 'POSITIVE', testTypes: ['REGRESSION', 'UI'], priority: 'HIGH', preconditions: 'Signed in', testData: '5 days', steps: [{ action: 'Submit', expected: 'Shown as Pending' }] }],
  }],
}

const comment = (over: Partial<WorkflowComment>): WorkflowComment => ({
  id: 'c1', stage: 'ANALYSIS', targetId: 'FEAT-1', body: 'Add a cancel functionality.', status: 'OPEN',
  resolution: null, appliedVersion: null, createdAt: '2026-12-09T10:00:00Z', ...over,
})

function draft<T>(content: T, over: Partial<WorkflowDraft<T>> = {}): WorkflowDraft<T> {
  return { stage: 'ANALYSIS', version: 1, status: 'DRAFT', content, basedOn: null, stale: false, updatedAt: '2026-12-09T10:00:00Z',
    approvedAt: null, comments: [], coverage: null, ...over }
}

function stubApi(view: WorkflowView) {
  const fetchMock = vi.fn(async (url: string, _init?: RequestInit) => {
    if (url === '/api/projects/p1/workflow') return jsonReply(200, view)
    if (url === '/api/projects/p1/documents') return jsonReply(200, [{ id: 'd1', filename: 'srs.md', kind: 'SRS', charCount: 900, createdAt: '2026-12-09T10:00:00Z' }])
    if (url === '/api/provider-keys') return jsonReply(200, [{ id: 'k1', label: 'Key', provider: 'OPENAI', baseUrl: null, model: 'm', last4: '1234', createdAt: '' }])
    if (url === '/api/projects/p1/requirements') return jsonReply(200, [])
    if (url === '/api/projects/p1/documents/text' || url === '/api/projects/p1/runs') return jsonReply(200, { id: 'r1' })
    if (url.includes('/comments')) return jsonReply(200, comment({}))
    if (url.endsWith('/approve')) return new Response(null, { status: 204 })
    return jsonReply(404, { detail: `Unexpected call to ${url}` })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

const runs = { active: false, setRun: () => {} } as never

afterEach(() => vi.unstubAllGlobals())

it('offers the first analysis when there is none', async () => {
  stubApi({ analysis: null, testPlan: null })
  renderScreen(<AnalysisStation projectId="p1" runs={runs} />)
  expect(await screen.findByRole('button', { name: 'Analyse the requirements' })).toBeEnabled()
})

it('shows modules, features and functionalities and sends a comment on one of them', async () => {
  const fetchMock = stubApi({ analysis: draft(analysis), testPlan: null })
  renderScreen(<AnalysisStation projectId="p1" runs={runs} />)

  expect(await screen.findByText('Submit a request')).toBeInTheDocument()
  expect(screen.getByText('Who decides when the manager is on leave?')).toBeInTheDocument()
  expect(screen.getByText('1 module, 1 feature and 1 functionality.')).toBeInTheDocument()

  await userEvent.click(screen.getByRole('button', { name: 'Comment on feature FEAT-1' }))
  await userEvent.type(screen.getByLabelText('Comment on feature FEAT-1'), 'Add a cancel functionality.')
  await userEvent.click(screen.getByRole('button', { name: 'Add comment' }))

  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/projects/p1/workflow/ANALYSIS/comments',
    expect.objectContaining({ method: 'POST', body: JSON.stringify({ targetId: 'FEAT-1', body: 'Add a cancel functionality.' }) })))
})

it('blocks approval while comments are open and offers to apply them', async () => {
  stubApi({ analysis: draft(analysis, { comments: [comment({})] }), testPlan: null })
  renderScreen(<AnalysisStation projectId="p1" runs={runs} />)

  expect(await screen.findByRole('button', { name: 'Approve and build the test plan' })).toBeDisabled()
  expect(screen.getByText('Apply or withdraw the 1 open comment first.')).toBeInTheDocument()
  expect(await screen.findByRole('button', { name: 'Apply 1 comment' })).toBeEnabled()
})

it('shows what the AI did with an applied comment, and approving starts the test plan', async () => {
  const fetchMock = stubApi({
    analysis: draft(analysis, { version: 2, comments: [comment({ status: 'APPLIED', appliedVersion: 2, resolution: 'Added FN-2 Cancel a request.' })] }),
    testPlan: null,
  })
  renderScreen(<AnalysisStation projectId="p1" runs={runs} />)

  expect(await screen.findByText('Added FN-2 Cancel a request.')).toBeInTheDocument()
  expect(screen.getByText('Applied in version 2')).toBeInTheDocument()
  await userEvent.click(await screen.findByRole('button', { name: 'Approve and build the test plan' }))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/projects/p1/workflow/ANALYSIS/approve', expect.objectContaining({ method: 'POST' })))
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/projects/p1/runs',
    expect.objectContaining({ method: 'POST', body: JSON.stringify({ kind: 'PLAN_TESTS', providerKeyId: 'k1' }) })))
})

it('asks for an approved analysis before the test plan', async () => {
  stubApi({ analysis: draft(analysis), testPlan: null })
  renderScreen(<SuitesStation projectId="p1" runs={runs} />)
  expect(await screen.findByText('Approve the business analysis first')).toBeInTheDocument()
})

it('groups suites under their module and shows a case with its steps', async () => {
  stubApi({
    analysis: draft(analysis, { status: 'APPROVED' }),
    testPlan: draft(plan, { stage: 'TEST_PLAN', basedOn: 1, coverage: { functionalities: 1, covered: 1, uncovered: [] } }),
  })
  renderScreen(<SuitesStation projectId="p1" runs={runs} />)

  const module = await screen.findByRole('region', { name: 'MOD-1 Leave requests' })
  expect(within(module).getByText('Feature FEAT-1: Submit leave')).toBeInTheDocument()
  expect(screen.getByText(/Covers 1 of 1 functionality\./)).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: /Submit 5 days/ }))
  expect(screen.getByText('Shown as Pending')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Approve the test plan' })).toBeEnabled()
})

it('holds back approval of a plan drafted on an older analysis', async () => {
  stubApi({
    analysis: draft(analysis, { status: 'APPROVED', version: 2 }),
    testPlan: draft(plan, { stage: 'TEST_PLAN', basedOn: 1, stale: true }),
  })
  renderScreen(<SuitesStation projectId="p1" runs={runs} />)

  expect(await screen.findByText('The analysis changed after this plan was drafted.')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Approve the test plan' })).toBeDisabled()
  expect(await screen.findByRole('button', { name: 'Update the plan to the analysis' })).toBeEnabled()
})

async function pasteDocument() {
  await userEvent.click(await screen.findByRole('button', { name: 'Paste text instead' }))
  await userEvent.type(screen.getByLabelText('Title'), 'Leave SRS')
  await userEvent.type(screen.getByLabelText('Text'), '3.1 An employee submits a request.')
  await userEvent.click(screen.getByRole('button', { name: 'Add as document' }))
}
const startedRuns = (fetchMock: ReturnType<typeof stubApi>) => fetchMock.mock.calls.filter(([url]) => url === '/api/projects/p1/runs')

it('scans the first document as soon as it is added', async () => {
  const fetchMock = stubApi({ analysis: null, testPlan: null })
  renderScreen(<DocumentsStation projectId="p1" runs={runs} />)
  expect(await screen.findByLabelText('Scan with AI as soon as the upload finishes')).toBeChecked()
  await pasteDocument()
  await waitFor(() => expect(startedRuns(fetchMock)).toHaveLength(1))
  expect(startedRuns(fetchMock)[0][1]).toMatchObject({ body: JSON.stringify({ kind: 'BUSINESS_ANALYSIS', providerKeyId: 'k1' }) })
})

it('never replaces an existing analysis by itself', async () => {
  const fetchMock = stubApi({ analysis: draft(analysis), testPlan: null })
  renderScreen(<DocumentsStation projectId="p1" runs={runs} />)
  expect(await screen.findByRole('button', { name: 'Scan again' })).toBeEnabled()
  await pasteDocument()
  await waitFor(() => expect(screen.queryByLabelText('Title')).not.toBeInTheDocument())
  expect(startedRuns(fetchMock)).toHaveLength(0)
})

it('filters the cases by test type and explains the edge cases', async () => {
  const [suite] = plan.suites
  const edge = { ...suite.cases[0], id: 'TC-2', title: 'Submit twice at once', type: 'EDGE' as const, testTypes: ['API' as const], edgeReason: 'Few people press the button twice in a second.' }
  stubApi({
    analysis: draft(analysis, { status: 'APPROVED' }),
    testPlan: draft({ ...plan, suites: [{ ...suite, cases: [...suite.cases, edge] }] }, { stage: 'TEST_PLAN', basedOn: 1 }),
  })
  renderScreen(<SuitesStation projectId="p1" runs={runs} />)

  expect(await screen.findByRole('row', { name: 'Leave requests 1 1 1 1 2' })).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'API 1' }))
  expect(screen.queryByText('Submit 5 days')).not.toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: /Submit twice at once/ }))
  expect(screen.getByText('Few people press the button twice in a second.')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Negative 0' }))
  expect(screen.getByText('Showing 0 of 2 test cases.')).toBeInTheDocument()
})
