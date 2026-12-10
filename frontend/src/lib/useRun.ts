import { useCallback, useEffect, useRef, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api'
import type { Run } from '../types'
import { keys } from './queries'

export const isActive = (run: Run | null | undefined): run is Run =>
  !!run && (run.status === 'QUEUED' || run.status === 'RUNNING')

/**
 * The project's latest pipeline run, kept live while it is in progress.
 * Progress arrives over server-sent events; if that stream fails, the run is polled instead.
 */
export function useRun(projectId: string) {
  const queryClient = useQueryClient()
  const [streamFailed, setStreamFailed] = useState(false)
  const latest = useQuery({
    queryKey: keys.latestRun(projectId),
    queryFn: async () => (await api<Run | undefined>(`/projects/${projectId}/runs/latest`)) ?? null,
    refetchInterval: (query) => (streamFailed && isActive(query.state.data) ? 2000 : false),
  })
  const run = latest.data ?? null
  const active = isActive(run)
  const runId = run?.id

  useEffect(() => {
    if (!active || !runId || typeof EventSource === 'undefined') {
      if (active) setStreamFailed(true)
      return
    }
    const source = new EventSource(`/api/runs/${runId}/events`)
    source.addEventListener('run', (event) => {
      queryClient.setQueryData(keys.latestRun(projectId), JSON.parse((event as MessageEvent).data) as Run)
    })
    source.onerror = () => { source.close(); setStreamFailed(true) }
    return () => source.close()
  }, [active, runId, projectId, queryClient])

  // When a run ends, everything it may have produced is stale.
  const wasActive = useRef(false)
  const [finishedHere, setFinishedHere] = useState<string | null>(null)
  useEffect(() => {
    if (wasActive.current && !active) {
      setFinishedHere(runId ?? null)
      queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) })
      queryClient.invalidateQueries({ queryKey: keys.projects })
    }
    wasActive.current = active
  }, [active, runId, projectId, queryClient])

  const setRun = (next: Run) => {
    setStreamFailed(false)
    queryClient.setQueryData(keys.latestRun(projectId), next)
  }
  /** True when the latest run ended while this screen was open, so its result is news to the user. */
  const justFinished = !!run && run.id === finishedHere
  const acknowledge = useCallback(() => setFinishedHere(null), [])
  return { run, active, justFinished, acknowledge, setRun }
}

export type RunController = ReturnType<typeof useRun>
