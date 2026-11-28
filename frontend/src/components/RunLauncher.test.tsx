import { afterEach, expect, it, vi } from 'vitest'
import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { RunLauncher } from './RunLauncher'
import { jsonReply, renderScreen } from '../test/render'
import type { ProviderKey, Run } from '../types'

const key = (id: string, label: string): ProviderKey =>
  ({ id, label, provider: 'OPENAI', baseUrl: null, model: 'm', last4: '1234', createdAt: '2026-11-01T00:00:00Z' })
const queued: Run = { id: 'r1', kind: 'ANALYSE', status: 'QUEUED', error: null, stages: [], startedAt: '2026-11-16T10:00:00Z', finishedAt: null }

function stubApi(keys: ProviderKey[]) {
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    if (url === '/api/provider-keys') return jsonReply(200, keys)
    if (url === '/api/projects/p1/runs' && init?.method === 'POST') return jsonReply(200, queued)
    return jsonReply(404, { detail: `Unexpected call to ${url}` })
  })
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

afterEach(() => vi.unstubAllGlobals())

it('points to AI key settings when no key has been added', async () => {
  stubApi([])
  renderScreen(<RunLauncher projectId="p1" label="Analyse documents" request={{ kind: 'ANALYSE' }} busy={false} onStarted={() => {}} />)

  expect(await screen.findByRole('link', { name: 'Add an AI key' })).toHaveAttribute('href', '/settings')
  expect(screen.queryByRole('button', { name: 'Analyse documents' })).not.toBeInTheDocument()
})

it('starts the run with the key the user picked', async () => {
  const fetchMock = stubApi([key('k1', 'Team key'), key('k2', 'Personal key')])
  const onStarted = vi.fn()
  renderScreen(<RunLauncher projectId="p1" label="Analyse documents" request={{ kind: 'ANALYSE' }} busy={false} onStarted={onStarted} />)

  await userEvent.selectOptions(await screen.findByLabelText('AI key'), 'k2')
  await userEvent.click(screen.getByRole('button', { name: 'Analyse documents' }))

  await waitFor(() => expect(onStarted).toHaveBeenCalledWith(queued))
  const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
  expect(JSON.parse(post[1]!.body as string)).toEqual({ kind: 'ANALYSE', providerKeyId: 'k2' })
})

it('explains why it cannot start yet', async () => {
  stubApi([key('k1', 'Team key')])
  renderScreen(<RunLauncher projectId="p1" label="Analyse documents" request={{ kind: 'ANALYSE' }} busy={false}
    blocked="Upload a document first." onStarted={() => {}} />)

  expect(await screen.findByRole('button', { name: 'Analyse documents' })).toBeDisabled()
  expect(screen.getByText('Upload a document first.')).toBeInTheDocument()
})

it('does not offer a second run while one is in progress', async () => {
  stubApi([key('k1', 'Team key')])
  renderScreen(<RunLauncher projectId="p1" label="Analyse documents" request={{ kind: 'ANALYSE' }} busy onStarted={() => {}} />)

  expect(await screen.findByRole('button', { name: 'Analyse documents' })).toBeDisabled()
  expect(screen.getByText('A run is in progress. Wait for it to finish.')).toBeInTheDocument()
})
