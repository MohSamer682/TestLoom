import { useState, type ReactNode } from 'react'
import { Link, NavLink } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import { FolderKanban, KeyRound, LogOut, Moon, Sun } from 'lucide-react'
import { keys } from '../lib/queries'
import { currentTheme, toggleTheme } from '../lib/theme'
import type { User } from '../types'
import { Wordmark } from './ui'

const initials = (name: string) =>
  name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0]!.toUpperCase()).join('') || '?'

export function AppShell({ user, children }: { user: User; children: ReactNode }) {
  const queryClient = useQueryClient()
  const [theme, setTheme] = useState(currentTheme)
  const signOut = useMutation({
    mutationFn: () => api('/auth/logout', { method: 'POST' }),
    onSettled: () => {
      // Mark the session as ended first so the screen leaves, then drop every cached
      // answer so the next user of this browser sees none of it.
      queryClient.setQueryData(keys.me, null)
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== keys.me[0] })
    },
  })

  return (
    <>
      <a className="skip-link" href="#main">Skip to content</a>
      <header className="topbar">
        <Link to="/" className="wordmark"><Wordmark /></Link>
        <nav className="topbar-nav" aria-label="Main">
          <NavLink to="/" end className="topbar-link"><FolderKanban className="icon" aria-hidden="true" />Projects</NavLink>
          <NavLink to="/settings" className="topbar-link"><KeyRound className="icon" aria-hidden="true" />AI keys</NavLink>
        </nav>
        <div className="topbar-user">
          <span className="avatar" aria-hidden="true">{initials(user.displayName)}</span>
          <span className="soft small">{user.displayName}</span>
          <button className="btn btn-quiet btn-small" onClick={() => setTheme(toggleTheme())}>
            {theme === 'dark' ? <Sun className="icon" aria-hidden="true" /> : <Moon className="icon" aria-hidden="true" />}
            <span className="hide-narrow">{theme === 'dark' ? 'Light theme' : 'Dark theme'}</span>
          </button>
          <button className="btn btn-small" onClick={() => signOut.mutate()} disabled={signOut.isPending}>
            <LogOut className="icon" aria-hidden="true" />Sign out
          </button>
        </div>
      </header>
      {children}
    </>
  )
}
