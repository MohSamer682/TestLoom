import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiError } from '../api'
import type {
  Bundle, BundleSummary, CoverageReport, Defect, DocumentInfo, Finding, Project, ProviderKey,
  PlanView, ReportView, Requirement, TestCase, TestCondition, TestSuite, User, WorkflowView,
} from '../types'

export const keys = {
  me: ['me'] as const,
  providerKeys: ['provider-keys'] as const,
  projects: ['projects'] as const,
  project: (id: string) => ['project', id] as const,
  /** Everything a pipeline run can change for a project. */
  projectData: (id: string) => ['project', id, 'data'] as const,
  documents: (id: string) => ['project', id, 'data', 'documents'] as const,
  requirements: (id: string) => ['project', id, 'data', 'requirements'] as const,
  findings: (id: string) => ['project', id, 'data', 'findings'] as const,
  conditions: (id: string) => ['project', id, 'data', 'conditions'] as const,
  suites: (id: string) => ['project', id, 'data', 'suites'] as const,
  testCases: (id: string) => ['project', id, 'data', 'test-cases'] as const,
  coverage: (id: string) => ['project', id, 'data', 'coverage'] as const,
  bundles: (id: string) => ['project', id, 'data', 'bundles'] as const,
  testPlan: (id: string) => ['project', id, 'data', 'test-plan'] as const,
  testReport: (id: string) => ['project', id, 'data', 'test-report'] as const,
  workflow: (id: string) => ['project', id, 'data', 'workflow'] as const,
  defects: (id: string) => ['project', id, 'data', 'defects'] as const,
  bundle: (id: string) => ['bundle', id] as const,
  latestRun: (id: string) => ['project', id, 'latest-run'] as const,
}

/** A change to project data; everything a run can produce is refetched when it succeeds. */
export function useProjectMutation<V = void>(projectId: string, mutationFn: (variables: V) => Promise<unknown>, onSuccess?: () => void) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => {
      onSuccess?.()
      return queryClient.invalidateQueries({ queryKey: keys.projectData(projectId) })
    },
  })
}

/** The signed-in user, or null when there is no session. */
export const useMe = () =>
  useQuery({
    queryKey: keys.me,
    queryFn: () => api<User>('/auth/me').catch((e) => {
      if (e instanceof ApiError && e.status === 401) return null
      throw e
    }),
    staleTime: Infinity,
  })

export const useProviderKeys = () =>
  useQuery({ queryKey: keys.providerKeys, queryFn: () => api<ProviderKey[]>('/provider-keys') })
export const useProjects = () =>
  useQuery({ queryKey: keys.projects, queryFn: () => api<Project[]>('/projects') })
export const useProject = (id: string) =>
  useQuery({ queryKey: keys.project(id), queryFn: () => api<Project>(`/projects/${id}`) })
export const useDocuments = (id: string) =>
  useQuery({ queryKey: keys.documents(id), queryFn: () => api<DocumentInfo[]>(`/projects/${id}/documents`) })
export const useRequirements = (id: string) =>
  useQuery({ queryKey: keys.requirements(id), queryFn: () => api<Requirement[]>(`/projects/${id}/requirements`) })
export const useFindings = (id: string) =>
  useQuery({ queryKey: keys.findings(id), queryFn: () => api<Finding[]>(`/projects/${id}/findings`) })
export const useConditions = (id: string) =>
  useQuery({ queryKey: keys.conditions(id), queryFn: () => api<TestCondition[]>(`/projects/${id}/conditions`) })
export const useSuites = (id: string) =>
  useQuery({ queryKey: keys.suites(id), queryFn: () => api<TestSuite[]>(`/projects/${id}/suites`) })
export const useTestCases = (id: string) =>
  useQuery({ queryKey: keys.testCases(id), queryFn: () => api<TestCase[]>(`/projects/${id}/test-cases`) })
export const useCoverage = (id: string) =>
  useQuery({ queryKey: keys.coverage(id), queryFn: () => api<CoverageReport>(`/projects/${id}/coverage`) })
export const useBundles = (id: string) =>
  useQuery({ queryKey: keys.bundles(id), queryFn: () => api<BundleSummary[]>(`/projects/${id}/bundles`) })
export const useBundle = (id: string | undefined) =>
  useQuery({ queryKey: keys.bundle(id ?? ''), queryFn: () => api<Bundle>(`/bundles/${id}`), enabled: !!id })

export const useTestPlan = (id: string) => useQuery({ queryKey: keys.testPlan(id), queryFn: () => api<PlanView>(`/projects/${id}/test-plan`) })
export const useTestReport = (id: string) => useQuery({ queryKey: keys.testReport(id), queryFn: () => api<ReportView>(`/projects/${id}/test-report`) })
export const useWorkflow = (id: string) => useQuery({ queryKey: keys.workflow(id), queryFn: () => api<WorkflowView>(`/projects/${id}/workflow`) })
export const useDefects = (id: string) => useQuery({ queryKey: keys.defects(id), queryFn: () => api<Defect[]>(`/projects/${id}/defects`) })
