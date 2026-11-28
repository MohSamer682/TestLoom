import { lazy, Suspense } from 'react'
import { QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { BrowserRouter, Navigate, Outlet, Route, Routes } from 'react-router-dom'
import { ApiError } from './api'
import { keys, useMe } from './lib/queries'
import { AppShell } from './components/AppShell'
import { ErrorNotice, Loading, Skeleton } from './components/ui'
import { AuthPage } from './pages/Auth'
import { ProjectsPage } from './pages/Projects'
import { SettingsPage } from './pages/Settings'
const Workspace = lazy(() => import('./pages/workspace/Workspace').then((m) => ({ default: m.Workspace })))

const isClientError = (error: unknown) => error instanceof ApiError && error.status >= 400 && error.status < 500

const queryClient: QueryClient = new QueryClient({
  defaultOptions: {
    queries: { refetchOnWindowFocus: false, retry: (failures, error) => !isClientError(error) && failures < 2 },
  },
  // An expired session anywhere sends the user back to sign-in.
  queryCache: new QueryCache({
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) queryClient.setQueryData(keys.me, null)
    },
  }),
})

function SignedIn() {
  const me = useMe()
  if (me.isPending) return <Loading label="Opening TestLoom" />
  if (me.isError) return <div className="page"><ErrorNotice error={me.error} /></div>
  if (!me.data) return <Navigate to="/login" replace />
  return <AppShell user={me.data}><Outlet /></AppShell>
}

function SignedOut({ mode }: { mode: 'login' | 'register' }) {
  const me = useMe()
  if (me.data) return <Navigate to="/" replace />
  return <AuthPage mode={mode} />
}

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<SignedOut mode="login" />} />
          <Route path="/register" element={<SignedOut mode="register" />} />
          <Route element={<SignedIn />}>
            <Route path="/" element={<ProjectsPage />} />
            <Route path="/settings" element={<SettingsPage />} />
            <Route path="/projects/:projectId" element={<Navigate to="documents" replace />} />
            <Route path="/projects/:projectId/:station" element={
              <Suspense fallback={<div className="page"><Skeleton rows={6} label="Opening project" /></div>}><Workspace /></Suspense>
            } />
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
    </QueryClientProvider>
  )
}
