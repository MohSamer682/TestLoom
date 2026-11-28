import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError } from './api'

const reply = (status: number, body?: unknown, type = 'application/json') =>
  new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': type } })

afterEach(() => vi.unstubAllGlobals())

describe('api', () => {
  it('sends the client header and JSON body on a POST', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, { id: 'p1' }))
    vi.stubGlobal('fetch', fetchMock)

    const result = await api<{ id: string }>('/projects', { method: 'POST', json: { name: 'Payroll' } })

    expect(result).toEqual({ id: 'p1' })
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/projects')
    expect(new Headers(init.headers).get('X-TestLoom-Client')).toBe('web')
    expect(new Headers(init.headers).get('Content-Type')).toBe('application/json')
    expect(init.body).toBe('{"name":"Payroll"}')
    expect(init.credentials).toBe('same-origin')
  })

  it('does not set a JSON content type for a file upload', async () => {
    const fetchMock = vi.fn().mockResolvedValue(reply(200, {}))
    vi.stubGlobal('fetch', fetchMock)

    await api('/projects/p1/documents', { method: 'POST', body: new FormData() })

    expect(new Headers(fetchMock.mock.calls[0][1].headers).has('Content-Type')).toBe(false)
  })

  it('surfaces the detail of a problem response', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(
      reply(400, { title: 'Bad Request', detail: 'This PDF has no selectable text. Run OCR on it first.' }, 'application/problem+json')))

    const error = await api('/x').catch((e) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error.status).toBe(400)
    expect(error.message).toBe('This PDF has no selectable text. Run OCR on it first.')
  })

  it('gives a usable message when the server sends no problem body', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>Bad gateway</html>', { status: 502 })))

    const error = await api('/x').catch((e) => e)

    expect(error.message).toBe('The server could not be reached (502). Try again in a moment.')
  })

  it('reports a network failure in plain words', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))

    const error = await api('/x').catch((e) => e)

    expect(error.status).toBe(0)
    expect(error.message).toBe('No connection to the TestLoom server. Check that it is running.')
  })

  it('returns undefined for an empty 204', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 204 })))

    expect(await api('/auth/logout', { method: 'POST' })).toBeUndefined()
  })
})
