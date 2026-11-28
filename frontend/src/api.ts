export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
    this.name = 'ApiError'
  }
}

type Options = Omit<RequestInit, 'body'> & { json?: unknown; body?: BodyInit }

/** Calls the TestLoom API. Throws ApiError with a message that can be shown to the user as is. */
export async function api<T = void>(path: string, { json, ...init }: Options = {}): Promise<T> {
  const headers = new Headers(init.headers)
  // The backend refuses state-changing requests without this header (CSRF defence).
  headers.set('X-TestLoom-Client', 'web')
  if (json !== undefined) headers.set('Content-Type', 'application/json')

  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      ...init,
      headers,
      credentials: 'same-origin',
      body: json !== undefined ? JSON.stringify(json) : init.body,
    })
  } catch {
    throw new ApiError(0, 'No connection to the TestLoom server. Check that it is running.')
  }

  if (!response.ok) throw new ApiError(response.status, await problemDetail(response))
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

async function problemDetail(response: Response): Promise<string> {
  if (response.headers.get('Content-Type')?.includes('json')) {
    const problem = await response.json().catch(() => null)
    if (problem?.detail) return problem.detail
    if (problem?.title) return problem.title
  }
  return `The server could not be reached (${response.status}). Try again in a moment.`
}
