# How TestLoom applies ISTQB

TestLoom follows ISTQB CTFL v4.0 (Foundation) and CTAL-TAE v2.0 (Test Automation Engineering). The test plan and test case layout also follow ISO/IEC/IEEE 29119-3 (test documentation).

The model drafts requirements, test cases and scripts. It never decides whether they are correct. The rules below live in plain Java under `backend/src/main/java/io/testloom/core`. A draft that breaks one is sent back to the model once with the errors listed, and the run fails if the second reply still breaks it. Every number in the app is counted in code: coverage, risk, suitability, and exit criteria.

## Test analysis and design

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Test basis | CTFL 1.4.3 | Every requirement keeps a `sourceRef` to its document, and the plan lists every document used. | `TestPlan` |
| Review | CTFL 3.1.3, 3.2 | Findings use the requirement defect types of 3.1.3: ambiguity, contradiction, omission, inaccuracy, duplication, plus untestable and inconsistency. Open high-severity findings block exit. | `FindingCategory`, `ExitCriteria` |
| Equivalence partitioning | CTFL 4.2.1 | At least two partitions, at least one of them valid. Partitions don't overlap, and with several inputs the model aims for Each Choice coverage. | `TechniqueRules`, `Prompts` |
| Invalid partitions | CTFL 4.2.1 | One invalid partition per test, so one failure can't hide another. | `TestCaseRules` |
| Boundary value analysis | CTFL 4.2.2 | At least two values (2-value) or three (3-value) per boundary. | `TechniqueRules` |
| Decision tables | CTFL 4.2.3 | At least two rules. Coverage counts rules. | `TechniqueRules` |
| State transitions | CTFL 4.2.4 | Coverage of all states, valid transitions (0-switch) and all transitions. One invalid transition per test, so one failure can't hide another. | `TechniqueRules`, `TestCaseRules` |
| Experience-based | CTFL 4.4 | Error guessing, checklists, and exploratory charters. Charters always stay manual. | `TechniqueRules`, `AutomationSuitability` |
| Acceptance criteria | CTFL 4.5 | A requirement with acceptance criteria always gets an acceptance-criteria condition with one coverage item per criterion, and the suite gets the Acceptance level. User stories keep their criteria word for word. | `DesignStage`, `TestWriter` |
| Test cases | CTFL 4.1 | Each test traces to a requirement, names only coverage items that exist, and has an expected result on every step. Positive tests cover no invalid items; negative tests cover at least one. | `TestCaseRules` |
| Traceability | CTFL 1.4.4 | The requirement-to-test matrix is built from stored links. A test may only list requirements whose coverage items it covers, so no requirement reads as covered by a test that doesn't test it. | `TestWriter`, `CoverageCalculator` |

## Test management

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Risk | CTFL 5.2.1 | Risk = likelihood × impact, each LOW 1, MEDIUM 2, HIGH 3. A score of 6 or more is high, 3 or 4 medium. Test priority follows risk. | `RiskLevel` |
| Levels and types | CTFL 2.2 | System and Acceptance levels; functional, non-functional, black-box and regression types, all taken from the basis. | `TestPlan` |
| Test plan | CTFL 5.1.1, ISO 29119-3 | Context, basis, scope, objectives, assumptions and constraints, stakeholders, communication, risk register (product risks with likelihood and impact, plus project risks), approach (levels, types, techniques, risk-based prioritization, independence, metrics, automation), entry and exit criteria, suspension and resumption criteria, deliverables, environment and test data, budget and schedule. Rebuilt on every request. | `TestPlan` |
| Test case prioritization | CTFL 5.1.5 | Risk-based: a test takes the highest risk level of the requirements it covers. | `TestWriter`, `TestPlan` |
| Exit criteria | CTFL 5.1.3 | Defaults: 100% requirement coverage, 90% item coverage, every high-risk requirement tested, no open high findings, every planned test executed and none failed. A blocked test counts as not executed. | `ExitCriteria` |
| Completion report | CTFL 5.3.2 | Results (passed, failed, blocked, not run), coverage per technique, each exit criterion met or not, and residual risks per requirement, highest risk first: no test, failed, blocked or not run. | `TestCompletionReport` |
| Test log and metrics | CTFL 1.4.3, 5.3.1 | Every result, entered by hand or imported from CI, is kept with its build, environment, duration and retries. The report counts progress, pass rate, regressions, flaky tests, defects per executed test, defects closed and coverage from that log. Blocked tests do not count as executed. | `ExecutionReport` |
| Test report | CTFL 5.3.2 | Readiness for the stakeholders (ready, ready with risks, not ready) with every reason, results per requirement and per risk, suite, level, technique and feature, failures with their defects, impediments, defects not fixed, the trend by build, metrics and lessons learned. Markdown, HTML and JSON. | `ExecutionReport`, `ReportDocument` |
| Defect reports | CTFL 5.5 | Title, test case, severity, priority, status, steps, expected and actual result, build and environment. A defect logged from a failed test starts with that test's steps and results. Statuses: open, fixed, reopened, deferred, closed, rejected, duplicate. | `DefectController`, `DefectStatus` |
| Confirmation testing | CTFL 2.2.3 | A fixed defect is confirmed only by a passing result of its test recorded after the fix; a new failure shows it failed again. A test that passed before and fails now is flagged as a regression. | `ExecutionReport` |

## Business analyst and test manager flow

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Feature risk | CTFL 5.2.1 | The model gives each feature a likelihood and an impact; the server works out its priority as likelihood × impact. | `WorkflowRules` |
| Open questions | CTFL 3.1.3 | Gaps and defects in the document go into open questions instead of invented behaviour. | `WorkflowPrompts` |
| Plan header | CTFL 5.1.1, 5.1.3 | The approach names levels, types, techniques and risk-based ordering. Each exit criterion must be measurable (a number, a percentage, or all, every, no). | `WorkflowRules` |
| Test cases | CTFL 4.2, ISO 29119-3 | Each case names its technique. Boundary cases use boundary value analysis and give the exact values. A functionality with business rules needs at least one negative or boundary case. | `WorkflowRules` |
| Edge cases | CTFL 4.2.2, 4.2.4, 4.4.1 | Every functionality needs at least one edge case: a situation that rarely happens to users, or that nobody expects. The case says why it is rare. ISTQB has no "edge case" term, so each one names the technique that finds it: error guessing for an anticipated failure, boundary value analysis for an extreme value at a stated limit, or state transition testing for events in an unexpected order. | `WorkflowRules` |
| Run labels | CTFL 2.2 | Each case names the runs it belongs to: smoke, regression, integration, API, UI, end-to-end, acceptance, security, performance or usability. Every suite has a regression case. Only integration and end-to-end cases may cross features. | `PlanTestType`, `WorkflowRules` |
| Test levels | CTFL 2.2.1 | Run labels mix ISTQB levels and types, so each case also has an ISTQB test level that must agree with them: acceptance cases are at the acceptance level, integration cases at component integration (this system's own modules) or system integration (an external system), the rest at system level. Component (unit) testing is out of reach without code. | `TestSuitePlan.Case`, `WorkflowRules` |
| Test types | CTFL 2.2.2, 2.2.3 | Worked out in code from the labels: functional, non-functional (security, performance and usability are ISO/IEC 25010 quality characteristics), black-box, and regression. Smoke, API, UI and end-to-end describe how a case is run, not a type. | `TestSuitePlan.Case`, `PlanTestType` |

### How the run labels map to ISTQB

| Label | ISTQB meaning |
|---|---|
| Smoke | A smoke test suite (glossary): the main functions, checked before planned testing starts |
| Regression | Change-related test type (2.2.3) |
| Integration | Test level (2.2.1): component integration or system integration |
| Acceptance | Test level (2.2.1) |
| Security, Performance, Usability | Non-functional testing (2.2.2) of an ISO/IEC 25010 quality characteristic |
| API, UI | The interface a test uses; not a level or type |
| End-to-end | A whole user journey, run at system or acceptance level |

## Test reports

The completion report export follows CTFL 5.3.2: summary, results against the exit criteria, impediments, metrics, defects not fixed, residual risks, deviations from the test plan, and lessons learned. Deviations are counted (planned tests not executed, requirements with no test); schedule, effort and lessons learned are left for the test manager, because TestLoom doesn't record them.

## Test automation

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Suitability | CTAL-TAE | Scored out of 10 from run frequency, feature stability, risk and data reuse. 7 or more is a candidate. Tests that need human judgement, or cover an unstable feature, stay manual, and the reason is shown. | `AutomationSuitability` |
| Architecture | CTAL-TAE | Test scripts call flows and page objects, which call the core library. Scripts may not use locators; page objects must extend `BasePage`. | `BundleChecks`, `scaffold/` |
| Script quality | CTAL-TAE | No fixed sleeps, at least one assertion per test, and no hard-coded URLs. Base URLs come from per-environment config. | `BundleChecks` |
| Approach | CTAL-TAE | Structured, data-driven scripts with config per environment and results published by CI. Driver setup, config and CI files come from fixed templates, not the model. | `Templates`, `TestPlan` |

## Out of scope

White-box techniques, because no source code goes in. Running the generated suites, because that belongs in the team's own CI; TestLoom imports the results (JUnit XML, testng-results.xml, Mochawesome or Allure JSON) and matches them to test cases by their TC code.

## Known gaps

The pipeline has been run end to end with the stand-in model in `tools/mock-llm.mjs` only. Each real provider still needs one full run to tune the prompts against real replies.
