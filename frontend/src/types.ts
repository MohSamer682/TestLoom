// The REST contract between this app and the TestLoom backend.

export type Provider = 'ANTHROPIC' | 'OPENAI' | 'GEMINI' | 'OPENAI_COMPATIBLE'
export type RequirementType = 'FUNCTIONAL' | 'NON_FUNCTIONAL' | 'BUSINESS_RULE'
export type QualityCharacteristic =
  | 'FUNCTIONAL_SUITABILITY' | 'PERFORMANCE_EFFICIENCY' | 'COMPATIBILITY' | 'USABILITY'
  | 'RELIABILITY' | 'SECURITY' | 'MAINTAINABILITY' | 'PORTABILITY'
export type Priority = 'HIGH' | 'MEDIUM' | 'LOW'
export type ReviewStatus = 'NEEDS_REVIEW' | 'APPROVED' | 'REJECTED'
export type FindingCategory = 'AMBIGUITY' | 'CONTRADICTION' | 'OMISSION' | 'UNTESTABLE' | 'INCONSISTENCY'
export type Technique =
  | 'EQUIVALENCE_PARTITIONING' | 'BVA_2_VALUE' | 'BVA_3_VALUE' | 'DECISION_TABLE'
  | 'STATE_TRANSITION' | 'ACCEPTANCE_CRITERIA' | 'CHECKLIST_BASED' | 'ERROR_GUESSING' | 'EXPLORATORY'
export type CoverageItemKind =
  | 'VALID_PARTITION' | 'INVALID_PARTITION' | 'BOUNDARY_VALUE' | 'DECISION_RULE' | 'STATE'
  | 'VALID_TRANSITION' | 'INVALID_TRANSITION' | 'ACCEPTANCE_CRITERION' | 'CHECKLIST_ITEM' | 'ERROR_GUESS' | 'CHARTER'
export type RunKind = 'ANALYSE' | 'GENERATE_TESTS' | 'AUTOMATE'
export type StageName = 'ANALYSE' | 'DESIGN' | 'WRITE' | 'GAP_FILL' | 'AUTOMATE'
export type RunStatus = 'QUEUED' | 'RUNNING' | 'SUCCEEDED' | 'FAILED'
export type Framework = 'SELENIUM_JAVA' | 'CYPRESS_TS'
export type DocumentKind = 'SRS' | 'USER_STORIES' | 'OTHER'
export type ExecutionStatus = 'NOT_RUN' | 'PASSED' | 'FAILED' | 'BLOCKED'
export type TestLevel = 'COMPONENT' | 'COMPONENT_INTEGRATION' | 'SYSTEM' | 'SYSTEM_INTEGRATION' | 'ACCEPTANCE'
export type TestType = 'FUNCTIONAL' | 'NON_FUNCTIONAL' | 'BLACK_BOX' | 'WHITE_BOX' | 'CONFIRMATION' | 'REGRESSION'

export interface User { id: string; email: string; displayName: string }

export interface ProviderKey {
  id: string; label: string; provider: Provider; baseUrl: string | null
  model: string; last4: string; createdAt: string
}
export interface NewProviderKey {
  label: string; provider: Provider; baseUrl?: string; model: string; apiKey: string
}
export interface KeyTestResult { ok: boolean; message: string; latencyMs: number }

export interface Project {
  id: string; name: string; description: string; sutNotes: string; createdAt: string
  counts: { documents: number; requirements: number; testCases: number }
}

export interface DocumentInfo { id: string; filename: string; kind: DocumentKind; charCount: number; createdAt: string }

export interface Requirement {
  id: string; code: string; title: string; statement: string; type: RequirementType
  qualityCharacteristic: QualityCharacteristic | null; feature: string
  /** Risk level = likelihood x impact, computed by the server (ISTQB CTFL 5.2.1). */
  likelihood: Priority; impact: Priority
  priority: Priority; priorityRationale: string; sourceRef: string
  acceptanceCriteria: string[]; status: ReviewStatus
}
export interface Finding {
  id: string; requirementCode: string | null; category: FindingCategory
  severity: Priority; description: string; suggestion: string; resolved: boolean
}

export interface CoverageItem { code: string; kind: CoverageItemKind; description: string; testData: string; expected: string; covered: boolean }
export interface TestCondition {
  id: string; code: string; requirementCode: string; description: string
  technique: Technique; rationale: string; coverageItems: CoverageItem[]
}

export interface TestStep { action: string; testData: string; expectedResult: string }
export interface TestSuite { id: string; name: string; description: string; testLevel: TestLevel; testType: TestType; caseCount: number }
export interface TestCase {
  id: string; code: string; suiteId: string; title: string; objective: string; preconditions: string; postconditions: string
  steps: TestStep[]; priority: Priority; polarity: 'POSITIVE' | 'NEGATIVE'; technique: Technique
  requirementCodes: string[]; coverageItemCodes: string[]
  automationCandidate: boolean; automationRationale: string; status: ReviewStatus
  executionStatus: ExecutionStatus; actualResult: string; executedAt: string | null
}

export interface Ratio { covered: number; total: number }
export interface CoverageReport {
  requirements: Ratio
  items: Ratio
  techniques: { technique: Technique; measures: (Ratio & { label: string })[] }[]
  matrix: { code: string; title: string; priority: Priority; testCaseCodes: string[] }[]
  testCaseCodes: string[]
  uncoveredItems: { code: string; kind: CoverageItemKind; description: string; requirementCode: string; technique: Technique }[]
}

export interface RunStage {
  name: StageName; status: RunStatus; detail: string; inputTokens: number; outputTokens: number
}
export interface Run {
  id: string; kind: RunKind; status: RunStatus; error: string | null
  stages: RunStage[]; startedAt: string; finishedAt: string | null
}

export interface BundleSummary {
  id: string; framework: Framework; createdAt: string; fileCount: number
  automatedCaseCodes: string[]; warnings: string[]
}
export interface Bundle extends BundleSummary {
  files: { path: string; content: string; generated: boolean }[]
}

export interface ExitCriteria {
  minRequirementCoveragePct: number; minItemCoveragePct: number; allHighRiskCovered: boolean
  maxOpenHighFindings: number; allHighPriorityExecuted: boolean; maxFailedHighPriority: number
}
export interface TestPlan {
  project: { name: string; description: string; sutNotes: string }
  testBasis: string[]; inScope: string[]; outOfScope: string[]; objectives: string[]
  riskRegister: { code: string; title: string; risk: Priority; mitigation: string }[]
  levels: TestLevel[]; types: TestType[]; techniques: Partial<Record<Technique, string[]>>
  entryCriteria: string[]; exitCriteria: ExitCriteria; deliverables: string[]; automationApproach: string
}
export interface PlanView { plan: TestPlan; markdown: string }

export interface CriterionResult { name: string; target: string; actual: string; met: boolean }
export interface CompletionReport {
  execution: Record<ExecutionStatus, number>; criteria: CriterionResult[]; residualRisks: string[]
  exitCriteriaMet: boolean; coverage: CoverageReport
}
export interface ReportView { report: CompletionReport; markdown: string }
