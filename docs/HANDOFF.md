# Handoff: current status

Written 2026-12-21. Branch `main`, commit `6e00913` (uncommitted edits: Batch 5C doc updates + Batch 6A gateway hardening & security). Update this file at the end of each work session.

## In one sentence
Phases 0, 1, 2, 4 and 5 (including batch 5C, the AI tutor with real local Ollama) are done. **Batch 6A (gateway hardening, refresh-token reuse revocation, audit logs, `security.txt`) is built and passes automated tests — waiting for manual test before Batch 6B.**

## Built and working
"By hand" means that the developer tested it and confirmed it.

| Part | State |
|---|---|
| Sign-in with GitHub, catalog, browser IDE, terminals, visible tests | by hand |
| Submit, hidden tests, results, recovery after a killed grader | by hand |
| Python Django and Node Express stacks | automated tests; a run by hand is not recorded in `log.md` |
| Preview, API tester, changes, one tab per session | by hand |
| Suspend and resume, operations page, loss of a host | only automated tests and a live run by Claude in a separate copy |
| Contests, ranking, bell, emails (5A) | by hand |
| Recording, replay, re-grading of one submission, audit log (5B) | by hand |
| "Grade all again", similar code in a contest, new ranking after a re-grade | automated tests; "Grade all again" also in a browser run by Claude |
| AI tutor with real Ollama `qwen3:4b-instruct` (5C) | by hand |

**Last automated results (2026-12-21):**
- `./mvnw verify`: `BUILD SUCCESS`, 360 tests, 0 failures, 0 errors, 0 skipped (14m 53s across all 30 modules).
- Frontend (unchanged since 2026-12-20): 97 tests, type check and production build passed on 2026-12-20.
- `dev/services.sh start`, `dev/services.sh start tutor`, `dev/services.sh status`, `dev/services.sh stop`: all 13 services (12 core + `ai-assistant-service` on 8087) became `healthy` and stopped cleanly. `AI_ASSISTANT_CLIENT_SECRET` was added to `dev/.env`.

## Batch 5C summary (done 2026-12-21)
- `zstd`, Ollama `0.40.25`, and `qwen3:4b-instruct` are installed via `dev/ollama.sh install`. `AI_ASSISTANT_CLIENT_SECRET` is in `dev/.env`.
- All published challenges in PostgreSQL match `aiPolicy` in `dev/challenges/` (`todo-api-validation` & `library-loans`: `HINTS`; `orders-n-plus-one` & `rate-limiter`: `CONCEPTS`; `ticket-booking-race`: `OFF`).
- Real-model measurements (RTX 3050 4 GB VRAM): `2.8 GB` at `CONTEXT 4096` (`15% CPU / 85% GPU`), `2.9 GB` at `CONTEXT 8192` (`19% CPU / 81% GPU`), warm output **19–21 tokens/s** (1–8s per answer in the browser).
- Verified by hand in the browser: `HINTS` read `TodoController.java` (line 35, `NewTodo` / `create`); jailbreak refused in 1s; `CONCEPTS` gave a 3-line conceptual example without reading files; **Stop** saved a partial answer (`(The answer stopped here.)`) and the follow-up worked cleanly 8s later; `OFF` (`ticket-booking-race`) hid the Tutor; stopping Ollama showed an error without spending a question.
- Small-model quirks seen in CLI probes (not blocking): misspelled `devassess` as `dev-essess` once on a `listFiles`-only reply; guessed `createTodo` instead of `create` once when refusing without reading; minor factual slips on a general Java `record` question.
- Not checked by hand yet: the tutor chat inside a review page, and `CodeLimiter(5)` cutting real-model output (the model refused the jailbreak on its own).

## Batch 6A in progress (built & automated tests green, 2026-12-21)
- **Gateway (`edge-gateway`):**
  - Added `spring-cloud-starter-circuitbreaker-reactor-resilience4j` (5.1.0 / Resilience4j 2.4.0) and `spring-boot-starter-data-redis-reactive` (4.2.1).
  - Per-route circuit breakers (`GatewayResilienceConfig`, `FallbackController`), preserving `401` (`OAuth2AuthorizationException`) and `504` (`GATEWAY_TIMEOUT`) and returning `503` Problem Details on failures/open circuits. TimeLimiter stays above response timeout (12s default, 95s submissions, 1h streaming).
  - Valkey-backed `RedisRateLimiter` per user (`general` 20/s burst 40, `POST .../submissions` 6/min, `POST .../assistant/messages` 10/min, `POST .../activity:batch` 1 per 2s) + per-IP sign-in limiter (`rl:signin:<ip>`, 30/min, fails open if Valkey blips).
- **Identity (`identity-service`):**
  - Added `V5__refresh_token_history.sql` (SHA-256 hashes of rotated refresh tokens, never raw tokens) + `TheftDetectingAuthorizationService` (deletes the whole authorization row when an old refresh token is replayed, revoking the active token chain and emitting one `REFRESH_TOKEN_REUSED` audit row).
  - `ExpiredSignInCleanup` now also removes orphaned rows from `oauth2_refresh_token_history`.
  - Direct `AuditStore` entries for `SIGN_IN`, `SIGN_IN_FAILED` (anonymous zero UUID), and `REFRESH_TOKEN_REUSED`.
- **Audit events (`assessment-service`, `workspace-service`):**
  - Added `auditEvents()` Kafka topic bean (`platform.audit.v1`) to both `TopicConfig` and `WorkspaceConfig`.
  - `ContestService` emits `CONTEST_CREATED` and `CONTEST_CANCELLED`; `ContinuationService.kill` emits `SANDBOX_KILLED` with the admin's user id.
- **Security metadata:** added `frontend/public/.well-known/security.txt`.
- **Automated results (2026-12-21):**
  - `identity-service`: 15/15 passed (`SignInFlowIT`, `AuditIT`).
  - `assessment-service`: `BUILD SUCCESS`.
  - `workspace-service`: `BUILD SUCCESS`.
  - `edge-gateway`: 18/18 passed (`EdgeGatewayIT`, including circuit breaker opening and 6/min submission rate limit).
  - Frontend: `typecheck` + 97/97 tests passed.
- **Deferred from 6A (documented honestly):**
  - `auth_time` recent sign-in enforcement for admin actions (skipped so existing synthetic-JWT tests across services do not break).
  - `challenge-service` publish audit (it has no outbox/Kafka yet).
  - `RedisRateLimiter` returns empty-body `429` (the sign-in IP limiter returns `429` Problem Details).

## Next steps, in order
1. Developer runs the Batch 6A manual test script and confirms ("it works").
2. Update `PROGRESS.md` and `log.md`, then suggest a commit message.
3. Proceed to **Batch 6B** (local observability, `/actuator/prometheus`, domain metrics, optional `dev/compose.observability.yml`, SLO rules, dashboards, runbooks, `tools/dlt-replay`), **Batch 6C** (privacy export/deletion/retention), and **Batch 6D** (escape suite, SBOM/gitleaks, load/chaos tests, backup drill).

## Open questions
- Which local batch of Phases 3 and 6 comes next (Option A, B, or C)?
- Optional later polish on 5C: adjust `Policy.java` if small-model path typos or guessing method names becomes annoying.
- If `qwen3:4b-instruct` ever feels too weak: which other free local model? (Paid models are against "spend no money".)

## How to verify that the project works
Run in the Ubuntu terminal from `~/code/DevAssess`. On 2026-12-21, no service and no container was running.

| Step | Command | Expected |
|---|---|---|
| 1 | `docker compose -f dev/compose.yml up -d --wait` | six containers, all healthy or running |
| 2 | `./mvnw verify` | `BUILD SUCCESS`, no failed tests |
| 3 | `cd frontend && npm ci && npm test && npm run build && cd ..` | 97 tests pass, the build succeeds |
| 4 | `dev/services.sh start` | "is ready on port ..." for 12 services; can take over a minute |
| 5 | `dev/services.sh status` | every line says `healthy` |
| 6 | second terminal: `cd ~/code/DevAssess/frontend && npm run dev` | Vite shows http://localhost:5173 |
| 7 | open http://localhost:5173 and sign in with GitHub | the catalog |
| 8 | open **Reject invalid todo items**, **Start practice**, **Run tests**, **Submit** | the editor opens, tests run, a score appears under **Results** |

If a challenge does not start, publish it first: `dev/challenge.sh images`, then `dev/challenge.sh publish all`.
Stop with `dev/services.sh stop`, then `docker compose -f dev/compose.yml down`. This keeps the PostgreSQL, MongoDB and S3 data. Do not add `-v`: it deletes the data.
