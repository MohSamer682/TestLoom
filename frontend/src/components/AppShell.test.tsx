import { afterEach, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { AppShell } from './AppShell'
import { keys, useMe } from '../lib/queries'
import type { User } from '../types'

const user: User = { id: 'u1', email: 'mona@example.com', displayName: 'Mona Adel' }

function Gate() {
  const me = useMe()
  return me.data ? <AppShell user={me.data}>Signed-in content</AppShell> : <p>Signed out</p>
}

afterEach(() => vi.unstubAllGlobals())

it('signs the user out of the screen and forgets what was loaded for them', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 204 })))
  const client = new QueryClient()
  client.setQueryData(keys.me, user)
  client.setQueryData(keys.projects, [{ id: 'p1', name: 'Payroll' }])
  render(<QueryClientProvider client={client}><MemoryRouter><Gate /></MemoryRouter></QueryClientProvider>)

  await userEvent.click(screen.getByRole('button', { name: 'Account: Mona Adel' }))
  await userEvent.click(await screen.findByRole('menuitem', { name: 'Sign out' }))

  expect(await screen.findByText('Signed out')).toBeInTheDocument()
  expect(client.getQueryData(keys.projects)).toBeUndefined()
})

it('lets keyboard users skip past the navigation', () => {
  const client = new QueryClient()
  render(<QueryClientProvider client={client}><MemoryRouter><AppShell user={user}><main id="main">Page</main></AppShell></MemoryRouter></QueryClientProvider>)

  expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveAttribute('href', '#main')
})
