type Theme = 'light' | 'dark'

const systemTheme = (): Theme =>
  window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'

export function currentTheme(): Theme {
  return (document.documentElement.dataset.theme as Theme | undefined) ?? systemTheme()
}

/** Applies the saved choice, if any. Storage can be unavailable; the system theme then applies. */
export function restoreTheme() {
  try {
    const saved = localStorage.getItem('testloom-theme')
    if (saved === 'light' || saved === 'dark') document.documentElement.dataset.theme = saved
  } catch { /* private mode: keep the system theme */ }
}

export function toggleTheme(): Theme {
  const next: Theme = currentTheme() === 'dark' ? 'light' : 'dark'
  document.documentElement.dataset.theme = next
  try { localStorage.setItem('testloom-theme', next) } catch { /* not saved, still applied */ }
  return next
}
