import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import '@fontsource-variable/geist'
import '@fontsource-variable/jetbrains-mono'
import './styles/tokens.css'
import './styles/app.css'
import { App } from './App'
import { restoreTheme } from './lib/theme'

restoreTheme()
createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>)
