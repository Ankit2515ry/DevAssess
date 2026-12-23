# Handoff: current status

Written 2026-12-23. Branch `main`, commit `159aee2` (uncommitted: Batch 6E, local performance evaluation, done and tested by hand). Update this file at the end of each work session.

## In one sentence
**All local work in Phases 0, 1, 2, 4, 5, and local parts of Phases 3 & 6 (Batches 6A–6D) are complete and verified by hand.** Batch 6E (local performance evaluation, `docs/performance/`) is done too. Only AWS/server deployment remains, plus the gateway fixes 6E found (ADR-031, `PROGRESS.md` Later).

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
| Gateway circuit breakers, rate limits, refresh-token reuse revocation, audit logs, `security.txt` (6A) | by hand (`723a5e7`) |
| Local observability, Prometheus/SLO buckets, domain metrics, Grafana dashboard, alerts, runbooks, `dlt-replay.sh` (6B) | by hand |
| Privacy page, data export, account deletion event & consumers, retention cleanup (6C) | by hand (export/401); delete via IT |
| Escape suite, backup drill, security scan, CycloneDX SBOM profile, load smoke test, CI stage (6D) | by hand (`1c28305`) |
| Performance evaluation: `load-tests/` scripts, report with measured numbers in `docs/performance/` (6E) | by hand |

**Last automated results (2026-12-23, batch 6E step P1.1):**
- `./mvnw verify`: `BUILD SUCCESS`, 365 tests (164 unit, 201 integration), 0 failures, 0 errors, 0 skipped (14.2 min across all 30 modules).
- Frontend: 98 tests and the production build passed.
- `dev/services.sh start`, `dev/services.sh start tutor`, `dev/services.sh status`, `dev/services.sh stop`: all 13 services (12 core + `ai-assistant-service` on 8087) became `healthy` and stopped cleanly. `AI_ASSISTANT_CLIENT_SECRET` was added to `dev/.env`.

## Batch 5C summary (done 2026-12-21)
- `zstd`, Ollama `0.40.25`, and `qwen3:4b-instruct` are installed via `dev/ollama.sh install`. `AI_ASSISTANT_CLIENT_SECRET` is in `dev/.env`.
- All published challenges in PostgreSQL match `aiPolicy` in `dev/challenges/` (`todo-api-validation` & `library-loans`: `HINTS`; `orders-n-plus-one` & `rate-limiter`: `CONCEPTS`; `ticket-booking-race`: `OFF`).
- Real-model measurements (RTX 3050 4 GB VRAM): `2.8 GB` at `CONTEXT 4096` (`15% CPU / 85% GPU`), `2.9 GB` at `CONTEXT 8192` (`19% CPU / 81% GPU`), warm output **19–21 tokens/s** (1–8s per answer in the browser).
- Verified by hand in the browser: `HINTS` read `TodoController.java` (line 35, `NewTodo` / `create`); jailbreak refused in 1s; `CONCEPTS` gave a 3-line conceptual example without reading files; **Stop** saved a partial answer (`(The answer stopped here.)`) and the follow-up worked cleanly 8s later; `OFF` (`ticket-booking-race`) hid the Tutor; stopping Ollama showed an error without spending a question.
- Small-model quirks seen in CLI probes (not blocking): misspelled `devassess` as `dev-essess` once on a `listFiles`-only reply; guessed `createTodo` instead of `create` once when refusing without reading; minor factual slips on a general Java `record` question.
- Not checked by hand yet: the tutor chat inside a review page, and `CodeLimiter(5)` cutting real-model output (the model refused the jailbreak on its own).

## Batch 6A summary (done 2026-12-21, commit `723a5e7`)
- Built and verified by hand: per-route circuit breakers & Valkey rate limits in `edge-gateway`, `V5__refresh_token_history.sql` (SHA-256) + chain revocation in `identity-service`, audit events (`SIGN_IN`, `SIGN_IN_FAILED`, `REFRESH_TOKEN_REUSED`, `CONTEST_CREATED`, `CONTEST_CANCELLED`, `SANDBOX_KILLED`), and `frontend/public/.well-known/security.txt`.
- Deferred: `auth_time` enforcement on admin endpoints (to avoid breaking synthetic JWT tests) and `challenge-service` publish audit (no outbox/Kafka yet). `RedisRateLimiter` returns empty-body `429`.

## Batch 6B summary (done 2026-12-21)
- Built and verified by hand: `/actuator/prometheus` + SLO buckets (`100ms,200ms,400ms,1s,2s`), domain metrics (`rj_outbox_*`, `rj_sessions_active`, `rj_warm_pool_available`, `rj_node_reserved_ratio`, `rj_grading_queued`, `rj_saga_stuck`, `rj_grading_integrity_failures_total`, `rj_submission_e2e_seconds`, `rj_ai_requests_total`), optional `dev/compose.observability.yml` (Prometheus `v3.17.0`, Alertmanager `v0.35.1`, Loki `3.7.11`, Tempo `3.1.2`, Grafana `13.3.3` with `mem_limit: 384m`), `alerts.yml`, **DevAssess Overview** dashboard, 8 runbooks in `docs/runbooks/`, and `tools/dlt-replay.sh`.
- Kept `spring.kafka.template.observation-enabled` off so `OutboxRelay` keeps the saved `traceparent` header.
- Automated: 19/30 Maven modules passed `verify` (7m 19s); unchanged services rebuilt with `./mvnw -DskipTests package`.

## Batch 6C summary (done 2026-12-21)
- Built and verified: `UserDeletionRequestedV1` + JSON Schema, `GET /api/v1/me/export` & `DELETE /api/v1/me` in `identity-service` + gateway route, deletion/anonymization consumers in `leaderboard-service`, `notification-service` (+ 90-day read cleanup), and `ai-assistant-service`, and `/privacy` React page (`privacy.test.tsx`).
- Verified by hand: `devassess-data.json` download, `DATA_EXPORTED` in `audit_log`, unauthenticated `GET /api/v1/me/export` -> `401` Problem Details with `traceId`. Permanent deletion verified in `SignInFlowIT`.
- Automated: 14/14 Maven modules `BUILD SUCCESS` (4m 20s); frontend `typecheck`, 98/98 tests, and `vite build` passed.

## Batch 6D summary (done 2026-12-21)
- Confirmed by hand: `scripts/escape-suite.sh` **11/11 passed** (failure case against `:9999` caught 5/5 failures), `dev/backup-drill.sh` **5/5 core DBs passed** in 37s, `dev/security-scan.sh` **0 vulnerabilities** and clean secret regex check, `load-tests/smoke-load.py` **179.7 req/s** (`p50=22.9ms`, `p95=298.1ms`), and `-Psbom` (`cyclonedx-maven-plugin:2.9.3`) generated `target/classes/META-INF/sbom/application.cdx.json` (192 components).

## Batch 6E summary (done 2026-12-23)
- Measured on this laptop (`docs/performance/README.md`): 500 req/s through the gateway for 3 × 2 min at p95 36 ms, ceiling about 600 req/s; a cold sandbox usable in under 1 s; keystroke echo 2.5 ms; a submission graded in 13 s; tutor first text 0.6 s at 19 tokens/s.
- Found: one Valkey client thread limits edge-gateway; above its ceiling the gateway runs out of heap and stops answering; a default Resilience4j bulkhead (25 calls per route) inside every gateway circuit breaker opens routes for 10 s. Details and fix ideas under Later in `PROGRESS.md`.
- Confirmed by hand: 29/29 unit tests of `load-tests/`, bulkhead limit 25.0 in the gateway's metrics, the capacity script's refusal with the normal limit, 200 terminal round trips (echo p50 2.25 ms).

## Next steps, in order
1. Commit Batch 6E. Then decide on the gateway fixes it found: an ADR for the bulkhead first (design 02 §7.3).
2. Optional before cloud: run a full 30-module `./mvnw verify` and/or test remaining manual gaps noted above (Python/Node stacks in browser, review page chat with `ADMIN`, operations page/host-loss).
3. Optional **local-only** pre-production security items tracked in [PROGRESS.md](PROGRESS.md) (no AWS needed; see [06_security.md §7–§8](design/06_security.md)):
   - CSP report-only / final header config (Monaco `blob:` workers + inline styles), HSTS & `frame-ancestors 'none'` header config.
   - Cross-referenced in `PROGRESS.md` **Later**: `auth_time` admin recent sign-in check, Swagger/springdoc off in prod profile, JWT signing-key rotation (90-day, 1-day overlap), multi-replica `SharedTokenRenewal` + Valkey identity session.
4. When ready to deploy (ADR-031): complete the **AWS-only** Phase 3 & Phase 6 security items in [PROGRESS.md](PROGRESS.md) — **set up AWS Budgets first** (`08 §9.1`), then HTTPS/TLS 1.2+ certs, WAF, separate HTTPS preview domain (`ADR-019`), Kafka `SASL_SSL` + SCRAM + ACLs, Secrets Manager + IAM instance roles, KMS (`rj-hidden`), S3 Object Lock for audit logs, `gVisor` (`runsc`), node agent `chown` & XFS quotas (`ADR-024`), mTLS (`ADR-025`), private hidden-tests repo (`ADR-027`), and full Gatling / AWS FIS / external pen test.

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
| 3 | `cd frontend && npm ci && npm test && npm run build && cd ..` | 98 tests pass, the build succeeds |
| 4 | `dev/services.sh start` | "is ready on port ..." for 12 services; can take over a minute |
| 5 | `dev/services.sh status` | every line says `healthy` |
| 6 | second terminal: `cd ~/code/DevAssess/frontend && npm run dev` | Vite shows http://localhost:5173 |
| 7 | open http://localhost:5173 and sign in with GitHub | the catalog |
| 8 | open **Reject invalid todo items**, **Start practice**, **Run tests**, **Submit** | the editor opens, tests run, a score appears under **Results** |

If a challenge does not start, publish it first: `dev/challenge.sh images`, then `dev/challenge.sh publish all`.
Stop with `dev/services.sh stop`, then `docker compose -f dev/compose.yml down`. This keeps the PostgreSQL, MongoDB and S3 data. Do not add `-v`: it deletes the data.
