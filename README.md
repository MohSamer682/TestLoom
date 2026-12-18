# TestLoom

[![CI](https://github.com/MohSamer682/TestLoom/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/MohSamer682/TestLoom/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

**The model drafts the tests. Plain Java decides if they are any good.**

Turning a requirements document into a proper test suite takes days. You review the spec, pull out the requirements, pick a technique for each one, write the cases, track coverage, and then write the plan and the report around all of it. AI models can draft most of that in minutes, but you can't trust their output: they skip boundaries, invent coverage, and miscount.

TestLoom splits the work. The model drafts, and code checks the draft. Every rule from the ISTQB Foundation syllabus (CTFL v4.0) and the Test Automation Engineering syllabus (CTAL-TAE v2.0) that TestLoom applies is written in Java. A draft that breaks one is rejected, and every coverage figure is counted from stored links, never estimated. You review and approve what's left.

**Status:** in progress. The full flow runs end to end against the stand-in model in `tools/mock-llm.mjs`. It hasn't had a complete run against a real provider yet, so expect prompt tuning.

![Test cases screen](docs/screens/test-cases.png)

## What a rejection looks like

Say the model writes one login test with a bad email and a bad password in it. If the test fails, you can't tell which one caused it. ISTQB says to test invalid partitions one at a time, so TestLoom sends the draft back:

```text
TC-001 combines invalid partitions CI-002, CI-003 of TC0-001; test each invalid partition on its own so one failure cannot mask another.
```

That message comes from [`TestCaseRules`](backend/src/main/java/io/testloom/core/design/TestCaseRules.java), a plain Java class with no Spring and no model call.

## What you get

From one SRS or a set of user stories:

- **Requirements** with risk scored from likelihood and impact, plus review findings on the document itself: ambiguities, contradictions, omissions.
- **Test conditions and coverage items** for each requirement, using the technique that fits. That can be equivalence partitioning, boundary values, decision tables, state transitions, acceptance criteria, checklists, error guessing or exploratory charters.
- **Manual test cases** grouped in suites, each traced to its requirement, with an expected result on every step.
- **A test plan** with scope, risk register, approach, and entry and exit criteria, built from the approved requirements.
- **A coverage report** and traceability matrix, exportable to CSV and Excel.
- **An automation project** in Selenium + Java (TestNG) or Cypress (TypeScript) for the tests worth automating. It uses a layered page-object structure and runs in CI.
- **A test completion report** that checks each exit criterion against your recorded results and names the risks still open.

[docs/istqb.md](docs/istqb.md) lists every rule, the syllabus section it comes from, and the class that enforces it.

## Bring your own model

Each tester adds their own key for Anthropic, OpenAI, Gemini or any OpenAI-compatible server, such as Ollama or OpenRouter. Keys are encrypted with AES-GCM, and only the last four characters are ever shown again.

## Run it

```bash
cp .env.example .env          # set TESTLOOM_DB_PASSWORD and TESTLOOM_MASTER_KEY
docker compose up --build
```

Open http://localhost:8080, create an account, and add a key under **AI keys**. Then create a project and upload a document.

Generate the master key with `openssl rand -base64 32` and keep it somewhere safe. If it changes, saved AI keys can no longer be read and have to be entered again.

## Develop

You'll need Java 21, Maven 3.9, Node 22 and PostgreSQL 16.

```bash
cd backend && mvn spring-boot:run      # API on :8080
cd frontend && npm ci && npm run dev   # UI on :5173, proxies /api to :8080
```

The backend reads `TESTLOOM_DB_URL`, `TESTLOOM_DB_USER`, `TESTLOOM_DB_PASSWORD` and `TESTLOOM_MASTER_KEY`.

No key yet? Run `node tools/mock-llm.mjs` and start the backend with `TESTLOOM_ALLOW_PRIVATE_BASE_URLS=true`. Then add a key with provider "OpenAI-compatible endpoint" and base URL `http://localhost:8799/v1`. The stand-in model answers every stage, so you can run the whole flow offline.

## Test

```bash
cd backend && mvn clean verify
cd frontend && npm test && npm run build
```

Backend tests run on H2 in PostgreSQL mode. If you change a colour, run `python3 frontend/dev/check-contrast.py frontend/src/styles/tokens.css`. Every text pair has to pass WCAG AA in light and dark.

## How it's built

| Part | Stack |
|---|---|
| Backend | Spring Boot 3.5, Java 21, PostgreSQL 16, Flyway |
| Frontend | React 19, TypeScript, Vite, TanStack Query |
| Packaging | Docker multi-stage image, Compose with PostgreSQL |

| Path | Holds |
|---|---|
| `backend/src/main/java/io/testloom/core` | ISTQB rules, coverage, risk, the plan and the report. No Spring. |
| `backend/src/main/java/io/testloom/pipeline` | The five-stage run: analyse, design, write, gap-fill, automate. |
| `backend/src/main/resources/scaffold` | Fixed Selenium and Cypress project templates. |
| `frontend/src` | The web app. Colours come from `styles/tokens.css`. |
| `tools/mock-llm.mjs` | Stand-in model for offline runs. |

## Scope

TestLoom covers black-box and experience-based techniques. White-box techniques need source code, which TestLoom doesn't take as input. It generates automated suites but doesn't run them; that's your CI's job.

## License

[MIT](LICENSE)
