# Adding a New Challenge (Problem) to DevAssess

This guide walks through creating, validating, testing, and publishing a new repository-based coding problem in **DevAssess**.

A challenge is a self-contained folder inside `dev/challenges/<slug>/`. There are **5 existing examples** you can copy as a starting template:

| Slug | Stack | Grading mode | `aiPolicy` | Good template for |
|---|---|---|---|---|
| `todo-api-validation` | `java-spring-maven@1` | `IN_PROCESS` | `HINTS` | Java REST + JUnit hidden tests |
| `orders-n-plus-one` | `java-spring-maven@1` | `IN_PROCESS` | `CONCEPTS` | Java performance / JPA tests |
| `library-loans` | `python-django@1` | `IN_PROCESS` | `HINTS` | Python Django + pytest |
| `ticket-booking-race` | `java-spring-maven@1` | `BLACK_BOX` | `OFF` | Java app tested over HTTP |
| `rate-limiter` | `node-express@1` | `BLACK_BOX` | `CONCEPTS` | Node Express tested over HTTP |

---

## 1. Choose the grading mode

1. **`IN_PROCESS`:** Hidden test files are overlaid onto the candidate's project and executed inside the build (`mvn test` / `pytest`). Best for Java and Python unit/integration problems.
2. **`BLACK_BOX`:** The candidate's app is started in one clean container and a separate test runner (`blackbox-junit@1`) sends real HTTP requests to it. Best for language-agnostic APIs, concurrency races, or Node Express apps.

---

## 2. Folder layout

Every challenge lives at `dev/challenges/<slug>/` where `<slug>` uses lowercase letters, digits, and hyphens (e.g., `my-new-problem`).

### Layout for `IN_PROCESS` (example: Java or Python)
```text
dev/challenges/my-new-problem/
├── challenge.config.json
├── ticket.md
└── stacks/
    └── java/                 # or python/
        ├── starter/          # what the candidate receives (must build!)
        ├── reference/        # a full passing solution (must score 100%)
        └── hidden/           # secret grading tests + canary test
```

### Layout for `BLACK_BOX` (example: Node Express or Java)
```text
dev/challenges/my-new-problem/
├── challenge.config.json
├── ticket.md
├── blackbox/                 # JUnit HTTP tests + IntegrityCanaryTest.java
│   ├── IntegrityCanaryTest.java
│   └── MyApiTest.java
└── stacks/
    └── node/                 # or java/ or python/
        ├── starter/          # runnable app with a /health endpoint
        └── reference/        # runnable passing solution
```

---

## 3. Write `ticket.md`

`ticket.md` is the task description shown inside the browser IDE. Keep it clear and concrete:
- **What is broken or missing** (short story/context).
- **Exact requirements** (endpoints, status codes, edge cases, input limits).
- **Good to know:** which file to start in, how to run visible tests, and a reminder that the sandbox has no internet access.

---

## 4. Write `challenge.config.json`

### Top-level fields
| Field | Meaning |
|---|---|
| `schemaVersion` | Always `1` |
| `slug` | Must match the folder name (`a-z`, `0-9`, `-`) |
| `title` | Human title shown in the catalog |
| `difficulty` | `EASY`, `MEDIUM`, or `HARD` |
| `tags` | Short lowercase labels (e.g., `["rest", "validation"]`) |
| `timeLimitMinutes` | Clock limit for **timed** sessions |
| `aiPolicy` | `OFF`, `CONCEPTS`, `HINTS`, or `FULL` (`FULL` downgrades to `HINTS` outside practice, and `HINTS` downgrades to `CONCEPTS` in assessments) |

### Stack configuration (`stacks.<profile>`)
Supported local stack profiles:
- `java-spring-maven@1`
- `python-django@1`
- `node-express@1`

| Field | Meaning |
|---|---|
| `starterDir` | Path to starter code relative to the challenge folder |
| `referenceDir` | Path to the reference solution |
| `editable` | Glob allowlist of files copied from a candidate's submission into the clean room (e.g., `["src/main/**"]` or `["library/**"]`). Any edit outside this list is **ignored** during grading! |
| `deny` | Extra glob patterns blocked even inside `editable` (e.g., `**/META-INF/services/**`, `**/conftest.py`, `src/server.js`) |
| `grading.mode` | `IN_PROCESS` or `BLACK_BOX` |
| `grading.hiddenTestsDir` | *(IN_PROCESS only)* Path to hidden tests |
| `grading.buildCommand` | Compile or syntax check run first |
| `grading.testCommand` | *(IN_PROCESS only)* Test command writing JUnit XML reports |
| `grading.reports` | *(IN_PROCESS only)* Folder containing XML test reports (e.g., `target/surefire-reports` or `.rj/reports`) |
| `grading.startCommand` | *(BLACK_BOX only)* Command starting the HTTP app (use `exec`, e.g., `exec node src/server.js`) |
| `grading.timeoutSeconds` | Max time allowed for grading |

### Black-box block *(only when `mode` is `BLACK_BOX`)*
```json
"blackBox": {
  "suiteDir": "blackbox",
  "runnerProfile": "blackbox-junit@1",
  "app": {
    "port": 8080,
    "healthPath": "/health",
    "startTimeoutSeconds": 30
  }
}
```

### Scoring & validation
- `scoring.categories`: category weights summing to `100` (e.g., `{"validation": 80, "regression": 20}`).
- `scoring.rules`: maps test IDs (patterns like `TodoApiTest#acceptsAValidTodo` or `*`) to a category and `weight`.
- `scoring.canaries`: patterns for **integrity canary tests** (e.g., `["IntegrityCanaryTest#*"]` or `["test_canary#*"]`). A canary verifies the test runner wasn't sabotaged (it is intentionally written to detect tampering and is excluded from the normal score).
- `scoring.displayNames`: friendly descriptions shown to candidates in the **Results** tab (without leaking hidden test code or error output!).
- `validation`:
  - `referenceRuns`: how many times the reference solution must pass (usually `5`, catches flaky tests!).
  - `maxGradingSeconds`: max allowed grading duration.
  - `starterMaxScorePercent`: max score the starter code is allowed to get (usually `30`, proving the task isn't already solved!).

---

## 5. Rules for starter, reference, hidden, and canary files

1. **Starter code (`starter/`):**
   - Must **compile cleanly** and include visible tests so candidates can run them immediately.
   - Some visible tests should fail until solved.
   - Its total hidden-test score must be **<= `starterMaxScorePercent`** (e.g., `<= 30%`).
2. **Reference solution (`reference/`):**
   - Must score **100%** on **every** run (`referenceRuns` times in a row).
   - Keep it realistic and free of flaky timing assumptions (especially for concurrency tests).
3. **Hidden tests (`hidden/` or `blackbox/`):**
   - Cover every requirement and edge case from `ticket.md`, plus regression tests proving existing behavior wasn't broken.
   - Do **not** include secrets or rely on internet access (grading containers run with `--network none`).
4. **Canary test:**
   - Copy `IntegrityCanaryTest.java` (or `test_canary.py` for Python) from an existing challenge of the same stack and match its pattern in `scoring.canaries`.

---

## 6. Validate, test-grade, and publish

All commands run from `~/code/DevAssess` in **Ubuntu Terminal 1**.

### Step 1 — Ensure JARs and stack images exist
```bash
./mvnw -DskipTests package
dev/challenge.sh images
```
*(You only need `dev/challenge.sh images` if the stack images aren't built yet or you edited `stacks/`.)*

### Step 2 — Validate the challenge (no running services needed, only Docker!)
```bash
dev/challenge.sh validate my-new-problem
```
What this checks automatically:
- Manifest JSON matches the schema and all referenced folders/files exist.
- **Starter** compiles and scores **<= `starterMaxScorePercent`**.
- **Reference solution** scores **100%** across all `referenceRuns` (default `5`).
- Canary and expected-test checks behave properly.

*(Cached results live in `dev/.build/`, so unchanged challenges validate quickly.)*

### Step 3 — Test-grade any local folder (optional)
```bash
dev/challenge.sh grade my-new-problem /path/to/some-solution-folder
```
Runs the clean-room grader just like a real submission and prints the score breakdown.

### Step 4 — Publish into the running platform
Make sure Docker infrastructure and core services are running first (`docker compose -f dev/compose.yml up -d --wait` and `dev/services.sh start`), then:
```bash
dev/challenge.sh publish my-new-problem
```
What this does:
1. Validates the challenge (if not already cached).
2. Uploads starter and hidden-test archives to S3 (RustFS).
3. Registers the challenge version in `challenge-service` and publishes it to the catalog.
4. It appears immediately at **<http://localhost:5173>**!

> **Note on memory:** `grader-worker` and `dev/challenge.sh` share the `rj.grader=true` Docker label and each uses up to 2 GB. Do not restart `grader-worker` while `validate`, `grade`, or `publish` is running.

---

## 7. Updating hidden tests later (re-grading)

If you fix a bug in a hidden test of an already-published challenge:
1. Edit the hidden test files inside `dev/challenges/<slug>/`.
2. Re-run:
   ```bash
   dev/challenge.sh publish <slug>
   ```
   A new **grader revision** is published while keeping the starter untouched.
3. Open **Administration → Regrades** (as an `ADMIN`) to re-grade one submission or all submissions against the new revision. Old results remain in history and every re-grade creates an audit entry.

---

## 8. Common validation errors

| Error | Likely fix |
|---|---|
| `starter scored X%, above starterMaxScorePercent` | Your starter already passes too many hidden tests — add tests for missing requirements or lower the weight of regression tests |
| `reference failed` or flaky across 5 runs | Check timing/sleeps, port conflicts, or race conditions in the reference solution or hidden tests |
| `expected test missing` / `canary` failure | Verify `scoring.rules` and `scoring.canaries` match the exact JUnit/pytest test IDs (`ClassName#methodName` or `file#test_name`) |
| `CHALLENGE_CLI_SECRET is missing in dev/.env` | Run `dev/services.sh secrets` (or `dev/services.sh start`) |
| `challenge-cli.jar is missing` | Run `./mvnw -DskipTests package` first |
