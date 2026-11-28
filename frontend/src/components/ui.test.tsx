import { expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import { Skeleton } from './ui'

it('announces what is loading while keeping the layout in place', () => {
  render(<Skeleton rows={4} label="Loading requirements" />)

  const status = screen.getByRole('status')
  expect(status).toHaveTextContent('Loading requirements')
  expect(status).toHaveAttribute('aria-busy', 'true')
  expect(status.querySelectorAll('.skeleton-row')).toHaveLength(4)
})
