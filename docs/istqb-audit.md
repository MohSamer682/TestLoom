# ISTQB audit of TestLoom

Date: 2026-11-28. Checked against ISTQB CTFL v4.0 (Foundation) and CTAL-TAE v2.0 (Test Automation Engineering).

## How TestLoom "knows" ISTQB

TestLoom does not depend on the AI model's memory of ISTQB to get correct results. The model drafts the content: requirements, conditions, test cases and scripts. The ISTQB rules live in plain Java under `backend/src/main/java/io/testloom/core`. That code rejects or flags any draft that breaks a rule, and it computes every number itself. This audit checks those rules. The prompts that tell the model what to draft are not written yet (plan tasks 4 to 7), so a live run against a real provider still has to be checked once they exist.

## Results

| Area | ISTQB reference | Before | Now |
|---|---|---|---|
| Test basis | CTFL 1.4.3, 5.1.1 | Documents and requirements were stored with a source reference. There was no list of the basis a plan was built on. | The test plan lists every document in the basis, and each requirement keeps its `sourceRef`. |
| Static testing (review) | CTFL 3.2 | Ambiguity, contradiction, omission, untestable and inconsistency findings. | Unchanged; correct. Open high-severity findings now count against the exit criteria. |
| Equivalence partitioning | CTFL 4.2.1 | Accepted a single partition, or invalid partitions only. | At least 2 partitions, including at least 1 valid partition. |
| Invalid partitions in one test | CTFL 4.2.1 | Not checked. One test could combine several invalid partitions, so one failure could hide another. | Rejected: each invalid partition of a condition gets its own test. |
| Boundary value analysis (2- and 3-value) | CTFL 4.2.2 | At least 2 or 3 boundary values. | Unchanged; correct. |
| Decision tables | CTFL 4.2.3 | At least 2 rules (columns); coverage counts columns. | Unchanged; correct. |
| State transition | CTFL 4.2.4 | All states, valid transitions (0-switch) and all transitions. | Unchanged; correct. |
| Experience-based techniques | CTFL 4.4 | Error guessing and checklist-based only. | Exploratory testing added, with test charters as coverage items. These always stay manual. |
| Collaboration-based (acceptance criteria) | CTFL 4.5 | Supported. | Unchanged; acceptance criteria also put Acceptance in the plan's test levels. |
| Test case quality | CTFL 4.1, 5.1 | Fields existed, but nothing checked them. | Each test must trace to a requirement and name only coverage items that exist, and every step needs an expected result. Positive tests cannot cover invalid items, and negative tests must cover at least one. |
| Risk-based testing | CTFL 5.2.1 | Priority was one value, HIGH/MEDIUM/LOW, with no reasoning behind it. | Risk level is computed from likelihood × impact (scored 1 to 9). |
| Test levels and test types | CTFL 2.2 | Not modelled. | System and Acceptance levels; functional, non-functional, black-box and regression types, all derived from the basis. |
| Test plan | CTFL 5.1.1 | Missing. | Generated in code with all ten sections: context, test basis, scope (in and out), objectives, risk register, approach (levels, types, techniques per requirement, automation), entry criteria, exit criteria, deliverables, environment and test data. |
| Entry and exit criteria | CTFL 5.1.3 | Missing. | Configurable exit criteria (default: 100% requirement coverage, 90% item coverage, every high-risk requirement tested, no open high findings, every high-priority test run and none failed). Each one is checked against the project's numbers. |
| Test reports | CTFL 5.3.2 | Coverage report only. | Test completion report: execution results (passed, failed, blocked, not run), coverage per technique, each exit criterion as met or not met, and residual risks named one by one. |
| Traceability | CTFL 1.4.4 | Requirement-to-test matrix, counted in code. | Unchanged; correct. |
| Automation suitability | CTAL-TAE v2.0 | The model alone decided which tests to automate. | Scored in code from how often the test runs, how stable the feature is, its risk, and data reuse. Tests that need human judgement stay manual, and the reasons are shown. |
| Test automation architecture | CTAL-TAE v2.0 | Layering checks: test scripts must not use Selenium locators or `cy.get`, page objects must extend `BasePage`, and no fixed sleeps or waits. | Also flagged: test scripts with no assertion, and URLs hard-coded instead of read from the environment config. |
| Automation approach | CTAL-TAE v2.0 | Implied by the templates. | Stated in the plan: structured and data-driven scripts, with page objects and flows in the business logic layer, core libraries underneath, config per environment, and CI reporting. |

## Tests

107 backend tests and 34 frontend tests pass (`mvn clean verify`, `npx vitest run`), and the frontend builds.

## End-to-end check (2026-11-28)

The full pipeline ran on PostgreSQL 16 against a stand-in model (`tools/mock-llm.mjs`). Analysis found 3 requirements and 1 review finding, with risk computed from likelihood and impact. Design produced 5 conditions and 14 coverage items, and writing produced 8 test cases. Coverage was 3 of 3 requirements and 14 of 14 items, and every exit criterion was checked. The generated Selenium project compiles (`mvn test-compile`) and the generated Cypress project type-checks (`tsc --noEmit`). The Docker image starts healthy with PostgreSQL in compose.

## Still to do

- **Real model run.** Every stage has been run with the stand-in model only. One run per provider (Anthropic, OpenAI, Gemini) with a real key is still needed to check the prompts against real replies. The rules reject any wrong draft, and the gap-fill pass gets another try.
- **Out of scope on purpose.** White-box techniques (no source code input) and running the generated suites. The plan states both as out of scope.
