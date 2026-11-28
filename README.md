# TestLoom

TestLoom reads an SRS or a set of user stories and produces the test work around it: requirements with their risk, review findings, test conditions, manual test cases, a test plan, a completion report, and a Selenium or Cypress project for the tests worth automating.

You plug in your own AI key: Anthropic, OpenAI, Gemini or any OpenAI-compatible server. The model writes drafts and you approve them. The ISTQB rules are checked in plain Java, so a draft that breaks one is rejected, and every coverage figure is counted from stored links rather than taken from the model. [docs/istqb.md](docs/istqb.md) lists each rule and the class that enforces it.

![Test cases screen](docs/screens/test-cases.png)

## Run it

```bash
cp .env.example .env          # set TESTLOOM_DB_PASSWORD and TESTLOOM_MASTER_KEY
docker compose up --build
```

Open http://localhost:8080, create an account, and add a key under **AI keys**. Then create a project and upload a document.

Generate the master key with `openssl rand -base64 32` and keep it. If it changes, saved AI keys can't be decrypted and have to be entered again.

## Develop

You need Java 21, Maven 3.9, Node 22 and PostgreSQL 16.

```bash
cd backend && mvn spring-boot:run      # API on :8080
cd frontend && npm ci && npm run dev   # UI on :5173, proxies /api to :8080
```

The backend reads `TESTLOOM_DB_URL`, `TESTLOOM_DB_USER`, `TESTLOOM_DB_PASSWORD` and `TESTLOOM_MASTER_KEY`.

To work without an AI key, run `node tools/mock-llm.mjs` and start the backend with `TESTLOOM_ALLOW_PRIVATE_BASE_URLS=true`. Then add a key with provider "OpenAI-compatible endpoint" and base URL `http://localhost:8799/v1`. It answers every pipeline stage.

## Test

```bash
cd backend && mvn clean verify
cd frontend && npm test && npm run build
```

Backend tests run on H2 in PostgreSQL mode. After changing a colour, run `python3 frontend/dev/check-contrast.py frontend/src/styles/tokens.css`.

## Using it

1. **Documents.** Upload the test basis as PDF, DOCX, Markdown or text.
2. **Requirements.** Correct what the analysis got wrong, set likelihood and impact, resolve review findings, and approve.
3. **Test plan.** Built from the approved requirements.
4. **Test cases.** Review the conditions, coverage items and test cases, and record each run's result.
5. **Coverage.** Requirement and item coverage, the traceability matrix, and CSV or Excel export.
6. **Automation.** Download a Selenium + Java (TestNG) or Cypress (TypeScript) project for the automation candidates.
7. **Test report.** Results, coverage, each exit criterion, and the risks still open.

## Code layout

| Path | Holds |
|---|---|
| `backend/.../core` | ISTQB rules, coverage, risk, the plan and the report. No Spring. |
| `backend/.../pipeline` | The five-stage run: analyse, design, write, gap-fill, automate. |
| `backend/src/main/resources/scaffold` | Fixed Selenium and Cypress project templates. |
| `backend/src/main/resources/db/migration` | Flyway migrations. |
| `frontend/src` | React 19 + TypeScript. Colours come from `styles/tokens.css`. |
| `tools/mock-llm.mjs` | Stand-in model for offline runs. |

`backend/...` is `backend/src/main/java/io/testloom`.

## Not covered

White-box techniques, since no source code goes in. TestLoom also doesn't run the suites it generates; your CI does.

## License

[MIT](LICENSE)
