import { useState, type ReactNode } from 'react'
import { Link, NavLink } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { DropdownMenu, Tooltip } from 'radix-ui'
import { Toaster } from 'sonner'
import { api } from '../api'
import { ChevronDown, FolderKanban, KeyRound, LogOut, Moon, Sun } from 'lucide-react'
import { keys } from '../lib/queries'
import { currentTheme, toggleTheme } from '../lib/theme'
import type { User } from '../types'
import { CommandMenu } from './CommandMenu'
import { Wordmark } from './ui'

export const initials = (name: string) =>
  name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0]!.toUpperCase()).join('') || '?'

export function AppShell({ user, children }: { user: User; children: ReactNode }) {
  const queryClient = useQueryClient()
  const [theme, setTheme] = useState(currentTheme)
  const switchTheme = () => setTheme(toggleTheme())
  const signOut = useMutation({
    mutationFn: () => api('/auth/logout', { method: 'POST' }),
    onSettled: () => {
      // Mark the session as ended first so the screen leaves, then drop every cached
      // answer so the next user of this browser sees none of it.
      queryClient.setQueryData(keys.me, null)
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== keys.me[0] })
    },
  })
  const themeLabel = theme === 'dark' ? 'Light theme' : 'Dark theme'

  return (
    <Tooltip.Provider delayDuration={300}>
      <a className="skip-link" href="#main">Skip to content</a>
      <header className="topbar">
        <Link to="/" className="wordmark"><Wordmark /></Link>
        <nav className="topbar-nav" aria-label="Main">
          <NavLink to="/" end className="topbar-link"><FolderKanban className="icon" aria-hidden="true" />Projects</NavLink>
          <NavLink to="/settings" className="topbar-link"><KeyRound className="icon" aria-hidden="true" />AI keys</NavLink>
        </nav>
        <div className="topbar-user">
          <CommandMenu onToggleTheme={switchTheme} />
          <Tooltip.Root>
            <Tooltip.Trigger asChild>
              <button className="btn btn-quiet btn-icon" onClick={switchTheme} aria-label={themeLabel}>
                {theme === 'dark' ? <Sun className="icon" aria-hidden="true" /> : <Moon className="icon" aria-hidden="true" />}
              </button>
            </Tooltip.Trigger>
            <Tooltip.Portal><Tooltip.Content className="tooltip" sideOffset={6}>{themeLabel}</Tooltip.Content></Tooltip.Portal>
          </Tooltip.Root>
          <DropdownMenu.Root>
            <DropdownMenu.Trigger asChild>
              <button className="user-trigger" aria-label={`Account: ${user.displayName}`}>
                <span className="avatar" aria-hidden="true">{initials(user.displayName)}</span>
                <span className="hide-narrow">{user.displayName}</span>
                <ChevronDown className="icon" aria-hidden="true" />
              </button>
            </DropdownMenu.Trigger>
            <DropdownMenu.Portal>
              <DropdownMenu.Content className="menu" align="end" sideOffset={6}>
                <DropdownMenu.Label className="menu-label">
                  <strong>{user.displayName}</strong>
                  <span>{user.email}</span>
                </DropdownMenu.Label>
                <DropdownMenu.Separator className="menu-separator" />
                <DropdownMenu.Item className="menu-item" asChild>
                  <Link to="/settings"><KeyRound className="icon" aria-hidden="true" />AI keys</Link>
                </DropdownMenu.Item>
                <DropdownMenu.Item className="menu-item" onSelect={switchTheme}>
                  {theme === 'dark' ? <Sun className="icon" aria-hidden="true" /> : <Moon className="icon" aria-hidden="true" />}{themeLabel}
                </DropdownMenu.Item>
                <DropdownMenu.Separator className="menu-separator" />
                <DropdownMenu.Item className="menu-item" disabled={signOut.isPending} onSelect={() => signOut.mutate()}>
                  <LogOut className="icon" aria-hidden="true" />Sign out
                </DropdownMenu.Item>
              </DropdownMenu.Content>
            </DropdownMenu.Portal>
          </DropdownMenu.Root>
        </div>
      </header>
      {children}
      <Toaster theme={theme} position="bottom-right" closeButton toastOptions={{ className: 'toast' }} />
    </Tooltip.Provider>
  )
}
