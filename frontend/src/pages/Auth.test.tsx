import { afterEach, expect, it, vi } from 'vitest'
import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AuthPage } from './Auth'
import { jsonReply, renderScreen } from '../test/render'

afterEach(() => vi.unstubAllGlobals())

it('shows the reason the server gives when sign-in fails', async () => {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValue(jsonReply(401, { detail: 'Email or password is incorrect.' })))
  renderScreen(<AuthPage mode="login" />)

  await userEvent.type(screen.getByLabelText('Email'), 'tester@example.com')
  await userEvent.type(screen.getByLabelText('Password'), 'wrong-password')
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

  expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect.')
})

it('asks for a longer password before contacting the server', async () => {
  const fetchMock = vi.fn()
  vi.stubGlobal('fetch', fetchMock)
  renderScreen(<AuthPage mode="register" />)

  await userEvent.type(screen.getByLabelText('Your name'), 'Mona')
  await userEvent.type(screen.getByLabelText('Email'), 'mona@example.com')
  await userEvent.type(screen.getByLabelText('Password'), 'short')
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }))

  expect(await screen.findByRole('alert')).toHaveTextContent('Use at least 10 characters for the password.')
  expect(fetchMock).not.toHaveBeenCalled()
})
