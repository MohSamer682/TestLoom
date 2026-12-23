import type {
  CoverageItemKind, DefectSeverity, DefectStatus, FindingCategory, Framework, Priority, Provider, QualityCharacteristic,
  PlanTestType, Ratio, RequirementType, ReviewStatus, StageName, Technique, ExecutionStatus, TestLevel, TestType,
} from '../types'

/** Whole percentage, or null when there is nothing to cover. Only a complete result shows 100, only an empty one 0. */
export function percent({ covered, total }: Ratio): number | null {
  if (total === 0) return null
  if (covered >= total) return 100
  if (covered <= 0) return 0
  return Math.min(99, Math.max(1, Math.round((covered / total) * 100)))
}

export function coverageText(ratio: Ratio): string {
  const value = percent(ratio)
  return value === null ? 'Nothing to cover yet' : `${ratio.covered} of ${ratio.total} covered (${value}%)`
}

const techniques: Record<Technique, string> = {
  EQUIVALENCE_PARTITIONING: 'Equivalence partitioning',
  BVA_2_VALUE: 'Boundary value analysis (2-value)',
  BVA_3_VALUE: 'Boundary value analysis (3-value)',
  DECISION_TABLE: 'Decision table testing',
  STATE_TRANSITION: 'State transition testing',
  ACCEPTANCE_CRITERIA: 'Acceptance criteria',
  CHECKLIST_BASED: 'Checklist-based testing',
  ERROR_GUESSING: 'Error guessing',
  EXPLORATORY: 'Exploratory testing (session-based)',
}
export const techniqueLabel = (t: Technique) => techniques[t]

const itemKinds: Record<CoverageItemKind, string> = {
  VALID_PARTITION: 'Valid partition',
  INVALID_PARTITION: 'Invalid partition',
  BOUNDARY_VALUE: 'Boundary value',
  DECISION_RULE: 'Decision rule',
  STATE: 'State',
  VALID_TRANSITION: 'Valid transition',
  INVALID_TRANSITION: 'Invalid transition',
  ACCEPTANCE_CRITERION: 'Acceptance criterion',
  CHECKLIST_ITEM: 'Checklist item',
  ERROR_GUESS: 'Error guess',
  CHARTER: 'Test charter',
}
export const itemKindLabel = (k: CoverageItemKind) => itemKinds[k]

const requirementTypes: Record<RequirementType, string> = {
  FUNCTIONAL: 'Functional', NON_FUNCTIONAL: 'Non-functional', BUSINESS_RULE: 'Business rule',
}
export const requirementTypeLabel = (t: RequirementType) => requirementTypes[t]

/** "PERFORMANCE_EFFICIENCY" -> "Performance efficiency" */
const sentence = (value: string) => value.charAt(0) + value.slice(1).toLowerCase().replaceAll('_', ' ')
export const qualityLabel = (q: QualityCharacteristic) => sentence(q)
export const priorityLabel = (p: Priority) => sentence(p)
export const findingLabel = (c: FindingCategory) => (c === 'UNTESTABLE' ? 'Not testable' : sentence(c))

const statuses: Record<ReviewStatus, string> = {
  NEEDS_REVIEW: 'Needs review', APPROVED: 'Approved', REJECTED: 'Rejected',
}
export const statusLabel = (s: ReviewStatus) => statuses[s]

const providers: Record<Provider, string> = {
  ANTHROPIC: 'Anthropic', OPENAI: 'OpenAI', GEMINI: 'Google Gemini', OPENAI_COMPATIBLE: 'OpenAI-compatible endpoint',
}
export const providerLabel = (p: Provider) => providers[p]

const stages: Record<StageName, string> = {
  ANALYSE: 'Analyse requirements',
  DESIGN: 'Design test conditions',
  WRITE: 'Write test cases',
  GAP_FILL: 'Fill coverage gaps',
  AUTOMATE: 'Write automation code',
  BUSINESS_ANALYSIS: 'Find the modules, features and functionalities',
  REVISE_ANALYSIS: 'Apply your comments to the analysis',
  PLAN_TESTS: 'Write suites and test cases',
  REVISE_TEST_PLAN: 'Apply your comments to the test plan',
}
export const stageLabel = (s: StageName) => stages[s]

const frameworks: Record<Framework, string> = {
  SELENIUM_JAVA: 'Selenium + Java (TestNG)', CYPRESS_TS: 'Cypress (TypeScript)',
}
export const frameworkLabel = (f: Framework) => frameworks[f]

export const formatDate = (iso: string) =>
  new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })

/** A file-name-safe form of a project name. */
export const slug = (name: string) => name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'project'

export const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

export const executionLabel = (status: ExecutionStatus): string =>
  ({ NOT_RUN: 'Not run', PASSED: 'Passed', FAILED: 'Failed', BLOCKED: 'Blocked' })[status]
export const levelLabel = (level: TestLevel): string => sentence(level)
export const testTypeLabel = (type: TestType): string => (type === 'BLACK_BOX' ? 'Black-box' : type === 'WHITE_BOX' ? 'White-box' : sentence(type).replace('Non functional', 'Non-functional'))

const severities: Record<DefectSeverity, string> = { CRITICAL: 'Critical', HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' }
export const severityLabel = (s: DefectSeverity) => severities[s]
const defectStatuses: Record<DefectStatus, string> = {
  OPEN: 'Open', FIXED: 'Fixed, awaiting re-test', REOPENED: 'Reopened', DEFERRED: 'Deferred',
  CLOSED: 'Closed', REJECTED: 'Rejected', DUPLICATE: 'Duplicate',
}
export const defectStatusLabel = (s: DefectStatus) => defectStatuses[s]

const planTestTypes: Record<PlanTestType, string> = {
  SMOKE: 'Smoke', REGRESSION: 'Regression', INTEGRATION: 'Integration', API: 'API', UI: 'UI', END_TO_END: 'End-to-end',
  ACCEPTANCE: 'Acceptance', SECURITY: 'Security', PERFORMANCE: 'Performance', USABILITY: 'Usability',
}
/** In the order a team usually runs them. */
export const allPlanTestTypes = Object.keys(planTestTypes) as PlanTestType[]
export const planTestTypeLabel = (t: PlanTestType) => planTestTypes[t]

/** 1500 -> "1.5 s", 95000 -> "1 min 35 s" */
export function durationLabel(ms: number): string {
  if (ms < 1000) return `${ms} ms`
  const seconds = ms / 1000
  if (seconds < 60) return `${seconds < 10 ? seconds.toFixed(1) : Math.round(seconds)} s`
  const whole = Math.round(seconds)
  return `${Math.floor(whole / 60)} min ${whole % 60} s`
}
