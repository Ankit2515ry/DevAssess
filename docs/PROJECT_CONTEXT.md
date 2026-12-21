# DevAssess: project context

Reference for agents and developers, written 2026-12-21 at commit `444ca66`. The complete design is in [design/README.md](design/README.md). Where the design and the code differ, the code and the ADRs in [design/10_decisions.md](design/10_decisions.md) count.

## 1. Architecture

```
Browser (React, :5173 Vite dev server)
  |  /api, /oauth2, /login/oauth2, /logout        | WebSocket            | http://<token>.preview.localhost
  v                                               v                      v
edge-gateway :8080 (cookie session, CSRF,     stream-gateway :8090   preview-proxy :8091
  |           adds the user's JWT)                |                      |
  v                                               |                      |
identity :9000   challenge :8081   assessment :8082                      |
workspace :8083  submission :8084                 |                      |
optional: leaderboard :8085  activity :8086       |                      |
          ai-assistant :8087  notification :8088  |                      |
  |                     |                         |                      |
  |                     +-- workspace --> sandbox-node-agent :7070 <-----+
  v                                               |
PostgreSQL / MongoDB / Valkey / S3 (RustFS)       v
  |                                         Docker sandboxes
  +-- outbox --> Kafka --> other services
                   +--> grader-worker (health :8092) --> clean Docker containers
```

Also: `discovery-server` (Eureka, :8761) and `config-server` (:8888, reads `dev/config-repo/`). The profile `dev` uses both; the profile `local` uses fixed addresses instead.

**Three ways of talking**
- **HTTP** from the browser through the gateway: `/api/v1/**`.
- **HTTP between services**: `/internal/v1/**`, with a token of the calling service and a scope. Clients are `@HttpExchange` interfaces, found through Eureka.
- **Kafka events**: written into the table `outbox` in the same transaction as the data, then sent by `outbox-starter`. Consumers remember event ids in `processed_events`.

**Start a session:** `POST /api/v1/sessions` -> assessment stores it as `PROVISIONING` and emits `SessionCreated` -> workspace reserves memory on a node and asks the node agent for a container -> `SandboxReady` -> the session is `ACTIVE`, and a timed one gets its deadline.

**Submit and grade:** `POST .../submissions` -> submission-service gets a permit from assessment and a snapshot from workspace (stored in S3) -> `GradingJobRequested` -> a grader-worker takes the job from a Kafka share group -> starts from a clean starter, copies only the allowed files, adds hidden tests, runs them -> result event -> score stored -> the browser sees it through SSE.

**Ask the tutor:** `POST .../assistant/messages` -> ai-assistant checks the owner, policy and limits -> asks Ollama; the model may call `listFiles` and `readFile` (read-only, own session) -> the answer streams as SSE and is stored.

## 2. Modules and key files

Backend paths start at `services/<name>/src/main/java/dev/devassess/`.

| Module | Does | Key files |
|---|---|---|
| `edge-gateway` | routes, sign-in session, CSRF, token relay | `gateway/SecurityConfig.java`, routes in `resources/application.yml` |
| `identity-service` | GitHub sign-in, tokens, roles, audit log | `identity/config/SecurityConfig.java`, `app/SignInService.java`, clients and scopes in `application.yml` |
| `challenge-service` | catalog, versions, tickets, publishing (JPA) | `challenge/app/CatalogService.java`, `api/PublishingController.java` |
| `assessment-service` | sessions, timers, contests | `assessment/app/SessionService.java`, `app/ContestService.java` |
| `workspace-service` | sandboxes, files, previews, recovery | `workspace/app/WorkspaceService.java`, `app/Provisioner.java`, `app/ContinuationService.java`, `app/Housekeeping.java` |
| `submission-service` | submissions, grading saga, results, re-grading | `submission/api/SubmissionController.java`, `api/ReviewController.java` |
| `leaderboard-service` | contest rankings | `leaderboard/infra/redis/RankingCache.java` |
| `activity-service` | recordings, signals for reviews | `activity/app/RecordingService.java`, `domain/Signals.java` |
| `ai-assistant-service` | tutor | `assistant/app/TutorService.java`, `app/WorkspaceTools.java`, `domain/Policy.java`, `domain/CodeLimiter.java` |
| `notification-service` | bell and emails | `notification/app/NotificationService.java`, `app/EmailSender.java` |
| `stream-gateway` | WebSocket for terminals, file changes, test runs | `stream/StreamHandler.java`, `Owners.java`, `ActivityRecorder.java` |
| `preview-proxy` | shows the candidate's running app | `preview/PreviewHandler.java` |
| `daemons/sandbox-node-agent` | containers, files, terminals, autosave | `agent/Sandboxes.java`, `WorkspaceFiles.java`, `Autosaves.java`, `Tunnel.java` |
| `daemons/grader-worker` | takes grading jobs | `grader/GradingJobListener.java`, `JobRunner.java` |
| `grading/grading-engine` | clean-room grading | `engine/GradingEngine.java`, `CleanRoom.java` |
| `grading/challenge-cli` | validate and publish challenges | `cli/ChallengeCli.java`, started by `dev/challenge.sh` |

**Frontend** (`frontend/src`): entry `main.tsx`, routes `App.tsx`, editor page `ide/Ide.tsx`, unsaved files `ide/documents.ts`, WebSocket client `ide/stream.ts`, recorder `ide/recorder.ts`, tutor `tutor/TutorPanel.tsx`, replay `review/Player.tsx` and `review/replay.ts`.

| Page | Path |
|---|---|
| Catalog, challenge | `/`, `/challenges/:slug` |
| Editor | `/sessions/:id` |
| Contests | `/contests`, `/contests/:slug` |
| Administrators only | `/admin`, `/admin/contests/new`, `/admin/reviews`, `/admin/reviews/:sessionId`, `/admin/regrades`, `/admin/audit` |

## 3. API

**Auth:** every `/api/v1` path needs a signed-in user. **ADMIN** also needs that role. Objects of other people give 404. SSE = the answer is a stream of events.

### Sessions and workspace
| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/sessions` | start (practice, timed, contest) |
| GET | `/api/v1/sessions/{id}`, `/api/v1/me/sessions` | one, my list |
| POST | `/api/v1/sessions/{id}:end` | end a session |
| GET | `/api/v1/sessions/{id}/workspace` | state of the sandbox |
| POST | `/api/v1/sessions/{id}/workspace:resume`, `workspace:reset` | continue; back to the starter |
| GET | `/api/v1/sessions/{id}/tree`, `/changes`, `/starter/{path}` | files, differences, original file |
| GET, PUT, DELETE | `/api/v1/sessions/{id}/files/{path}` | one file; versions through `ETag` and `If-Match` |
| POST | `/api/v1/sessions/{id}/files:move` | rename |
| POST | `/api/v1/sessions/{id}/visible-tests:run` | run the visible tests |
| POST | `/api/v1/sessions/{id}/previews` | address for a live preview |
| POST | `/api/v1/sessions/{id}/stream-tickets` | one-time ticket for the WebSocket |
| POST | `/api/v1/sessions/{id}/activity:batch` | recording of the editor |
| GET, POST | `/api/v1/sessions/{id}/assistant/messages` | chat; ask the tutor (SSE) |

### Challenges, submissions, contests, account
| Method | Path | Purpose |
|---|---|---|
| GET | `/api/v1/challenges`, `/{slug}`, `/{slug}/versions/{version}/ticket` | catalog, details, task text |
| POST, GET | `/api/v1/sessions/{id}/submissions` | submit, list |
| GET | `/api/v1/submissions/{id}`, `/{id}/events` | result; progress (SSE) |
| GET | `/api/v1/contests`, `/{slug}` | list, details |
| POST | `/api/v1/contests/{slug}/registrations` | register |
| GET | `/api/v1/contests/{slug}/leaderboard`, `/leaderboard/me` | ranking, my place |
| GET | `/api/v1/me` | my account and roles |
| GET | `/api/v1/me/notifications`, `/notifications/stream` | list; unread count (SSE) |
| POST | `/api/v1/me/notifications/{id}:read`, `/notifications:readAll` | mark as read |
| GET, PUT | `/api/v1/me/notification-preferences` | email settings |

### Administrators (role ADMIN)
| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/admin/contests`, `/{slug}:cancel` | create, cancel |
| GET | `/api/v1/admin/nodes`, `/sandboxes`, `/warm-pools`, `/grading-queue` | operations page |
| POST | `/api/v1/admin/sandboxes/{id}:kill` | end a sandbox |
| PUT | `/api/v1/admin/warm-pools/{stackProfile}` | number of waiting sandboxes |
| GET | `/api/v1/admin/audit` | audit log |
| POST | `/api/v1/admin/submissions/{id}:regrade`, `/api/v1/admin/regrades` | grade one or all again |
| GET | `/api/v1/admin/regrades`, `/regrades/{id}`, `/graded-versions` | state of re-grading |
| GET | `/api/v1/review/sessions`, `/{id}`, `/{id}/timeline`, `/{id}/integrity` | recordings, replay, signals |
| GET | `/api/v1/review/sessions/{id}/submissions`, `/{id}/assistant/messages` | submissions, tutor chat |
| GET | `/api/v1/review/results`, `/review/submissions/{id}`, `/{id}/changes` | results, details, code |

### Not for browsers
| Path | Caller and access |
|---|---|
| `/internal/v1/sessions/{id}` | ai-assistant, `assessment.read` |
| `/internal/v1/sessions/{id}/submission-permits` (also `/{permitId}:release`) | submission, `assessment.permits` |
| `/internal/v1/challenges/**`, `/internal/v1/challenge-versions/{id}/(stacks, grading, ticket)` | services, `challenge.read` |
| `/internal/v1/stack-profiles/{id}`, `/challenges/{slug}/versions`, `/challenge-versions/{id}:publish` | challenge CLI, `challenge.publish` |
| `/internal/v1/sandboxes/by-session/{id}/snapshots` | submission, `workspace.snapshots` |
| `/internal/v1/sandboxes/by-session/{id}/tree`, `/file?path=` | ai-assistant, `workspace.read` |
| `/internal/v1/nodes/{id}/heartbeats` and the node agent's `/v1/sandboxes/**` | shared secret `AGENT_SECRET` (ADR-025) |
| `ws://localhost:8090/v1/stream` | browser; the first message is the one-time ticket |

## 4. Data

One PostgreSQL database and user per service. There are no foreign keys between databases: services store ids and copy what they need from events. Services that publish events also have `outbox`, `processed_events` and `shedlock`.

| Database | Tables and relationships |
|---|---|
| `identity` | `users` 1-n `user_identities` (GitHub account), 1-n `user_roles`; `oauth2_authorization`; `audit_log` (a trigger refuses changes) |
| `challenge` | `challenges` 1-n `challenge_versions`; `challenge_stacks` joins versions with `stack_profiles`; versions 1-n `grader_revisions` (hidden tests) |
| `assessment` | `contests` 1-n `contest_problems`, `contest_registrations`, and 0-n `sessions` |
| `workspace` | `nodes` 1-n `sandboxes` (one live sandbox per session); `warm_pools` |
| `submission` | `submissions` 1-n `grading_attempts` 1-n `submission_test_results`; `regrades` 1-n `regrade_items` n-1 `submissions`; `submission_fingerprints` 1-1 |
| `leaderboard` | `contests`, `contest_problems`, `players`, `contest_submissions`, `contest_results`, `final_standings` (linked by ids, copied from events) |
| `notification` | `notifications`, `notification_preferences`, `user_contacts`, `contests`, `contest_registrations` |
| `ai` | `ai_conversations` 1-n `ai_messages`; `ai_usage` |

**States.** Session: `PROVISIONING, ACTIVE, SUBMITTING, EXPIRING, COMPLETED, FAILED, ABANDONED`. Submission: `SNAPSHOTTING, QUEUED, RUNNING, GRADED, REJECTED, FAILED`. Sandbox: `WARM, CREATING, HYDRATING, READY, SUSPENDING, SUSPENDED, LOST, DESTROYING, DESTROYED, FAILED`.

**MongoDB** `activity`: `activity_buckets` (one document per session and minute, deleted by a TTL index), `recorded_sessions`, `people`.

**Valkey:** gateway sessions (`rj:sessions`), stream tickets, previews (`preview:*`), tab ownership (`stream:owner:*`), rankings (`lb:*`), live updates (`notify:user:*`).

**S3 buckets:** `devassess-dev-content`, `-hidden`, `-workspaces`, `-artifacts`.

**Kafka topics** (`platform/event-schemas/.../Topics.java`): `assessment.session-events.v1`, `assessment.contest-events.v1`, `workspace.sandbox-events.v1`, `grading.jobs.v1`, `grading.results.v1`, `submission.events.v1`, `leaderboard.events.v1`, `identity.user-events.v1`, `notification.commands.v1`, `activity.events.v1`, `platform.audit.v1`.

## 5. Auth flow

1. The page calls `/api/v1/me` and gets 401, so it shows the sign-in button.
2. The gateway starts OAuth2 with `identity-service`, which sends the browser to GitHub.
3. After GitHub, `identity-service` creates or updates the user and gives the gateway an authorization code (with PKCE). The gateway exchanges it for an access token (10 minutes) and a refresh token (8 hours).
4. The browser gets only the cookie `RJSESSION` (HttpOnly, Secure, SameSite=Lax). The tokens stay in Valkey.
5. For each request, the gateway removes the browser's `Cookie` and `Authorization` headers and adds the user's JWT.
6. Each service checks the JWT itself (`ApiSecurity` in `web-starter`): `/api/**` needs a user token, `/internal/**` a service token plus a scope.
7. Changing requests need the header `X-XSRF-TOKEN`, copied from the cookie `XSRF-TOKEN`.

Services sign in as themselves with `client_credentials`. The database allows the roles CANDIDATE, AUTHOR, REVIEWER, ORG_ADMIN and ADMIN; the endpoint checks found in the controllers use only ADMIN. After a role change, sign out and in again.

## 6. External services

| What | Use |
|---|---|
| GitHub OAuth App | sign-in; the only internet service the running platform needs |
| Ollama, `127.0.0.1:11434` | local model for the tutor (`dev/ollama.sh`) |
| Mailpit, :1025 and :8025 | catches all emails |
| Docker Engine | infrastructure, sandboxes, grading, tests |
| Jenkins in Docker | local CI (`dev/jenkins/`) |
| AWS, Claude API | only in the design, not used by the code |

## 7. Environment variables (names only)

In `dev/.env`, template `dev/.env.example`. `dev/services.sh start` adds missing random values for the client secrets and `AGENT_SECRET`.

| Name | For |
|---|---|
| `POSTGRES_PASSWORD` | PostgreSQL administrator |
| `SERVICE_DB_PASSWORD` | all service database users |
| `S3_ACCESS_KEY`, `S3_SECRET_KEY` | RustFS |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | GitHub sign-in |
| `GATEWAY_CLIENT_SECRET`, `ASSESSMENT_CLIENT_SECRET`, `SUBMISSION_CLIENT_SECRET`, `AI_ASSISTANT_CLIENT_SECRET` | services signing in at identity-service |
| `CHALLENGE_CLI_SECRET` | `dev/challenge.sh publish` |
| `AGENT_SECRET` | workspace-service and node agent, at least 16 characters |
| `JENKINS_ADMIN_PASSWORD`, `DOCKER_GID` | local Jenkins |

Optional, set in front of a command: `PROFILE` (`dev` or `local`), `DEVASSESS_TIMED_LIMIT`, `DEVASSESS_IDLE_LIMIT` (short times for tests), `DEVASSESS_CONFIG_REPO` (folder of the Config Server), and `S3_ENDPOINT`, `CHALLENGE_SERVICE_URL`, `ISSUER_URL` (targets of `dev/challenge.sh publish`). The key that signs tokens is the file `dev/.secrets/jwt-signing-key.pem`, also ignored by Git.

## 8. Known issues and tech debt

- **TODO/FIXME comments:** a search for `TODO`, `FIXME`, `XXX` and `HACK` in Java, TypeScript, shell, Python, YAML and SQL files found none. Open work is under "Later" in [PROGRESS.md](PROGRESS.md).
- **Isolation:** local sandboxes use the normal Docker runtime, which is no safe border against hostile code. gVisor is planned for AWS.
- **Skipped in Jenkins:** `SandboxAgentIT`, `StreamIT`, `GradingEngineIT`, `GraderWorkerIT`. They run with `./mvnw verify` on the laptop.
- **Missing parts of the design:** circuit breakers, rate limits at the gateway, Google sign-in, rotation of signing keys, lint for the frontend, monitoring.
- **Tutor:** one answer at a time for the whole computer, and a small model that can be wrong (ADR-036).
- **Hidden tests are in this repository** (`dev/challenges/*/stacks/*/hidden`) until they move to a private one (ADR-027).
- **Old text:** the design documents and `HOW_TO_START.md` link to `docs/NOTES/`, which was removed from the repository. The boxes for Phases 0 to 2 in `design/09_roadmap.md` are unticked although `PROGRESS.md` says done. `PROGRESS.md` counts.
