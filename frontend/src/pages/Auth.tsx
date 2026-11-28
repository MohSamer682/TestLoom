import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { keys } from '../lib/queries'
import type { User } from '../types'
import { ErrorNotice, Field, Notice, Wordmark } from '../components/ui'

const MIN_PASSWORD = 10

export function AuthPage({ mode }: { mode: 'login' | 'register' }) {
  const registering = mode === 'register'
  const [displayName, setDisplayName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [passwordError, setPasswordError] = useState('')
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  const submit = useMutation({
    mutationFn: () =>
      api<User>(registering ? '/auth/register' : '/auth/login', {
        method: 'POST',
        json: registering ? { displayName, email, password } : { email, password },
      }),
    onSuccess: (user) => {
      queryClient.setQueryData(keys.me, user)
      navigate('/', { replace: true })
    },
  })

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (registering && password.length < MIN_PASSWORD) {
      setPasswordError(`Use at least ${MIN_PASSWORD} characters for the password.`)
      return
    }
    setPasswordError('')
    submit.mutate()
  }

  return (
    <div className="auth">
      <section className="auth-story">
        <span className="wordmark"><Wordmark /></span>
        <div>
          <h1>See what your tests cover before you run one.</h1>
          <p>
            Upload an SRS or user stories. TestLoom drafts the requirements, designs test cases with
            ISTQB techniques, writes Selenium and Cypress code, and counts the coverage itself.
            It runs on your own AI key, and nothing is final until you approve it.
          </p>
        </div>
        <LoomFigure />
      </section>

      <main className="auth-form">
        <form className="stack" onSubmit={onSubmit} noValidate>
          <h1>{registering ? 'Create your account' : 'Sign in'}</h1>
          {registering && (
            <Field label="Your name" htmlFor="displayName">
              <input id="displayName" className="input" value={displayName} required autoComplete="name"
                onChange={(e) => setDisplayName(e.target.value)} />
            </Field>
          )}
          <Field label="Email" htmlFor="email">
            <input id="email" type="email" className="input" value={email} required autoComplete="email"
              onChange={(e) => setEmail(e.target.value)} />
          </Field>
          <Field label="Password" htmlFor="password"
            hint={registering ? `At least ${MIN_PASSWORD} characters.` : undefined}>
            <input id="password" type="password" className="input" value={password} required
              aria-invalid={!!passwordError} aria-describedby={registering ? 'password-hint' : undefined}
              autoComplete={registering ? 'new-password' : 'current-password'}
              onChange={(e) => setPassword(e.target.value)} />
          </Field>
          {passwordError ? <Notice tone="bad">{passwordError}</Notice> : <ErrorNotice error={submit.error} />}
          <button className="btn btn-primary" disabled={submit.isPending} aria-busy={submit.isPending}>
            {registering ? 'Create account' : 'Sign in'}
          </button>
          <p className="small soft">
            {registering
              ? <>Already have an account? <Link to="/login">Sign in</Link></>
              : <>New to TestLoom? <Link to="/register">Create an account</Link></>}
          </p>
        </form>
      </main>
    </div>
  )
}

/** A small traceability weave: requirements run across, test cases run down, a square marks a link. */
function LoomFigure() {
  const rows = ['REQ-101', 'REQ-102', 'REQ-103', 'REQ-104', 'REQ-105']
  const links = [[0, 1, 4], [1, 2, 5, 7], [3, 6], [], [5, 8, 9]]
  const x = (column: number) => 86 + column * 34
  const y = (row: number) => 30 + row * 34
  return (
    <svg className="loom" viewBox="0 0 440 200" role="img"
      aria-label="Five requirements linked to ten test cases. REQ-104 has no test yet.">
      <defs>
        <linearGradient id="loom-thread" x1="0" x2="1">
          <stop offset="0" style={{ stopColor: 'var(--story-thread-a)' }} />
          <stop offset="1" style={{ stopColor: 'var(--story-thread-b)' }} />
        </linearGradient>
      </defs>
      {Array.from({ length: 10 }, (_, c) => (
        <line key={c} x1={x(c)} x2={x(c)} y1="10" y2="186" stroke="currentColor" strokeWidth="1" opacity="0.18" />
      ))}
      {rows.map((code, r) => (
        <g key={code}>
          <text x="0" y={y(r) + 4}>{code}</text>
          <line x1="66" x2="412" y1={y(r)} y2={y(r)} stroke="currentColor" strokeWidth="2"
            opacity={links[r].length ? 0.75 : 0.5} strokeDasharray={links[r].length ? undefined : '5 5'} />
          {links[r].map((c) => (
            <rect key={c} className="loom-hit" x={x(c) - 7} y={y(r) - 7} width="14" height="14" rx="4" />
          ))}
          {!links[r].length && <text x={x(3) - 8} y={y(r) - 8}>no test yet</text>}
        </g>
      ))}
    </svg>
  )
}
