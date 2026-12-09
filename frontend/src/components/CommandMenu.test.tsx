import { expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { CommandMenu } from './CommandMenu'
import { keys } from '../lib/queries'

function Where() { return <p>At {useLocation().pathname}</p> }

it('opens with Ctrl K and jumps to a station of the open project', async () => {
  const client = new QueryClient()
  client.setQueryData(keys.projects, [{ id: 'p1', name: 'Payroll' }])
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/projects/p1/documents']}>
        <CommandMenu onToggleTheme={vi.fn()} />
        <Routes><Route path="*" element={<Where />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  )

  await userEvent.keyboard('{Control>}k{/Control}')
  await userEvent.click(await screen.findByRole('option', { name: 'Coverage' }))

  expect(screen.getByText('At /projects/p1/coverage')).toBeInTheDocument()
})
