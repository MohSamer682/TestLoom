# How TestLoom applies ISTQB

TestLoom follows ISTQB CTFL v4.0 (Foundation) and CTAL-TAE v2.0 (Test Automation Engineering).

The model drafts requirements, test cases and scripts. It never decides whether they are correct. The rules below live in plain Java under `backend/src/main/java/io/testloom/core`. A draft that breaks one is sent back to the model once with the errors listed, and the run fails if the second reply still breaks it. Every number in the app is counted in code: coverage, risk, suitability, and exit criteria.

## Test analysis and design

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Test basis | CTFL 1.4.3 | Every requirement keeps a `sourceRef` to its document, and the plan lists every document used. | `TestPlan` |
| Review | CTFL 3.2 | Findings are ambiguity, contradiction, omission, untestable or inconsistency. Open high-severity findings block exit. | `FindingCategory`, `ExitCriteria` |
| Equivalence partitioning | CTFL 4.2.1 | At least two partitions, at least one of them valid. | `TechniqueRules` |
| Invalid partitions | CTFL 4.2.1 | One invalid partition per test, so one failure can't hide another. | `TestCaseRules` |
| Boundary value analysis | CTFL 4.2.2 | At least two values (2-value) or three (3-value) per boundary. | `TechniqueRules` |
| Decision tables | CTFL 4.2.3 | At least two rules. Coverage counts rules. | `TechniqueRules` |
| State transitions | CTFL 4.2.4 | Coverage of all states, valid transitions (0-switch) and all transitions. | `TechniqueRules` |
| Experience-based | CTFL 4.4 | Error guessing, checklists, and exploratory charters. Charters always stay manual. | `TechniqueRules`, `AutomationSuitability` |
| Acceptance criteria | CTFL 4.5 | A requirement with acceptance criteria always gets an acceptance-criteria condition with one coverage item per criterion, and the suite gets the Acceptance level. User stories keep their criteria word for word. | `DesignStage`, `TestWriter` |
| Test cases | CTFL 4.1 | Each test traces to a requirement, names only coverage items that exist, and has an expected result on every step. Positive tests cover no invalid items; negative tests cover at least one. | `TestCaseRules` |
| Traceability | CTFL 1.4.4 | The requirement-to-test matrix is built from stored links. A test may only list requirements whose coverage items it covers, so no requirement reads as covered by a test that doesn't test it. | `TestWriter`, `CoverageCalculator` |

## Test management

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Risk | CTFL 5.2.1 | Risk = likelihood × impact, each LOW 1, MEDIUM 2, HIGH 3. A score of 6 or more is high, 3 or 4 medium. Test priority follows risk. | `RiskLevel` |
| Levels and types | CTFL 2.2 | System and Acceptance levels; functional, non-functional, black-box and regression types, all taken from the basis. | `TestPlan` |
| Test plan | CTFL 5.1.1 | Context, basis, scope, objectives, risk register, approach, entry and exit criteria, deliverables, environment. Rebuilt on every request. | `TestPlan` |
| Exit criteria | CTFL 5.1.3 | Defaults: 100% requirement coverage, 90% item coverage, every high-risk requirement tested, no open high findings, every high-priority test run and none failed. | `ExitCriteria` |
| Completion report | CTFL 5.3.2 | Results (passed, failed, blocked, not run), coverage per technique, each exit criterion met or not, and every residual risk by name. | `TestCompletionReport` |

## Test automation

| Area | Syllabus | Rule | Code |
|---|---|---|---|
| Suitability | CTAL-TAE | Scored out of 10 from run frequency, feature stability, risk and data reuse. 7 or more is a candidate. Tests that need human judgement, or cover an unstable feature, stay manual, and the reason is shown. | `AutomationSuitability` |
| Architecture | CTAL-TAE | Test scripts call flows and page objects, which call the core library. Scripts may not use locators; page objects must extend `BasePage`. | `BundleChecks`, `scaffold/` |
| Script quality | CTAL-TAE | No fixed sleeps, at least one assertion per test, and no hard-coded URLs. Base URLs come from per-environment config. | `BundleChecks` |
| Approach | CTAL-TAE | Structured, data-driven scripts with config per environment and results published by CI. Driver setup, config and CI files come from fixed templates, not the model. | `Templates`, `TestPlan` |

## Out of scope

White-box techniques, because no source code goes in. Running the generated suites, because that belongs in the team's own CI.

## Known gaps

The pipeline has been run end to end with the stand-in model in `tools/mock-llm.mjs` only. Each real provider still needs one full run to tune the prompts against real replies.
