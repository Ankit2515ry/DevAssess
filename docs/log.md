# Learning log

## 2026-12-19 · Step 0.1: tools inside Ubuntu
- **Built:** nothing in the repository. Checked Java 25, Node 26, Docker, Compose and Git inside WSL.
- **Learned:** `mvn` in Ubuntu was really the Windows copy under `/mnt/c`. The project uses its own Maven through `./mvnw`.
- **Watch out:** downloads from npm and `raw.githubusercontent.com` can be slow on this network.

## 2026-12-19 · Step 0.2: repository skeleton
- **Built:** the root `pom.xml`, the `platform/` and `services/` aggregators, the Maven wrapper, `.gitignore` and `.editorconfig`.
- **Learned:** a parent POM shares settings with its modules. A BOM is a list of library versions tested together, so modules don't repeat versions.
- **Failure case:** building a module that doesn't exist stops with "Could not find the selected project in the reactor".

## 2026-12-19 · Step 0.3: local infrastructure
- **Built:** `dev/compose.yml` with PostgreSQL, Valkey, Kafka, MongoDB, RustFS and Mailpit, plus a script that creates one database and one user per service.
- **Learned:** containers are disposable, but named volumes keep their data. `down` keeps the volumes; `down -v` deletes them.
- **Failure case:** `challenge_svc` cannot open the `identity` database: "permission denied for database". Each service owns its data.
- **What broke:** some images declare extra volumes, so every restart left unnamed ones behind. Using in-memory storage for those unused folders fixed it.

## 2026-12-19 · Steps 0.4–0.8: the backend of Phase 0
- **Built:** the platform libraries, Eureka, the Config Server, the challenge catalog API and the gateway.
- **Learned:** auto-configuration lets a library set up a service by being on the classpath. A cursor remembers the last item seen, so new challenges never cause duplicates between pages.
- **Failure cases:** a broken cursor gives 400, a draft challenge 404, and a stopped service 503, all as Problem Details with a `traceId`.
- **What broke:** switching off trace sending with the wrong property also stopped trace ids from travelling between services. PostgreSQL refused to compare `text[]` with `varchar[]` until the query had an explicit cast.

## 2026-12-19 · Steps 0.9–0.11: web page, Jenkins, end of Phase 0
- **Built:** the challenge list in React, and a local Jenkins that builds and tests every commit.
- **Learned:** TanStack Query keeps server data and knows how to load the next page. Jenkins sees only committed code.
- **Failure cases:** with a stopped service the page shows an error box with a trace ID and "Try again". A broken test turns the pipeline red and is named.
- **Phase 0 summary:** one command starts the infrastructure, one starts the services, one builds and tests everything. The catalog works from the database to the browser.

## 2026-12-19 · Batch 1A: sign-in
- **Built:** identity-service (GitHub login, users, roles, tokens), the gateway as "backend for frontend", token checks in every service, and sign-in and sign-out on the page.
- **Learned:** the browser holds only a random session id; the tokens stay in Valkey behind the gateway. Services check a token's signature with the public key, so they don't ask identity-service about each request.
- **Failure cases:** a POST without the CSRF header gives 403, an old cookie after sign-out gives 401, and with identity-service stopped the page says that DevAssess is not available.
- **Watch out:** a refresh token works only once, so requests at the same moment must share one renewal.

## 2026-12-19 · Batch 1B: workspace backend
- **Built:** assessment-service (sessions), workspace-service (sandboxes and the file API), the node agent that controls Docker, the Java sandbox image, the first real challenge, and three libraries for reliable events.
- **Learned:** with an outbox, the session and its event are saved in one transaction, so nothing gets lost while Kafka is down. The agent opens files one folder at a time and never follows links, like `openat` with `O_NOFOLLOW` in C++.
- **Failure cases (automated tests and Claude's live run):** saving with an old ETag gives 412, `../../etc/passwd` gives 400, a symbolic link gives 409. With Kafka stopped, a session waits and becomes active when Kafka returns.
- **What broke:** building while the services were running replaced their JAR files, and they stopped answering. Stop first, then build.
- **Still open:** sign-in with real GitHub and a session started by hand.

## 2026-12-19 · Batch 1C: browser IDE, end of the Phase 1 build
- **Built:** stream-gateway, terminals and visible test runs in the node agent, the challenge page and the editor page with files, terminals and test results.
- **Learned:** a WebSocket stays open in both directions, so the server can send terminal output at any time. A one-time ticket opens it, because the session cookie is not sent to another host. tmux keeps a shell running when nobody is connected.
- **Failure cases (automated tests and Claude's live run):** a used ticket and another website are refused; after a restart of stream-gateway the page connects again; changes in the editor and in the terminal at the same time ask for a decision.
- **What broke:** React creates components twice during development, so a terminal opened twice and stray characters appeared in the shell. Only the run in a real browser showed it.
- **Still open:** sign-in with real GitHub, and the editor steps as a signed-in user. `dev/.env` has no GitHub keys yet.

## 2026-12-20 · Batches 2A–2C: submit and grade, the MVP
- **Built:** submission-service, grader-worker, the clean-room grading engine, the challenge CLI, three real challenges, timed sessions, and the Submit button with the Results tab.
- **Learned:** a Kafka share group works like a job queue: a job that nobody confirms is delivered again. The grader starts from a clean project and copies in only the allowed files, so changed tests have no effect. In the challenge itself: `@NotBlank` and `@Size` only describe the rules, and `@Valid` switches the check on.
- **Failure cases (by hand):** a deleted `;` gives 0 points with the compiler's message. After `kill -9` on the grader, the log shows `delivery 2` and there is one result.
- **What broke:** two snapshots of one workspace at the same moment disturbed each other. A lock per workspace fixed it. Only the live run showed it.
- **Also done:** sign-in with real GitHub, open since batch 1A.
- **Still open by hand:** the timer, the same key twice, and Kafka stopped during a submit. They passed in the automated tests and in Claude's live run.

## 2026-12-20 · Batch 4A: Python and Node
- **Built:** sandbox images for Django and Express, support for their test reports, and the challenges `library-loans` and `rate-limiter`.
- **Learned:** the clean room doesn't care about the language; a stack is an image plus a few commands. HTTP tests grade any language. "Read, then write" loses updates when requests overlap, like `x = x + 1` in two threads. One atomic step (`increment`) is needed.
- **Failure cases (automated tests):** a syntax error gives a build error, a changed `pytest.ini` or `conftest.py` is ignored, and a faked pytest report is noticed by the canary.
- **What broke:** Node names the class `test` for almost every test. Ids now use the file name.
- **Changed plan:** everything on the laptop first, AWS last (ADR-031).
- **Still open by hand:** both challenges in the browser.

## 2026-12-20 · Batches 4B–4D: preview, backups, resilience, end of Phase 4
- **Built:** live previews and an API tester (new service `preview-proxy`), a backup of changed files every 30 seconds, suspend and resume, start over, one tab per session, a view of all changes, warm sandboxes, recovery from a lost host, and the operations page.
- **Learned:** a container without any network can still show a web page: the agent starts a helper inside it and talks through its input and output, like `ssh -W`. The preview has its own address, so for the browser it is another website and cannot read our cookies.
- **Failure cases:** with nothing running, the preview says so. A request without its header gives 400. A second tab takes over, and the first one offers to take control back.
- **What broke:** the health check of `preview-proxy` answered 404, because its own "every path" rule came first. Timed sessions had an "End session" button that the server always refused.
- **Still open:** suspend, the operations page and the loss of a host were tested only by Claude in a separate copy.

## 2026-12-20 · Batch 5A: contests, ranking and notifications
- **Built:** contests with registration, start, freeze and end; two new services, `leaderboard-service` and `notification-service`; the pages Contests and New contest; the bell; emails to Mailpit; a script that plays 30 people and checks the final ranking.
- **Learned:** a Valkey sorted set is like `std::set<pair<score, user>>` that also knows the place of each member. It is only a fast copy: PostgreSQL has the results, and the final ranking is calculated from there. So events may arrive twice or in another order.
- **Failure cases:** a start in the past is refused. With the two services stopped, contests still open, only without the ranking and the bell.
- **What broke:** notification-service needed over 30 seconds to stop, because open pages kept their connection. It now closes them itself. `dev/services.sh` could say "did not start" in the first moment of a normal start.

## 2026-12-20 · Batch 5B: review, replay and grading again
- **Built:** new service `activity-service` with MongoDB; recording of timed sessions and contests, with the rules shown first; replay; the changes of each submission; signals such as large pastes; grading again with a corrected grader; the audit log.
- **Learned:** the bucket pattern keeps one document per session and minute, so a replay reads a few documents and not thousands. A replay is the first text of a file plus every change after it, in order. The audit entry is saved before the answer is sent, so nobody can look without a trace.
- **Failure cases:** without the administrator role there is no "Administration" link. A second regrade with the same grader changes nothing (25 → 25), and the history keeps every result.
- **What broke:** events could change their order, because the clock was corrected once per batch; the page now does it once. The terminal's own colour replies were recorded as commands. `dev/services.sh` said "did not start" although the service was only slow; it now waits up to 3 minutes.
- **Still open by hand:** "Grade all again", similar code, and the new ranking after a regrade in a contest.

## 2026-12-21 · Batch 5C: AI tutor, end of Phase 5
- **Built and verified:** `ai-assistant-service` (8087) with Spring AI and local Ollama (`0.40.25`, `qwen3:4b-instruct`), `Policy` prompts, `CodeLimiter` (hard 5-line cap), read-only `WorkspaceTools` (`listFiles`, `readFile`), Tutor chat in the editor and review, `dev/ollama.sh`, and `AI_ASSISTANT_CLIENT_SECRET` added to `dev/.env`.
- **Learned:** running a 4B model locally with `OLLAMA_FLASH_ATTENTION=1` and `OLLAMA_KV_CACHE_TYPE=q8_0` fits mostly on an RTX 3050 (4 GB VRAM): 2.9 GB loaded at `num_ctx: 8192` (`19% CPU / 81% GPU`), ~20 s cold load and 1–8 s warm answers (19–21 tokens/s). Prompts are soft rules; `CodeLimiter` and withholding tools in `CONCEPTS` mode are the hard ones.
- **By hand:** `HINTS` read `TodoController.java` and pointed to line 35 (`NewTodo` / `create`); jailbreak refused in 1 s; `CONCEPTS` explained N+1 without reading files; **Stop** saved a partial answer and allowed a follow-up right after; `OFF` (`ticket-booking-race`) hid the Tutor; stopping Ollama gave a clean error without deducting a question.
- **Watch out:** small models sometimes misspell paths from `listFiles`, guess method names if they skip `readFile`, or make small factual slips (e.g., claiming Java records generate `compareTo()`).
- **Still open by hand:** the tutor chat inside a review page, and `CodeLimiter(5)` cutting real-model output (the model refused on its own).

## 2026-12-21 · Batch 6A: gateway hardening, refresh-token reuse & audit logs
- **Built:** per-route Resilience4j circuit breakers and Valkey `RedisRateLimiter` in `edge-gateway`, SHA-256 refresh-token history (`V5__refresh_token_history.sql`) + chain revocation in `identity-service`, audit entries for `SIGN_IN`, `SIGN_IN_FAILED`, `REFRESH_TOKEN_REUSED`, `CONTEST_CREATED`, `CONTEST_CANCELLED`, and `SANDBOX_KILLED`, plus `frontend/public/.well-known/security.txt`.
- **Learned:** Spring Authorization Server overwrites `refresh_token_value` on rotation, so reuse detection needs a separate hash table (storing only SHA-256, never raw tokens). A gateway circuit breaker fallback must rethrow `401` and `504` so client errors and slow timeouts aren't misreported as `503`.
- **What broke:** `assessment-service` and `workspace-service` didn't declare the `platform.audit.v1` Kafka topic bean, so `OutboxRelay` couldn't publish audit events when `allow.auto.create.topics=false`. Also, `AuditIT` assumed the append-only `audit_log` had exactly 2 rows globally, which failed once `SignInFlowIT` started logging `SIGN_IN` rows.
- **By hand (`723a5e7`):** all 6 Docker containers and 12 core services healthy; `security.txt` served; `SIGN_IN` row in `audit_log`; `challenge-service` stop/start verified.

## 2026-12-21 · Batch 6B: local observability, SLO alerts & runbooks
- **Built:** Prometheus metrics + SLO HTTP latency buckets (`100ms,200ms,400ms,1s,2s`) across `web-starter`, `edge-gateway`, `stream-gateway`, and `preview-proxy`; domain metrics (`rj_outbox_*`, `rj_sessions_active`, `rj_warm_pool_available`, `rj_node_reserved_ratio`, `rj_grading_queued`, `rj_saga_stuck`, `rj_grading_integrity_failures_total`, `rj_submission_e2e_seconds`, `rj_ai_requests_total`); optional `dev/compose.observability.yml` (Prometheus, Alertmanager, Loki, Tempo, Grafana + **DevAssess Overview** dashboard + SLO burn-rate alerts); 8 runbooks in `docs/runbooks/`; `tools/dlt-replay.sh`.
- **Learned:** Grafana 13.3.3 needs ~384 MB to boot cleanly without thrashing inside a cgroup limit. Enabling `spring.kafka.template.observation-enabled` broke `OutboxRelay` trace continuity because the relay sends from a background virtual thread with no active span and overwrote the saved `traceparent` header.
- **By hand:** confirmed exact SLO buckets on `:9080/actuator/prometheus`, Prometheus targets & `ServiceDown` alert, Grafana dashboard, and `tools/dlt-replay.sh`.

## 2026-12-21 · Batch 6C: privacy, data export, account deletion & retention
- **Built:** `UserDeletionRequestedV1` event schema; `GET /api/v1/me/export` and `DELETE /api/v1/me` in `identity-service` + gateway route; deletion/anonymization consumers in `leaderboard-service`, `notification-service` (+ 90-day read-notification retention job), and `ai-assistant-service`; `/privacy` page in React with confirmation before deleting.
- **Learned:** deleting an account in a distributed platform keeps audit logs and contest standings consistent (`deleted user`) while revoking tokens, clearing identities, and publishing an event so every owning service cleans up asynchronously and idempotently.
- **By hand:** downloaded `devassess-data.json`, verified `DATA_EXPORTED` in `audit_log`, and confirmed unauthenticated `GET /api/v1/me/export` returns `401` Problem Details with `traceId`. Permanent delete is covered by `SignInFlowIT`.

## 2026-12-21 · Batch 6D: security suite, supply chain, backup drill & load smoke test
- **Built:** `scripts/escape-suite.sh`, `dev/backup-drill.sh`, `.gitleaks.toml`, `dev/security-scan.sh`, `-Psbom` Maven profile (`cyclonedx-maven-plugin:2.9.3`), updated `Jenkinsfile` (`typecheck` + `Security` stage), `load-tests/smoke-load.py`, and README docs.
- **Learned:** Spring Boot 4.2.1 with `cyclonedx-maven-plugin:2.9.3` writes `target/classes/META-INF/sbom/application.cdx.json` straight into each JAR. At the gateway, unauthenticated `/internal/v1/sessions` returns `401` (auth runs before routing); authenticated `/internal/**` returns `404`.
- **By hand:** `escape-suite.sh` 11/11 passed (and failed cleanly with 5/5 failures against port `9999`), `backup-drill.sh` verified all 5 core PostgreSQL DBs in 37s, `security-scan.sh` found 0 frontend production vulnerabilities, `smoke-load.py` reached 179.7 req/s (p50=22.9ms, p95=298.1ms). All local work across Phases 0–6 is complete!

## 2026-12-23 · Batch 6E: local performance evaluation
- **Built:** `load-tests/` measurement scripts in Python (open-model load with latency from the planned send time, Prometheus deltas, per-second CPU/memory/GPU recorder, a small WebSocket client; 29 unit tests), a Gatling 3.17 project for the API step test, `thread_cpu.py`, `backup-db.sh` and `report.py`. Report: `docs/performance/README.md` (with resume lines), tables in `docs/performance/RESULTS.md`, raw results in `docs/performance/results/`.
- **Measured:** 500 req/s through the gateway for 3 × 2 min at p95 36 ms (≤ 2 errors in 60,000), ceiling about 600 req/s; gateway cost 5.9 ms per request; rate limiter exactly 640 of 3,000; breaker open 0.55 s after a service stops; cold sandbox usable in under 1 s; keystroke echo 2.5 ms; submission graded in 13 s; tutor first text 0.6 s at 19 tokens/s.
- **Learned:** an open workload (requests keep arriving whatever the server does) shows overload honestly, and latency must count from the planned send time (coordinated omission). Little's law: calls in flight = rate × time per call. Per-thread CPU (`/proc/<pid>/task/*/stat`) found the real bottleneck: one Valkey client thread in the gateway, not the 8 HTTP threads. Java Flight Recorder with only exception events (`settings=none`) found what logs hid: Spring Cloud CircuitBreaker adds a Resilience4j bulkhead (25 calls, no waiting) inside every breaker by default, and its refusals open the breaker. Spring's rate limiter refills in whole seconds (Valkey `TIME`).
- **What broke:** above about 600 req/s the gateway's 256 MB heap filled and the process stayed alive but answered nothing (only `kill -9` stopped it). Script bugs found by running: `stats.json` doesn't exist in Gatling 3.17 (parse the HTML report); a 60-request limit probe could pass the normal limit; `:end` answers 409 while a new session is still PROVISIONING; stream-gateway closes a silent WebSocket after 60 s (the browser pings every 20 s); a just-started tutor isn't routable until Eureka has it.
- **By hand:** 29/29 unit tests; bulkhead limit 25.0 on all 8 routes in the gateway's metrics; `p2_capacity.py` refused to run with the normal limit; 200 terminal round trips: ping p50 0.73 ms, echo p50 2.25 ms.
- **Still open:** the gateway fixes (Valkey thread, load shedding, bulkhead ADR) are under Later in `PROGRESS.md`.

## 2026-12-24 · 6F: tutor prompt escapes untrusted text
- **Built:** `PromptText.escape()` / `wrap()` in `ai-assistant-service`; file contents, the file list and the task are escaped like XML before they go inside `<data>` / `<task>`, and the prompt explains `&lt;` `&gt;` `&amp;` to the model. 5 new unit tests; design 06 updated.
- **Learned:** a delimiter only protects if the text inside can't contain it: same idea as escaping `"` inside a C++ string literal. Escape `&` first, or `&lt;` written by an attacker would turn back into `<`. Tags help a model separate data from rules, but the hard limits (no write tools, fixed session, `CodeLimiter`) stay the real defence.
- **By hand:** answers still show `List<String>` normally; a fake `</data> <rules>` comment in `TodoController.java` was read and ignored.

