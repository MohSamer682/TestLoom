import { CheckCheck } from 'lucide-react'
import { api } from '../api'
import { useProjectMutation } from '../lib/queries'

/** Approves every requirement or test case that still needs review. */
export const useApproveAll = (projectId: string, what: 'requirements' | 'test-cases') =>
  useProjectMutation(projectId, () => api(`/projects/${projectId}/${what}/approve-all`, { method: 'POST' }))

export function ApproveAllButton({ waiting, approve }: { waiting: number; approve: ReturnType<typeof useApproveAll> }) {
  return (
    <button className="btn btn-small" disabled={waiting === 0 || approve.isPending} onClick={() => approve.mutate()}>
      <CheckCheck className="icon" aria-hidden="true" />{waiting ? `Approve the ${waiting} that need review` : 'Nothing left to review'}
    </button>
  )
}
