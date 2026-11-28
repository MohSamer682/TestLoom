// Stand-in for the TestLoom backend, for working on the frontend without Java.
// It follows the contract in src/types.ts, keeps everything in memory, and "runs" the
// pipeline with canned results for a leave-management module. Not for production use.
//
//   npm run mock-api            (listens on 8787)
//   TESTLOOM_API=http://localhost:8787 npm run dev

import { createServer } from 'node:http'
import { randomUUID } from 'node:crypto'

const PORT = Number(process.env.PORT ?? 8787)
const STAGE_MS = Number(process.env.STAGE_MS ?? 1200)

const db = { users: [], sessions: new Map(), keys: [], projects: [], runs: [] }
const now = () => new Date().toISOString()
const code = (prefix, n) => `${prefix}-${String(n).padStart(3, '0')}`

// ---------- canned analysis of a leave-management SRS ----------
const REQUIREMENTS = [
  { title: 'Submit a leave request', type: 'FUNCTIONAL', q: null, feature: 'Leave requests', priority: 'HIGH',
    why: 'Core flow; every other feature depends on it.', src: 'SRS 3.1',
    statement: 'An employee can submit a leave request by choosing a leave type, a start date and an end date. A submitted request is saved with status Pending.',
    ac: ['The request appears in “My requests” with status Pending.', 'The start date cannot be after the end date.'],
    technique: 'ACCEPTANCE_CRITERIA', rationale: 'The requirement is a user story with explicit acceptance criteria.',
    items: [['ACCEPTANCE_CRITERION', 'Submitted request is listed as Pending', 'Annual leave, 3 to 5 March', 'Request is listed in “My requests” with status Pending'],
            ['ACCEPTANCE_CRITERION', 'Start date after end date is refused', 'Start 10 March, end 8 March', 'Message “Start date must be on or before the end date”; nothing is saved']] },
  { title: 'Annual leave duration limits', type: 'BUSINESS_RULE', q: null, feature: 'Leave requests', priority: 'HIGH',
    why: 'A wrong limit lets invalid requests reach payroll.', src: 'SRS 3.2',
    statement: 'A single annual leave request must cover at least 1 and at most 21 working days.',
    ac: [], technique: 'BVA_3_VALUE', rationale: 'An ordered numeric range with two boundaries (1 and 21).',
    items: [['BOUNDARY_VALUE', '0 days (below lower boundary)', '0 working days', 'Request refused: “Choose at least 1 working day”'],
            ['BOUNDARY_VALUE', '1 day (lower boundary)', '1 working day', 'Request accepted'],
            ['BOUNDARY_VALUE', '2 days (above lower boundary)', '2 working days', 'Request accepted'],
            ['BOUNDARY_VALUE', '20 days (below upper boundary)', '20 working days', 'Request accepted'],
            ['BOUNDARY_VALUE', '21 days (upper boundary)', '21 working days', 'Request accepted'],
            ['BOUNDARY_VALUE', '22 days (above upper boundary)', '22 working days', 'Request refused: “A request can cover at most 21 working days”']] },
  { title: 'Leave balance check', type: 'BUSINESS_RULE', q: null, feature: 'Leave requests', priority: 'HIGH',
    why: 'Over-booking leave has a direct payroll cost.', src: 'SRS 3.3',
    statement: 'A request is refused when the days requested exceed the employee’s remaining balance for that leave type.',
    ac: [], technique: 'EQUIVALENCE_PARTITIONING', rationale: 'Requested days fall into classes the system treats alike.',
    items: [['VALID_PARTITION', 'Days requested are within the balance', 'Balance 10, request 4', 'Request accepted; balance shows 6 pending approval'],
            ['VALID_PARTITION', 'Days requested equal the balance', 'Balance 10, request 10', 'Request accepted'],
            ['INVALID_PARTITION', 'Days requested exceed the balance', 'Balance 10, request 11', 'Request refused: “You have 10 days left”'],
            ['INVALID_PARTITION', 'Balance is zero', 'Balance 0, request 1', 'Request refused: “You have 0 days left”']] },
  { title: 'Approval routing', type: 'BUSINESS_RULE', q: null, feature: 'Approvals', priority: 'MEDIUM',
    why: 'Wrong routing delays leave but is visible and reversible.', src: 'SRS 3.2 and 4.1',
    statement: 'Requests of up to 5 days need line manager approval. Longer requests also need HR approval. Sick leave with a medical certificate never needs HR approval.',
    ac: [], technique: 'DECISION_TABLE', rationale: 'The outcome depends on a combination of conditions.',
    items: [['DECISION_RULE', 'Annual leave, 5 days or fewer: manager only', 'Annual, 5 days', 'Routed to line manager only'],
            ['DECISION_RULE', 'Annual leave, more than 5 days: manager then HR', 'Annual, 6 days', 'Routed to line manager, then HR'],
            ['DECISION_RULE', 'Sick leave with certificate, more than 5 days: manager only', 'Sick, 8 days, certificate attached', 'Routed to line manager only'],
            ['DECISION_RULE', 'Sick leave without certificate, more than 5 days: manager then HR', 'Sick, 8 days, no certificate', 'Routed to line manager, then HR']] },
  { title: 'Request lifecycle', type: 'FUNCTIONAL', q: null, feature: 'Approvals', priority: 'HIGH',
    why: 'An illegal state change can approve leave nobody reviewed.', src: 'SRS 4.2',
    statement: 'A request moves Draft → Pending → Approved or Rejected. An approved request can be cancelled before its start date. No other change of status is allowed.',
    ac: [], technique: 'STATE_TRANSITION', rationale: 'The requirement describes states and the events that move between them.',
    items: [['STATE', 'Draft'], ['STATE', 'Pending'], ['STATE', 'Approved'], ['STATE', 'Rejected'], ['STATE', 'Cancelled'],
            ['VALID_TRANSITION', 'Draft → Pending on submit', 'Draft request', 'Status becomes Pending'],
            ['VALID_TRANSITION', 'Pending → Approved on approve', 'Pending request', 'Status becomes Approved'],
            ['VALID_TRANSITION', 'Pending → Rejected on reject', 'Pending request', 'Status becomes Rejected'],
            ['VALID_TRANSITION', 'Approved → Cancelled before the start date', 'Approved request starting next week', 'Status becomes Cancelled; balance restored'],
            ['INVALID_TRANSITION', 'Rejected → Approved is refused', 'Rejected request', 'No approve action is offered; a direct call returns an error'],
            ['INVALID_TRANSITION', 'Approved → Cancelled after the start date is refused', 'Approved request that started yesterday', 'Cancel is refused: “Leave has already started”']] },
  { title: 'Manager notification', type: 'FUNCTIONAL', q: null, feature: 'Notifications', priority: 'MEDIUM',
    why: 'A missed email delays approval; the request is still visible in the app.', src: 'SRS 5.1',
    statement: 'When a request is submitted, the line manager receives an email within 1 minute.',
    ac: ['The email names the employee, the leave type and the dates.'],
    technique: 'ACCEPTANCE_CRITERIA', rationale: 'One observable outcome with a stated criterion.',
    items: [['ACCEPTANCE_CRITERION', 'Manager receives an email naming employee, type and dates within 1 minute', 'Annual leave, 3 to 5 March', 'Email arrives within 60 seconds with all three details']] },
  { title: 'Balance page response time', type: 'NON_FUNCTIONAL', q: 'PERFORMANCE_EFFICIENCY', feature: 'Leave balance', priority: 'MEDIUM',
    why: 'Slow pages annoy but do not corrupt data.', src: 'SRS 6.1',
    statement: 'The leave balance page loads within 2 seconds with 500 concurrent users.',
    ac: [], technique: 'CHECKLIST_BASED', rationale: 'A measurable quality target checked under stated load.',
    items: [['CHECKLIST_ITEM', '95th percentile load time is 2 s or less at 500 concurrent users', '500 virtual users, 10 minute run', 'p95 ≤ 2.0 s; no errors']] },
  { title: 'Access to leave requests', type: 'NON_FUNCTIONAL', q: 'SECURITY', feature: 'Access control', priority: 'HIGH',
    why: 'Leave records include medical information.', src: 'SRS 6.3',
    statement: 'Employees see only their own requests. Managers see requests of their direct reports only.',
    ac: [], technique: 'ERROR_GUESSING', rationale: 'Access rules fail in predictable ways worth probing directly.',
    items: [['ERROR_GUESS', 'Employee opens another employee’s request by changing the ID in the URL', 'Request ID of a colleague', 'Access denied page; request details are not shown'],
            ['ERROR_GUESS', 'Manager opens a request from another team', 'Request ID from another team', 'Access denied page'],
            ['ERROR_GUESS', 'Former manager still sees requests after a reporting-line change', 'Employee moved to a new manager', 'Old manager no longer sees the employee’s requests']] },
  { title: 'Ease of use', type: 'NON_FUNCTIONAL', q: 'USABILITY', feature: 'General', priority: 'LOW',
    why: 'No measurable criterion is given.', src: 'SRS 6.4',
    statement: 'The system should be user-friendly.', ac: [], technique: null, items: [] },
]
const FINDINGS = [
  { req: 9, category: 'UNTESTABLE', severity: 'MEDIUM', description: '“User-friendly” has no measurable criterion, so no test can pass or fail against it.', suggestion: 'State a measurable target, for example “a new employee submits a request in under 2 minutes without help”.' },
  { req: 2, category: 'AMBIGUITY', severity: 'HIGH', description: 'It is not stated whether public holidays inside the period count toward the 21 working days.', suggestion: 'Ask the business owner and add the rule to section 3.2.' },
  { req: 4, category: 'CONTRADICTION', severity: 'HIGH', description: 'Section 3.2 sends requests longer than 5 days to HR; section 4.1 says longer than 7 days.', suggestion: 'Confirm the threshold. The requirement here uses 5 days from section 3.2.' },
  { req: null, category: 'OMISSION', severity: 'MEDIUM', description: 'Nothing says what happens to pending requests when an employee’s manager changes.', suggestion: 'Add a requirement for re-routing pending requests.' },
]
// Left without a test by the first generation so the gap-fill step has something to do.
const FIRST_PASS_SKIPS = new Set(['Rejected → Approved is refused', 'Approved → Cancelled after the start date is refused', '22 days (above upper boundary)'])
const KEEP_MANUAL = new Set(['CHECKLIST_BASED', 'ERROR_GUESSING', 'EXPLORATORY'])

// ---------- canned automation projects ----------
const BUNDLES = {
  SELENIUM_JAVA: {
    template: {
      'pom.xml': '<project xmlns="http://maven.apache.org/POM/4.0.0">\n  <modelVersion>4.0.0</modelVersion>\n  <groupId>com.example</groupId>\n  <artifactId>leave-ui-tests</artifactId>\n  <version>1.0.0</version>\n  <!-- selenium-java, testng, slf4j: see the full file in the download -->\n</project>\n',
      'src/main/java/core/DriverManager.java': 'package core;\n\nimport org.openqa.selenium.WebDriver;\n\n/** One driver per test thread (singleton per thread). */\npublic final class DriverManager {\n    private static final ThreadLocal<WebDriver> DRIVER = new ThreadLocal<>();\n\n    private DriverManager() {}\n\n    public static WebDriver get() {\n        if (DRIVER.get() == null) DRIVER.set(DriverFactory.create(Config.get("browser")));\n        return DRIVER.get();\n    }\n\n    public static void quit() {\n        if (DRIVER.get() != null) { DRIVER.get().quit(); DRIVER.remove(); }\n    }\n}\n',
      'src/main/java/core/BasePage.java': 'package core;\n\nimport java.time.Duration;\nimport org.openqa.selenium.By;\nimport org.openqa.selenium.WebElement;\nimport org.openqa.selenium.support.ui.ExpectedConditions;\nimport org.openqa.selenium.support.ui.WebDriverWait;\n\n/** Facade over WebDriver: pages use these calls, never the driver directly. */\npublic abstract class BasePage {\n    private final WebDriverWait wait = new WebDriverWait(DriverManager.get(), Duration.ofSeconds(10));\n\n    protected WebElement visible(By locator) { return wait.until(ExpectedConditions.visibilityOfElementLocated(locator)); }\n    protected void click(By locator) { wait.until(ExpectedConditions.elementToBeClickable(locator)).click(); }\n    protected void type(By locator, String text) { WebElement field = visible(locator); field.clear(); field.sendKeys(text); }\n    protected String textOf(By locator) { return visible(locator).getText(); }\n}\n',
      '.github/workflows/ui-tests.yml': 'name: UI tests\non: [push, workflow_dispatch]\njobs:\n  test:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - uses: actions/setup-java@v4\n        with: { distribution: temurin, java-version: 21 }\n      - run: mvn -B test -Denv=staging -Dheadless=true\n',
    },
    generated: {
      'src/main/java/business/pages/LeaveRequestPage.java': 'package business.pages;\n\nimport core.BasePage;\nimport org.openqa.selenium.By;\n\npublic class LeaveRequestPage extends BasePage {\n    // VERIFY-LOCATOR: inferred from the requirements, not from the real page.\n    private final By leaveType = By.cssSelector("[data-testid=\'leave-type\']");\n    private final By workingDays = By.cssSelector("[data-testid=\'working-days\']");\n    private final By submit = By.cssSelector("[data-testid=\'submit-request\']");\n    private final By message = By.cssSelector("[data-testid=\'form-message\']");\n\n    public LeaveRequestPage chooseType(String type) { type(leaveType, type); return this; }\n    public LeaveRequestPage enterWorkingDays(int days) { type(workingDays, String.valueOf(days)); return this; }\n    public LeaveRequestPage submit() { click(submit); return this; }\n    public String message() { return textOf(message); }\n}\n',
      'src/main/java/business/flows/LeaveRequestFlow.java': 'package business.flows;\n\nimport business.pages.LeaveRequestPage;\n\n/** User actions built from page objects, reused across test scripts. */\npublic class LeaveRequestFlow {\n    private final LeaveRequestPage page = new LeaveRequestPage();\n\n    public String requestAnnualLeave(int workingDays) {\n        return page.chooseType("Annual").enterWorkingDays(workingDays).submit().message();\n    }\n}\n',
      'src/test/java/tests/LeaveDurationTest.java': 'package tests;\n\nimport static org.testng.Assert.assertEquals;\n\nimport business.flows.LeaveRequestFlow;\nimport core.BaseTest;\nimport org.testng.annotations.DataProvider;\nimport org.testng.annotations.Test;\n\npublic class LeaveDurationTest extends BaseTest {\n    private final LeaveRequestFlow leave = new LeaveRequestFlow();\n\n    @DataProvider\n    public Object[][] durations() {\n        return new Object[][] {\n            {"TC-003", 0, "Choose at least 1 working day"},\n            {"TC-004", 1, "Request submitted"},\n            {"TC-005", 2, "Request submitted"},\n            {"TC-006", 20, "Request submitted"},\n            {"TC-007", 21, "Request submitted"},\n        };\n    }\n\n    @Test(dataProvider = "durations", description = "TC-003 TC-004 TC-005 TC-006 TC-007: annual leave duration boundaries")\n    public void annualLeaveDurationBoundaries(String testCase, int days, String expectedMessage) {\n        assertEquals(leave.requestAnnualLeave(days), expectedMessage, testCase);\n    }\n}\n',
    },
    warnings: [],
  },
  CYPRESS_TS: {
    template: {
      'package.json': '{\n  "name": "leave-ui-tests",\n  "private": true,\n  "scripts": { "test": "cypress run", "open": "cypress open" },\n  "devDependencies": { "cypress": "^14.0.0", "typescript": "^5.6.0" }\n}\n',
      'cypress.config.ts': "import { defineConfig } from 'cypress'\n\nexport default defineConfig({\n  e2e: { baseUrl: process.env.BASE_URL ?? 'http://localhost:3000', specPattern: 'cypress/e2e/**/*.cy.ts' },\n})\n",
      '.github/workflows/ui-tests.yml': 'name: UI tests\non: [push, workflow_dispatch]\njobs:\n  test:\n    runs-on: ubuntu-latest\n    steps:\n      - uses: actions/checkout@v4\n      - uses: cypress-io/github-action@v6\n',
    },
    generated: {
      'cypress/pages/LeaveRequestPage.ts': "// VERIFY-LOCATOR: inferred from the requirements, not from the real page.\nexport class LeaveRequestPage {\n  visit() { cy.visit('/leave/new'); return this }\n  chooseType(type: string) { cy.get('[data-testid=leave-type]').select(type); return this }\n  enterWorkingDays(days: number) { cy.get('[data-testid=working-days]').clear().type(String(days)); return this }\n  submit() { cy.get('[data-testid=submit-request]').click(); return this }\n  message() { return cy.get('[data-testid=form-message]') }\n}\n",
      'cypress/flows/leaveRequest.ts': "import { LeaveRequestPage } from '../pages/LeaveRequestPage'\n\nexport function requestAnnualLeave(days: number) {\n  return new LeaveRequestPage().visit().chooseType('Annual').enterWorkingDays(days).submit().message()\n}\n",
      'cypress/e2e/leaveDuration.cy.ts': "import { requestAnnualLeave } from '../flows/leaveRequest'\n\ndescribe('Annual leave duration limits', () => {\n  const cases = [\n    { id: 'TC-003', days: 0, message: 'Choose at least 1 working day' },\n    { id: 'TC-004', days: 1, message: 'Request submitted' },\n    { id: 'TC-007', days: 21, message: 'Request submitted' },\n  ]\n  cases.forEach(({ id, days, message }) => {\n    it(`${id}: ${days} working days`, () => {\n      requestAnnualLeave(days).should('have.text', message)\n    })\n  })\n})\n",
    },
    warnings: ['cypress/e2e/leaveDuration.cy.ts: TC-005 and TC-006 are automation candidates but no test names them.'],
  },
}

// ---------- pipeline simulation ----------
function analyse(project) {
  project.requirements = REQUIREMENTS.map((r, i) => ({
    id: randomUUID(), code: code('REQ', i + 1), title: r.title, statement: r.statement, type: r.type,
    qualityCharacteristic: r.q, feature: r.feature, priority: r.priority, priorityRationale: r.why,
    sourceRef: r.src, acceptanceCriteria: r.ac, status: 'NEEDS_REVIEW', spec: r,
  }))
  project.findings = FINDINGS.map((f) => ({
    id: randomUUID(), requirementCode: f.req ? code('REQ', f.req) : null, category: f.category,
    severity: f.severity, description: f.description, suggestion: f.suggestion,
  }))
  project.conditions = []; project.suites = []; project.testCases = []; project.bundles = []
  return `${project.requirements.length} requirements, ${project.findings.length} findings`
}

function design(project) {
  let added = 0
  for (const req of project.requirements) {
    if (req.status !== 'APPROVED' || !req.spec.technique) continue
    if (project.conditions.some((c) => c.requirementCode === req.code)) continue
    const itemBase = project.conditions.flatMap((c) => c.coverageItems).length
    project.conditions.push({
      id: randomUUID(), code: code('TCN', project.conditions.length + 1), requirementCode: req.code,
      description: req.spec.title, technique: req.spec.technique, rationale: req.spec.rationale,
      coverageItems: req.spec.items.map(([kind, description, data, expected], i) =>
        ({ code: code('CI', itemBase + i + 1), kind, description, data, expected })),
    })
    added++
  }
  return `${added} test conditions`
}

function write(project, skip) {
  const isCovered = (itemCode) => project.testCases.some((t) => t.status !== 'REJECTED' && t.coverageItemCodes.includes(itemCode))
  let added = 0
  for (const condition of project.conditions) {
    const req = project.requirements.find((r) => r.code === condition.requirementCode)
    const suiteName = req.type === 'NON_FUNCTIONAL' ? titleCase(req.qualityCharacteristic) : req.feature
    let suite = project.suites.find((s) => s.name === suiteName)
    for (const item of condition.coverageItems) {
      if (isCovered(item.code) || skip.has(item.description) || item.kind === 'STATE') continue
      if (!suite) {
        suite = { id: randomUUID(), name: suiteName, description: `Tests for ${suiteName.toLowerCase()}` }
        project.suites.push(suite)
      }
      const negative = /refused|denied|no longer/i.test(item.expected)
      // A transition test also exercises the states at both ends.
      const states = item.kind.endsWith('TRANSITION')
        ? condition.coverageItems.filter((s) => s.kind === 'STATE' && item.description.includes(s.description)).map((s) => s.code)
        : []
      project.testCases.push({
        id: randomUUID(), code: code('TC', project.testCases.length + 1), suiteId: suite.id,
        title: item.description, objective: `Verify: ${item.description}.`,
        preconditions: 'An employee account with 10 days of annual leave remaining and an assigned line manager.',
        steps: [
          { action: 'Sign in as the employee and open “New leave request”.', testData: '', expectedResult: '' },
          { action: `Enter the test data and submit.`, testData: item.data, expectedResult: item.expected },
        ],
        priority: req.priority, polarity: negative ? 'NEGATIVE' : 'POSITIVE', technique: condition.technique,
        requirementCodes: [req.code], coverageItemCodes: [item.code, ...states],
        automationCandidate: !KEEP_MANUAL.has(condition.technique),
        automationRationale: KEEP_MANUAL.has(condition.technique)
          ? 'Needs tooling or judgement outside a UI regression suite.'
          : 'Stable, repeatable and data-driven; runs on every build.',
        status: 'NEEDS_REVIEW',
      })
      added++
    }
  }
  return `${added} test cases`
}

function automate(project, framework) {
  const canned = BUNDLES[framework]
  const files = [
    ...Object.entries(canned.generated).map(([path, content]) => ({ path, content, generated: true })),
    ...Object.entries(canned.template).map(([path, content]) => ({ path, content, generated: false })),
  ]
  const named = new Set(files.filter((f) => f.generated).flatMap((f) => f.content.match(/TC-\d{3}/g) ?? []))
  project.bundles.unshift({
    id: randomUUID(), framework, createdAt: now(), fileCount: files.length,
    automatedCaseCodes: [...named].sort(), warnings: canned.warnings, files,
  })
  return `${files.length} files`
}

const PLANS = {
  ANALYSE: (p) => [['ANALYSE', () => analyse(p)]],
  GENERATE_TESTS: (p) => [
    ['DESIGN', () => design(p)],
    ['WRITE', () => write(p, p.testCases.length ? new Set() : FIRST_PASS_SKIPS)],
    ['GAP_FILL', () => 'No further gaps requested in this pass'],
  ],
  AUTOMATE: (p, body) => [['AUTOMATE', () => automate(p, body.framework)]],
}

function startRun(project, body) {
  const plan = PLANS[body.kind](project, body)
  const run = {
    id: randomUUID(), projectId: project.id, kind: body.kind, status: 'RUNNING', error: null, startedAt: now(), finishedAt: null,
    stages: plan.map(([name]) => ({ name, status: 'QUEUED', detail: '', inputTokens: 0, outputTokens: 0 })),
    listeners: new Set(),
  }
  db.runs.push(run)
  const publish = () => run.listeners.forEach((send) => send())
  ;(async () => {
    for (const [index, [, work]] of plan.entries()) {
      const stage = run.stages[index]
      stage.status = 'RUNNING'; stage.detail = 'Waiting for the model'; publish()
      await new Promise((resolve) => setTimeout(resolve, STAGE_MS))
      stage.detail = work(); stage.status = 'SUCCEEDED'
      stage.inputTokens = 4200 + index * 1300; stage.outputTokens = 1500 + index * 700
      publish()
    }
    run.status = 'SUCCEEDED'; run.finishedAt = now(); publish()
  })()
  return run
}

// ---------- coverage, counted from the links (same rule as the backend) ----------
function coverage(project) {
  const requirements = project.requirements.filter((r) => r.status === 'APPROVED')
  const tests = project.testCases.filter((t) => t.status !== 'REJECTED')
  const approved = new Set(requirements.map((r) => r.code))
  const conditions = project.conditions.filter((c) => approved.has(c.requirementCode))
  const hit = new Set(tests.flatMap((t) => t.coverageItemCodes))
  const ratio = (items) => ({ covered: items.filter((i) => hit.has(i.code)).length, total: items.length })
  const all = conditions.flatMap((c) => c.coverageItems.map((i) => ({ ...i, requirementCode: c.requirementCode, technique: c.technique })))
  const of = (technique, ...kinds) => all.filter((i) => i.technique === technique && (!kinds.length || kinds.includes(i.kind)))
  const measures = {
    EQUIVALENCE_PARTITIONING: (t) => [{ label: 'Partitions', ...ratio(of(t)) }],
    BVA_2_VALUE: (t) => [{ label: 'Boundary values', ...ratio(of(t)) }],
    BVA_3_VALUE: (t) => [{ label: 'Boundary values', ...ratio(of(t)) }],
    DECISION_TABLE: (t) => [{ label: 'Decision rules (columns)', ...ratio(of(t)) }],
    STATE_TRANSITION: (t) => [
      { label: 'All states', ...ratio(of(t, 'STATE')) },
      { label: 'Valid transitions (0-switch)', ...ratio(of(t, 'VALID_TRANSITION')) },
      { label: 'All transitions', ...ratio(of(t, 'VALID_TRANSITION', 'INVALID_TRANSITION')) },
    ],
    ACCEPTANCE_CRITERIA: (t) => [{ label: 'Acceptance criteria', ...ratio(of(t)) }],
    CHECKLIST_BASED: (t) => [{ label: 'Checklist items', ...ratio(of(t)) }],
    ERROR_GUESSING: (t) => [{ label: 'Anticipated errors', ...ratio(of(t)) }],
    EXPLORATORY: (t) => [{ label: 'Charters', ...ratio(of(t)) }],
  }
  const matrix = requirements.map((r) => ({
    code: r.code, title: r.title, priority: r.priority,
    testCaseCodes: tests.filter((t) => t.requirementCodes.includes(r.code)).map((t) => t.code),
  }))
  return {
    requirements: { covered: matrix.filter((m) => m.testCaseCodes.length).length, total: matrix.length },
    items: ratio(all),
    techniques: [...new Set(conditions.map((c) => c.technique))].map((t) => ({ technique: t, measures: measures[t](t) })),
    matrix, testCaseCodes: tests.map((t) => t.code),
    uncoveredItems: all.filter((i) => !hit.has(i.code)).map(({ code, kind, description, requirementCode, technique }) =>
      ({ code, kind, description, requirementCode, technique })),
  }
}

// ---------- views ----------
const titleCase = (value) => value.charAt(0) + value.slice(1).toLowerCase().replaceAll('_', ' ')
const publicRun = ({ listeners, projectId, ...run }) => run
const publicProject = (p) => ({
  id: p.id, name: p.name, description: p.description, sutNotes: p.sutNotes, createdAt: p.createdAt,
  counts: { documents: p.documents.length, requirements: p.requirements.length, testCases: p.testCases.length },
})
const publicRequirement = ({ spec, ...r }) => r
const publicConditions = (p) => {
  const hit = new Set(p.testCases.filter((t) => t.status !== 'REJECTED').flatMap((t) => t.coverageItemCodes))
  return p.conditions.map((c) => ({
    ...c, coverageItems: c.coverageItems.map(({ code, kind, description }) => ({ code, kind, description, covered: hit.has(code) })),
  }))
}
const summary = ({ files, ...bundle }) => bundle

// ---------- HTTP ----------
class Problem extends Error { constructor(status, detail) { super(detail); this.status = status } }
const need = (value, detail = 'Not found.') => { if (!value) throw new Problem(404, detail); return value }

async function readBody(req) {
  const chunks = []
  for await (const chunk of req) chunks.push(chunk)
  return Buffer.concat(chunks)
}

async function handle(req, res) {
  const url = new URL(req.url, 'http://localhost')
  const path = url.pathname.replace(/^\/api/, '')
  const seg = path.split('/').filter(Boolean)
  const method = req.method
  const send = (status, body, headers = {}) => {
    res.writeHead(status, body === undefined ? headers : { 'Content-Type': 'application/json', ...headers })
    res.end(body === undefined ? undefined : JSON.stringify(body))
  }
  if (method !== 'GET' && req.headers['x-testloom-client'] !== 'web') throw new Problem(403, 'Missing client header.')

  const raw = method === 'GET' ? null : await readBody(req)
  const isJson = (req.headers['content-type'] ?? '').includes('application/json')
  const body = raw?.length && isJson ? JSON.parse(raw.toString()) : {}
  const token = /tl_session=([^;]+)/.exec(req.headers.cookie ?? '')?.[1]
  const user = db.users.find((u) => u.id === db.sessions.get(token))
  const signIn = (account) => {
    const session = randomUUID()
    db.sessions.set(session, account.id)
    send(200, { id: account.id, email: account.email, displayName: account.displayName },
      { 'Set-Cookie': `tl_session=${session}; HttpOnly; SameSite=Strict; Path=/` })
  }

  if (seg[0] === 'auth') {
    if (seg[1] === 'register') {
      if (db.users.some((u) => u.email === body.email)) throw new Problem(409, 'An account with this email already exists.')
      const account = { id: randomUUID(), email: body.email, displayName: body.displayName, password: body.password }
      db.users.push(account)
      return signIn(account)
    }
    if (seg[1] === 'login') {
      const account = db.users.find((u) => u.email === body.email && u.password === body.password)
      if (!account) throw new Problem(401, 'Email or password is incorrect.')
      return signIn(account)
    }
    if (seg[1] === 'logout') { db.sessions.delete(token); return send(204) }
    if (seg[1] === 'me') {
      if (!user) throw new Problem(401, 'Not signed in.')
      return send(200, { id: user.id, email: user.email, displayName: user.displayName })
    }
  }
  if (!user) throw new Problem(401, 'Not signed in.')
  const mine = (list) => list.filter((entry) => entry.ownerId === user.id)

  if (seg[0] === 'provider-keys') {
    if (method === 'GET') return send(200, mine(db.keys).map(({ ownerId, ...key }) => key))
    if (method === 'POST' && !seg[1]) {
      if (!body.apiKey || body.apiKey.length < 8) throw new Problem(400, 'The API key looks too short. Paste the whole key.')
      const key = { id: randomUUID(), ownerId: user.id, label: body.label, provider: body.provider, baseUrl: body.baseUrl ?? null,
        model: body.model, last4: body.apiKey.slice(-4), createdAt: now() }
      db.keys.push(key)
      const { ownerId, ...view } = key
      return send(200, view)
    }
    need(mine(db.keys).find((k) => k.id === seg[1]))
    if (method === 'DELETE') { db.keys = db.keys.filter((k) => k.id !== seg[1]); return send(204) }
    if (seg[2] === 'test') return send(200, { ok: true, message: 'Connected.', latencyMs: 412 })
  }

  if (seg[0] === 'projects' && !seg[1]) {
    if (method === 'GET') return send(200, mine(db.projects).map(publicProject))
    const project = { id: randomUUID(), ownerId: user.id, name: body.name, description: body.description ?? '', sutNotes: body.sutNotes ?? '',
      createdAt: now(), documents: [], requirements: [], findings: [], conditions: [], suites: [], testCases: [], bundles: [] }
    db.projects.push(project)
    return send(200, publicProject(project))
  }

  if (seg[0] === 'projects') {
    const project = need(mine(db.projects).find((p) => p.id === seg[1]), 'This project does not exist or is not yours.')
    const [, , resource, action] = seg
    if (!resource) {
      if (method === 'DELETE') { db.projects = db.projects.filter((p) => p !== project); return send(204) }
      return send(200, publicProject(project))
    }
    if (resource === 'documents') {
      if (method === 'GET') return send(200, project.documents)
      let filename = body.title, size = (body.text ?? '').length, kind = body.kind ?? 'SRS'
      if (action !== 'text') {
        const text = raw.toString('latin1')
        filename = /filename="([^"]+)"/.exec(text)?.[1] ?? 'document'
        kind = /name="kind"\r\n\r\n(\w+)/.exec(text)?.[1] ?? 'SRS'
        size = raw.length
        if (!/\.(pdf|docx|md|txt)$/i.test(filename)) throw new Problem(400, `${filename} is not a PDF, Word, Markdown or text file.`)
        if (/scan/i.test(filename)) throw new Problem(400, 'This PDF has no selectable text. Run OCR on it first.')
      }
      const doc = { id: randomUUID(), filename, kind, charCount: size, createdAt: now() }
      project.documents.push(doc)
      return send(200, doc)
    }
    if (resource === 'requirements') {
      if (action === 'approve-all') {
        project.requirements.forEach((r) => { if (r.status === 'NEEDS_REVIEW') r.status = 'APPROVED' })
        return send(204)
      }
      return send(200, project.requirements.map(publicRequirement))
    }
    if (resource === 'findings') return send(200, project.findings)
    if (resource === 'conditions') return send(200, publicConditions(project))
    if (resource === 'suites') {
      return send(200, project.suites.map((s) => ({ ...s, caseCount: project.testCases.filter((t) => t.suiteId === s.id).length })))
    }
    if (resource === 'test-cases') {
      if (action === 'approve-all') {
        project.testCases.forEach((t) => { if (t.status === 'NEEDS_REVIEW') t.status = 'APPROVED' })
        return send(204)
      }
      return send(200, project.testCases)
    }
    if (resource === 'coverage') return send(200, coverage(project))
    if (resource === 'bundles') return send(200, project.bundles.map(summary))
    if (resource === 'runs') {
      const runs = db.runs.filter((r) => r.projectId === project.id)
      if (action === 'latest') return runs.length ? send(200, publicRun(runs.at(-1))) : send(204)
      if (runs.some((r) => r.status === 'RUNNING')) throw new Problem(409, 'A run is already in progress for this project.')
      if (!mine(db.keys).some((k) => k.id === body.providerKeyId)) throw new Problem(400, 'Choose one of your AI keys.')
      return send(200, publicRun(startRun(project, body)))
    }
    if (resource === 'export.csv') {
      res.writeHead(200, { 'Content-Type': 'text/csv', 'Content-Disposition': 'attachment; filename="test-cases.csv"' })
      return res.end('Test case,Title\r\n' + project.testCases.map((t) => `${t.code},"${t.title.replaceAll('"', '""')}"`).join('\r\n'))
    }
  }

  const everyProject = mine(db.projects)
  if (seg[0] === 'documents' && method === 'DELETE') {
    everyProject.forEach((p) => { p.documents = p.documents.filter((d) => d.id !== seg[1]) })
    return send(204)
  }
  if ((seg[0] === 'requirements' || seg[0] === 'test-cases') && method === 'PATCH') {
    const list = everyProject.flatMap((p) => (seg[0] === 'requirements' ? p.requirements : p.testCases))
    const target = need(list.find((entry) => entry.id === seg[1]))
    Object.assign(target, body)
    return send(200, seg[0] === 'requirements' ? publicRequirement(target) : target)
  }
  if (seg[0] === 'bundles') {
    const bundle = need(everyProject.flatMap((p) => p.bundles).find((b) => b.id === seg[1]))
    if (seg[2] === 'download') {
      res.writeHead(200, { 'Content-Type': 'application/zip', 'Content-Disposition': 'attachment; filename="automation.zip"' })
      return res.end('The stand-in API does not build zip files.')
    }
    return send(200, bundle)
  }
  if (seg[0] === 'runs') {
    const run = need(db.runs.find((r) => r.id === seg[1] && everyProject.some((p) => p.id === r.projectId)))
    if (seg[2] !== 'events') return send(200, publicRun(run))
    res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache', Connection: 'keep-alive' })
    const push = () => {
      res.write(`event: run\ndata: ${JSON.stringify(publicRun(run))}\n\n`)
      if (run.status !== 'RUNNING') { run.listeners.delete(push); res.end() }
    }
    run.listeners.add(push)
    req.on('close', () => run.listeners.delete(push))
    return push()
  }
  throw new Problem(404, `No such endpoint: ${method} ${path}`)
}

createServer((req, res) => {
  handle(req, res).catch((error) => {
    const status = error instanceof Problem ? error.status : 500
    if (status === 500) console.error(error)
    res.writeHead(status, { 'Content-Type': 'application/problem+json' })
    res.end(JSON.stringify({ status, detail: error.message }))
  })
}).listen(PORT, () => console.log(`TestLoom stand-in API on http://localhost:${PORT}`))
