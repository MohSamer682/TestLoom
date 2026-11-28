# TestLoom

TestLoom turns an SRS or a set of user stories into test work a tester can sign off: requirements with their risk, review findings, test conditions and coverage items, manual test cases, a test plan, a test completion report, and a Selenium + Java (TestNG) or Cypress (TypeScript) project for the tests worth automating.

Each tester brings their own AI key (Anthropic, OpenAI, Gemini or any OpenAI-compatible server). The model only drafts. The ISTQB rules (CTFL v4.0 and CTAL-TAE v2.0) live in plain Java under `backend/src/main/java/io/testloom/core`, which rejects any draft that breaks a rule and computes every number itself: coverage, traceability, risk, automation suitability and exit criteria. [docs/istqb-audit.md](docs/istqb-audit.md) lists each rule and where it is enforced.

![Test cases screen](docs/screens/test-cases.png)

## Run it

```bash
cp .env.example .env    # set TESTLOOM_DB_PASSWORD and TESTLOOM_MASTER_KEY
docker compose up --build
```

Open http://localhost:8080, create an account, add an AI key under **AI keys**, then create a project and upload a document.

## Develop

You need Java 21, Maven 3.9, Node 22 and PostgreSQL 16.

```bash
cd backend && mvn spring-boot:run     # API on :8080
cd frontend && npm ci && npm run dev  # UI on :5173, proxies /api to :8080
```

The backend reads `TESTLOOM_DB_URL`, `TESTLOOM_DB_USER`, `TESTLOOM_DB_PASSWORD` and `TESTLOOM_MASTER_KEY` (32 random bytes, base64).

No AI key? Run `node tools/mock-llm.mjs`, start the backend with `TESTLOOM_ALLOW_PRIVATE_BASE_URLS=true`, and add a key with provider "OpenAI-compatible endpoint" and base URL `http://localhost:8799/v1`. The stand-in model answers every pipeline stage, so the whole flow runs offline.

## Test

```bash
cd backend && mvn clean verify
cd frontend && npm test && npm run build
```

Spring tests run against H2 in PostgreSQL mode. `python3 frontend/dev/check-contrast.py frontend/src/styles/tokens.css` checks every colour pair against WCAG AA.

## How a project flows

1. **Documents**: upload the test basis (PDF, DOCX, Markdown or text).
2. **Requirements**: fix what the analysis got wrong, set likelihood and impact, resolve review findings, approve.
3. **Test plan**: scope, risk register, approach, entry and exit criteria, built from the approved basis.
4. **Test cases**: conditions, coverage items and test cases grouped in suites; record each run.
5. **Coverage**: requirement and item coverage, traceability matrix, CSV and Excel export.
6. **Automation**: download a Selenium or Cypress project for the automation candidates.
7. **Test report**: results, coverage, each exit criterion met or not, and the residual risks.

## Where things live

| Path | What |
|---|---|
| `backend/src/main/java/io/testloom/core` | ISTQB rules, coverage maths, risk, plan and report models. No Spring. |
| `backend/src/main/java/io/testloom/pipeline` | The staged AI run: analyse, design, write, gap-fill, automate. |
| `backend/src/main/resources/scaffold` | Fixed Selenium and Cypress project templates. |
| `backend/src/main/resources/db/migration` | Flyway migrations. |
| `frontend/src` | React 19 + TypeScript UI. Colours come from `styles/tokens.css`. |
| `tools/mock-llm.mjs` | Stand-in model for offline runs. |

## Scope

White-box techniques are out of scope because no source code goes in. TestLoom generates the automated suites; your CI runs them.

## License

[MIT](LICENSE)
