import { expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ReviewActions, Skeleton } from './ui'

it('announces what is loading while keeping the layout in place', () => {
  render(<Skeleton rows={4} label="Loading requirements" />)

  const status = screen.getByRole('status')
  expect(status).toHaveTextContent('Loading requirements')
  expect(status).toHaveAttribute('aria-busy', 'true')
  expect(status.querySelectorAll('.skeleton-row')).toHaveLength(4)
})

it('offers only the review decisions that change something', async () => {
  const onReview = vi.fn()
  render(<ReviewActions status="APPROVED" busy={false} onReview={onReview} onEdit={() => {}} />)

  expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Reject' }))
  expect(onReview).toHaveBeenCalledWith('REJECTED')
})
