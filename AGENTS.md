# DevAssess: instructions for coding agents

## Summary
DevAssess is a repository-based coding assessment platform. A candidate gets a real multi-file project and a ticket in a browser IDE (editor, terminals, live preview, AI tutor). The work runs in a Docker sandbox and is graded by hidden tests in a clean container. It also has timed sessions, contests, rankings, session replay and re-grading.
It is the **learning project** of one developer (Ankit), who wants to understand every piece and tests by hand. Everything runs on one laptop at no cost; AWS comes last (ADR-031).

## Tech stack
| Area | Used |
|---|---|
| Backend | Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1 (Gateway, Eureka, Config), Maven Wrapper 3.10.3 |
| Frontend | React 19.3, TypeScript 7.1 (strict), Vite 8.4, React Router 8, TanStack Query 5, Monaco 0.58, xterm 6; Node 26 |
| Data | PostgreSQL 18.7 (one database per service), MongoDB 8.2 (recordings), Valkey 9.2 (Redis API), Kafka 4.4, RustFS (S3 API) |
| Data access | Spring Data JPA in `challenge-service`; `JdbcClient` with SQL in the other PostgreSQL services; Flyway migrations |
| Auth | GitHub OAuth2 -> `identity-service` (Spring Authorization Server, JWT) -> gateway as BFF with a cookie session |
| AI tutor | Spring AI 2.1.1 with local Ollama, model `qwen3:4b-instruct` |
| Styling | one plain CSS file with variables: `frontend/src/styles.css` |
| Tests | JUnit, AssertJ, Testcontainers; Vitest 5, Testing Library, jsdom |
| CI / deployment | local Jenkins (`Jenkinsfile`); no deployment yet, AWS is only designed |

## Folder structure
| Path | Content |
|---|---|
| `platform/` | shared libraries: `web-starter` (security, errors, cursors), `event-schemas`, `kafka-starter`, `outbox-starter`, `test-support`, `platform-bom` (versions Boot does not manage) |
| `services/` | 14 Spring Boot services, see `docs/PROJECT_CONTEXT.md` |
| `daemons/` | `sandbox-node-agent` (runs sandboxes), `grader-worker` (grades) |
| `grading/` | `challenge-model`, `grading-engine`, `challenge-cli` |
| `stacks/` | Docker images for candidates: Java Spring, Python Django, Node Express, black-box runner |
| `frontend/src/` | one folder per feature: `ide`, `catalog`, `session`, `results`, `contests`, `review`, `tutor`, `admin`, `notifications`, `auth`, `api`, `components` |
| `dev/` | local infrastructure (`compose.yml`), scripts, example challenges, `README.md` |
| `docs/design/` | the full design: `README.md`, `01` to `10`; decisions (ADRs) in `10_decisions.md` |
| `docs/PROGRESS.md`, `docs/log.md` | status of each step; learning log |

Java package: `dev.devassess.<service>`, usually with `api` (controllers), `app` (use cases), `domain` (records, enums, rules), `infra` (`persistence`, `messaging`, `clients`, `redis`), `config`.

## Commands
Run from the project root in Ubuntu (WSL2). Always `./mvnw`: the `mvn` on the PATH is a Windows copy.

| Task | Command |
|---|---|
| Install frontend | `cd frontend && npm ci` |
| Local values, first time only | `cp -n dev/.env.example dev/.env`, then the developer fills it in |
| Start infrastructure | `docker compose -f dev/compose.yml up -d --wait` |
| Build and test the backend | `./mvnw verify` (needs Docker, takes minutes) |
| One module | `./mvnw -pl services/NAME -am verify` |
| One test class | `./mvnw -pl services/NAME -am -Dtest=NoSuchTest -Dit.test=NameIT -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false verify` |
| Start, stop, check services | `dev/services.sh start`, `stop`, `status` (JARs must be built first) |
| Optional services | `dev/services.sh start contests`, `review` or `tutor` |
| Web page | `cd frontend && npm run dev`, then http://localhost:5173 |
| Frontend tests / types / build | `cd frontend && npm test`, `npm run typecheck`, `npm run build` |
| Lint | none configured; the strict TypeScript compiler is the check |
| DB migrate | no command: Flyway runs when a service starts |
| DB seed | example catalog rows: `R__example_challenges.sql` in `challenge-service`; real challenges: `dev/challenge.sh images`, then `dev/challenge.sh publish all` |
| Make a user administrator | `dev/make-admin.sh`, then `dev/make-admin.sh USER_ID` |

## Conventions in the code
**Java**
- Records for data, constructor injection, package-private classes where possible, 4 spaces.
- Names: `XController`, `XService`, `XStore` (SQL), `XClient` (`@HttpExchange` interface). Unit tests `*Test`, integration tests `*IT` with real containers.
- Changes of state are **guarded SQL updates** (`UPDATE ... WHERE status = ...`, then check the row count), not read-then-write.
- Events: records `NameV1` in `event-schemas`, each with a JSON Schema in `resources/schemas`; `EventContractTest` compares them. Publish through `Outbox.add` inside the transaction. Consumers must tolerate duplicates (`ProcessedEvents`).
- Comments and Javadoc are short, in simple English, and say **why**.

**API**
- Public paths `/api/v1/...`; actions as `:verb`, for example `/sessions/{id}:end`. Between services: `/internal/v1/...` with a scope per caller; the gateway never routes them.
- Every new public path also needs a route in `services/edge-gateway/src/main/resources/application.yml`. Order matters.
- Errors: throw `ApiException(status, CODE, title, detail)`. Answers are Problem Details (RFC 9457) with a `code`.
- Validation: Jakarta annotations and `@Valid`; checks that need data go into the service class.
- Lists use cursors. Repeatable POSTs use the header `Idempotency-Key`.
- Somebody else's object gives 404, not 403.

**Frontend**
- Function components and hooks. Server state in TanStack Query, local state in `useState`; no global store library.
- Each feature has an `api.ts` that uses `getJson`, `postJson` and `request` from `src/api/http.ts` (adds the CSRF header, throws `ApiError`). Show errors with `ErrorBox`.
- Components `PascalCase.tsx`, helpers `camelCase.ts`, tests `name.test.tsx` next to the code. 2 spaces, single quotes. Tests find elements by role and label.

## Rules
1. **Never run `git commit`, `git push`, or anything that rewrites history.** The developer commits. Suggest a commit message instead.
2. Before saying "done", run the backend tests of the changed modules (all of them if `platform/` changed), and `npm run typecheck` and `npm test` for the frontend. Report failures honestly.
3. Never edit an applied Flyway migration. Add the next `V<n>__name.sql`.
4. No secrets in the repository and never ask for one in the chat. Values live in `dev/.env` (ignored by Git); new names go into `dev/.env.example`.
5. Ask before destructive commands (Docker volumes, `docker system prune`, dropping data), before large refactors, and before large downloads. Do not spend money.
6. **Follow the design.** If it is wrong or unclear, stop, say so, and propose an ADR. If names, ports, topics or APIs change, update `docs/design/` too.
7. Follow existing patterns. Use the versions Spring Boot manages. Check the latest stable version before adding a dependency, and never guess an API.
8. Work in batches: say the plan and wait for one OK; build with tests; give a manual test script (exact commands, what to see, at least one failure case); then stop and wait. After "it works", update `docs/PROGRESS.md` and `docs/log.md`.
9. Stay inside the batch. Ideas go under "Later" in `docs/PROGRESS.md`.
10. The developer is new to terminals and knows C++: say which terminal, give small numbered steps, write simple English, explain new concepts briefly.
11. The laptop has about 10 GB of memory for WSL2. Stop only processes that you started.

See @docs/PROJECT_CONTEXT.md for architecture and @docs/HANDOFF.md for current status.
