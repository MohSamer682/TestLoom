import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { api } from '../api'
import { useProviderKeys } from '../lib/queries'
import type { Run, RunRequest } from '../types'
import { Play } from 'lucide-react'
import { ErrorNotice, Loading, Notice } from './ui'

const REMEMBERED_KEY = 'testloom-provider-key'
const remembered = () => { try { return localStorage.getItem(REMEMBERED_KEY) } catch { return null } }
const remember = (id: string) => { try { localStorage.setItem(REMEMBERED_KEY, id) } catch { /* convenience only */ } }

/** Starts runs with the AI key the user last picked. keyId is null while keys load and when there are none. */
export function useRunStarter(projectId: string, onStarted: (run: Run) => void) {
  const providerKeys = useProviderKeys()
  const [picked, setPicked] = useState<string | null>(remembered)
  const keyId = providerKeys.data?.some((key) => key.id === picked) ? picked : providerKeys.data?.[0]?.id ?? null
  const start = useMutation({
    mutationFn: (request: RunRequest) =>
      api<Run>(`/projects/${projectId}/runs`, { method: 'POST', json: { ...request, providerKeyId: keyId } }),
    onSuccess: (run) => onStarted(run),
  })
  const pick = (id: string) => { setPicked(id); remember(id) }
  return { providerKeys, keyId, pick, start }
}

/** The button that starts a pipeline run, with the choice of AI key beside it. */
export function RunLauncher({ projectId, label, request, busy, blocked, onStarted }: {
  projectId: string; label: string; request: RunRequest; busy: boolean
  /** Why the run cannot start yet, in words for the user. */
  blocked?: string
  onStarted: (run: Run) => void
}) {
  const { providerKeys, keyId, pick, start } = useRunStarter(projectId, onStarted)

  if (providerKeys.isPending) return <Loading label="Loading AI keys" />
  if (providerKeys.isError) return <ErrorNotice error={providerKeys.error} />
  if (providerKeys.data.length === 0) {
    return (
      <Notice tone="gap" title="An AI key is needed for this step.">
        <Link to="/settings">Add an AI key</Link>, then come back here.
      </Notice>
    )
  }

  const reason = busy ? 'A run is in progress. Wait for it to finish.' : blocked
  return (
    <div className="stack-tight">
      <div className="form-actions">
        <button className="btn btn-primary" disabled={!!reason || start.isPending} aria-busy={start.isPending}
          onClick={() => start.mutate(request)}>
          <Play className="icon" aria-hidden="true" />{label}
        </button>
        <label className="cluster small soft" htmlFor={`run-key-${request.kind}`}>
          AI key
          <select id={`run-key-${request.kind}`} className="select" style={{ width: 'auto' }} value={keyId ?? ''}
            onChange={(e) => pick(e.target.value)}>
            {providerKeys.data.map((key) => <option key={key.id} value={key.id}>{key.label} ({key.model})</option>)}
          </select>
        </label>
      </div>
      {reason && <p className="small soft">{reason}</p>}
      <ErrorNotice error={start.error} />
    </div>
  )
}
