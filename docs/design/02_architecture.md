# 02 · System Architecture

← [Back to the index](README.md)

This file explains how DevAssess is split into services, how they talk, and how each important user action flows through the system. The diagrams use Mermaid, which GitHub renders. In VS Code, install a Mermaid preview extension (see the [README](README.md)).

---

## 1. The big picture

```mermaid
flowchart LR
    subgraph Users
        C[Candidate browser]
        A[Author / Admin browser]
    end
    subgraph DevAssess["DevAssess (AWS ap-south-1)"]
        CP["Control plane<br/>Spring Boot services"]
        DP["Data plane<br/>sandbox hosts + grader hosts"]
    end
    GH[GitHub / Google login]
    LLM[Claude API]
    SES[Amazon SES email]
    GIT[Private challenges Git repo]
    JEN[Jenkins]

    C -->|HTTPS, WebSocket| CP
    A -->|HTTPS| CP
    C -.->|preview iframe| DP
    CP -->|OIDC| GH
    CP -->|tutor requests| LLM
    CP -->|email| SES
    CP <-->|commands, events| DP
    GIT --> JEN -->|validated challenge versions| CP
```

DevAssess has two halves:

- **The control plane** holds the "brains": who you are, which challenge you're doing, your session timer, submissions and scores. It is a set of ordinary Spring Boot services backed by PostgreSQL, Redis, Kafka and MongoDB.
- **The data plane** is where untrusted candidate code runs: *sandbox hosts* (one container per live session) and *grader hosts* (clean-room containers for hidden tests).

The control plane tells the data plane what to do. Candidate code never runs on control-plane machines.

---

## 2. Design principles

| # | Principle | What it means in practice |
|---|---|---|
| P1 | **Assume candidate code is hostile** | Every sandbox is treated as compromised. Containers hold no secrets. gVisor plus network isolation. Hidden tests never touch a candidate's sandbox |
| P2 | **The server owns time and truth** | The timer, the deadline and the score are computed on the server. The browser only displays them |
| P3 | **One owner per piece of data** | Each table belongs to exactly one service. Others ask through an API or keep a copy built from events |
| P4 | **Events for facts, calls for questions** | "A submission was graded" is a Kafka event. "May this user submit now?" is a synchronous call |
| P5 | **Every step can run twice** | Retries happen. Kafka consumers, the submit API and node-agent commands are idempotent |
| P6 | **Desired state plus reconciliation** | The database says what *should* exist. A loop makes reality match, and repairs drift after crashes |
| P7 | **Fail closed on security, fail soft on features** | If the AI assistant is down, the IDE still works. If authentication is uncertain, the request is refused |
| P8 | **Small blast radius** | A crashed sandbox host affects only its sessions; those sessions are restored elsewhere from autosave |
| P9 | **Observable by default** | Every request carries a trace id from the browser through Kafka to the grader |
| P10 | **Boring technology where possible** | PostgreSQL, Kafka, Docker and Spring. New technology appears only where it is needed (gVisor, share groups) |

---

## 3. Control plane and data plane

| | Control plane | Data plane |
|---|---|---|
| Runs | Spring Boot services, gateways, Kafka, databases | Docker + gVisor containers holding candidate code; the node agent; grader workers |
| Trust | Trusted code, holds credentials | Untrusted code, **no credentials inside containers** |
| Scaling signal | Requests per second, CPU | Active sessions (memory), grading queue lag |
| Failure impact | Feature unavailable | One user's sandbox or one grading attempt |
| Network | Private subnets, reachable through the load balancer | Separate private subnet; containers have **no** network route at all |

The **node agent** (`sandbox-node-agent`) is the bridge. It is trusted control-plane code that runs on each sandbox host, *outside* the containers. It accepts commands only over mutual TLS (mTLS) from `workspace-service`, `stream-gateway` and `preview-proxy`. See [03 §2](03_sandbox_runtime.md).

---

## 4. Service catalog

| Service | Port | Responsibility | Owns (data) | Style | Phase |
|---|---|---|---|---|---|
| `edge-gateway` | 8080 | Public API entry. Backend-for-Frontend (BFF): runs the login, keeps tokens in a Redis-backed session, relays them to services, CSRF protection, rate limits, routing | HTTP sessions (Redis) | Spring Cloud Gateway (WebFlux) | 0 |
| `identity-service` | 9000 | OAuth2 Authorization Server + OpenID Connect provider. Federates GitHub/Google logins, stores users and roles, issues JWTs, client-credentials tokens for services | users, identities, roles, OAuth2 clients | Spring Security 7 Authorization Server | 1 |
| `challenge-service` | 8081 | Catalog of challenges, immutable versions, stack variants, manifests, publishing | challenges, versions, stacks | Spring MVC + JPA | 0 |
| `assessment-service` | 8082 | Sessions (practice, timed, contest, assessment), timer, deadline, expiry job, contests, registrations | sessions, contests | Spring MVC + JPA | 1 |
| `workspace-service` | 8083 | Sandbox orchestration: placement on hosts, warm pools, file API, snapshots, reconciliation, stream tickets, preview tokens | sandboxes, nodes, routes | Spring MVC + JPA, virtual threads | 1 |
| `submission-service` | 8084 | Submit API, the submission saga, grading jobs, scoring, results, per-submission progress stream (SSE) | submissions, test results | Spring MVC + JPA + Kafka | 2 |
| `leaderboard-service` | 8085 | Live contest rankings, freeze, final standings | rankings (Redis), standings (PostgreSQL) | Spring MVC + Redis | 5 |
| `activity-service` | 8086 | Ingest editor, terminal and test-run activity; timeline playback; integrity signals | activity events (MongoDB) | Spring MVC + MongoDB + Kafka | 5 |
| `ai-assistant-service` | 8087 | Scoped AI tutor: per-challenge policy, workspace-only tools, budgets, transcripts | chats, usage | Spring AI (Ollama; Claude later, [ADR-036](10_decisions.md)) | 5 |
| `notification-service` | 8088 | Email (SES) and in-app notifications, user notification stream (SSE) | notifications, preferences | Spring MVC + Kafka | 5 |
| `stream-gateway` | 8090 | WebSocket endpoint for terminals, file-change events and test output. Proxies to node agents | none (connection state only) | Spring WebFlux | 1 |
| `preview-proxy` | 8091 | Serves live previews on capability subdomains of a separate domain | none | Spring WebFlux | 4 |
| `sandbox-node-agent` | 7070 | On each sandbox host: creates and destroys containers, files, terminals, autosave, snapshots, preview forwarding | local state only | Spring Boot, docker-java, virtual threads | 1 |
| `grader-worker` | 8092 | On each grader host: takes grading jobs, builds clean rooms, runs hidden tests, reports results | none | Spring Boot, Kafka share consumer | 2 |
| `config-server` | 8888 | Central configuration from a Git repo (no secrets) | config repo | Spring Cloud Config | 0 |
| `discovery-server` | 8761 | Service registry | registry (memory) | Eureka | 0 |

Port 8092 on `grader-worker` serves only actuator (health and metrics). Internet-facing services, and the node agent (whose API requires mTLS), keep actuator on a separate management port that is never routed publicly:

| Service | Management port |
|---|---|
| `edge-gateway` | 9080 |
| `identity-service` | 9001 |
| `stream-gateway` | 9190 |
| `preview-proxy` | 9191 |
| `sandbox-node-agent` | 7071 (its API on 7070 requires mTLS) |

`workspace-service` also listens on **8483** with mTLS, only for node agents' heartbeats ([03 §16](03_sandbox_runtime.md)). Locally, both directions use plain HTTP with a shared secret, and heartbeats go to 8083 ([ADR-025](10_decisions.md)).

### 4.1 Why these boundaries?

A service boundary costs a network hop, a deployment and an on-call surface. Each split here has a concrete reason:

| Split | Reason |
|---|---|
| `assessment` ≠ `workspace` | A session (business object: timer, rules) lives for hours and must survive many sandboxes (suspend, host failure, restore). A sandbox is infrastructure. Different scaling, different failure modes |
| `workspace` ≠ `submission` | Submissions need durable, auditable state and a saga. Workspace operations are high-frequency (file saves) and latency-sensitive |
| `submission` ≠ `grader-worker` | Graders run untrusted code on separate, disposable (Spot) hosts. They must hold no database credentials |
| `stream-gateway` ≠ `workspace` | Thousands of long-lived WebSockets need a non-blocking runtime (WebFlux). The rest of the system is simpler as blocking MVC with virtual threads |
| `preview-proxy` separate | Serves candidate-controlled content on a different domain. It must be impossible to reach anything else through it |
| `identity` separate | The most security-sensitive code; changes rarely; must be up for anything else to work |
| `activity` separate | Write-heavy, append-only, different database (MongoDB), different retention |
| `ai-assistant` separate | Calls an external paid API, needs budgets, and must fail without affecting the IDE |

### 4.2 Services you could merge (and when)

If running 16 deployables is too much while you learn, these merges are safe because the boundaries stay as packages:

- `notification-service` into `submission-service` (until there are more notification types);
- `leaderboard-service` into `assessment-service` (until contests are busy);
- `config-server` and `discovery-server`: replace with environment variables and fixed URLs locally (see [07 §13](07_infrastructure_and_deployment.md)).

Do **not** merge `grader-worker`, `sandbox-node-agent`, `preview-proxy` or `identity-service` into anything. Those are *security* boundaries, not just code boundaries.

---

## 5. Data ownership

```mermaid
flowchart TB
    subgraph PG["PostgreSQL 18 (one RDS instance, one database per service)"]
        idb[(identity)]
        cdb[(challenge)]
        adb[(assessment)]
        wdb[(workspace)]
        sdb[(submission)]
        ldb[(leaderboard)]
        ndb[(notification)]
        aidb[(ai)]
    end
    R[(Valkey / Redis)]
    M[(MongoDB)]
    S3[(S3 buckets)]
    K[[Kafka]]

    identity-service --> idb
    challenge-service --> cdb
    assessment-service --> adb
    workspace-service --> wdb
    submission-service --> sdb
    leaderboard-service --> ldb
    notification-service --> ndb
    ai-assistant-service --> aidb
    activity-service --> M
    edge-gateway --> R
    workspace-service --> R
    leaderboard-service --> R
    sandbox-node-agent --> S3
    grader-worker --> S3
    challenge-service --> S3
```

Rules:

1. A service connects **only** to its own database, using its own database user. Grants make this a hard rule, not a convention ([05 §1](05_data_and_apis.md)).
2. Another service's data is read through that service's API, or kept as a local read model built from its events. Example: `submission-service` caches each challenge version's scoring weights. It gets them from `challenge-service` once and keeps them forever, because published versions never change.
3. Identifiers cross boundaries; foreign keys do not. `submissions.session_id` is a UUID, not a foreign key to another database.
4. Large blobs (workspaces, archives, logs) live in S3. Databases store keys and hashes.

---

## 6. Container view

```mermaid
flowchart LR
    B[Browser SPA]
    CF[CloudFront<br/>app.devassess.example]
    ALB[Application Load Balancer]
    B -->|HTTPS| CF
    CF -->|/api, /oauth2, /login| ALB
    B -->|wss ws.devassess.example| ALB
    B -->|https token.preview.devassess-usercontent.example| ALB
    B -->|https auth.devassess.example| ALB

    subgraph App["App hosts (private subnets)"]
        GW[edge-gateway]
        ID[identity-service]
        CH[challenge-service]
        AS[assessment-service]
        WS[workspace-service]
        SU[submission-service]
        LB[leaderboard-service]
        AC[activity-service]
        AI[ai-assistant-service]
        NO[notification-service]
        SG[stream-gateway]
        PP[preview-proxy]
        CFG[config-server]
        EU[discovery-server]
    end
    ALB --> GW
    ALB --> ID
    ALB --> SG
    ALB --> PP

    subgraph Sandbox["Sandbox hosts (isolated subnet)"]
        NA[sandbox-node-agent]
        SBX[[gVisor containers]]
        NA --> SBX
    end
    subgraph Grader["Grader hosts (Spot)"]
        GWK[grader-worker]
        CR[[clean-room containers]]
        GWK --> CR
    end

    GW --> CH & AS & WS & SU & LB & AC & AI & NO
    WS -->|mTLS| NA
    SG -->|mTLS WebSocket| NA
    PP -->|mTLS| NA
    KAF[[Kafka]]
    SU --> KAF --> GWK
    GWK --> KAF
```

---

## 7. How services talk

### 7.1 The three styles

| Style | Used for | Technology | Rules |
|---|---|---|---|
| **Synchronous request/response** | Questions that need an answer now: "may I submit?", "start a snapshot", "read this file" | HTTP/JSON. Spring HTTP interface clients (`@HttpExchange`), Eureka + Spring Cloud LoadBalancer | Timeout on every call; at most **two** hops deep behind the gateway; retry only idempotent calls |
| **Asynchronous events** | Facts other services react to: `SessionExpired`, `SubmissionGraded` | Kafka, transactional outbox | Consumers are idempotent; events are versioned; never call back to the producer to "get the rest" of an event |
| **Streams to the browser** | Terminal bytes, file-change events, grading progress, notifications | WebSocket (`stream-gateway`), Server-Sent Events (submission and notification services) | Authenticated once at connect; reconnect with resume |

A short way to remember it: **commands and queries are calls; facts are events.**

### 7.2 Service-to-service calls in code

Spring Framework 7 *HTTP interface clients* replace Feign in this design ([ADR-015](10_decisions.md)). You declare an interface; Spring generates the client:

```java
@HttpExchange("/internal/v1/sessions")
@ClientRegistrationId("rj-internal")           // Spring Security 7.2: attach a client-credentials token
public interface AssessmentClient {

    @PostExchange("/{sessionId}/submission-permits")
    SubmissionPermit requestPermit(@PathVariable UUID sessionId, @RequestBody PermitRequest request);
}

@Configuration
@ImportHttpServices(group = "assessment-service", types = AssessmentClient.class)
class HttpClientsConfig {

    @Bean   // client_credentials works outside a web request with this manager
    OAuth2AuthorizedClientManager clientManager(ClientRegistrationRepository registrations,
                                                OAuth2AuthorizedClientService clients) {
        return new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clients);
    }

    @Bean   // reads @ClientRegistrationId and adds the Bearer token
    OAuth2RestClientHttpServiceGroupConfigurer oauth2Groups(OAuth2AuthorizedClientManager manager) {
        return OAuth2RestClientHttpServiceGroupConfigurer.from(manager);
    }
}
```

The group is named after the Eureka service id. Spring Cloud Commons 5.1 adds client-side load balancing to HTTP service groups (`LoadBalancerRestClientHttpServiceGroupConfigurer`). Check the Spring Cloud reference for how it builds the base URL. Timeouts are set per group:

```yaml
spring:
  http:
    serviceclient:
      assessment-service:
        connect-timeout: 1s
        read-timeout: 2s
  security:
    oauth2:
      client:
        registration:
          rj-internal:
            provider: rj
            client-id: submission-service
            client-secret: ${RJ_CLIENT_SECRET}        # from AWS Secrets Manager
            authorization-grant-type: client_credentials
            scope: assessment.permits,workspace.snapshots
        provider:
          rj:
            token-uri: https://identity.internal.devassess.example/oauth2/token   # private DNS, see 07 §6
```

### 7.3 Timeouts, retries and circuit breakers

Every synchronous call has all three ([Resilience4j](../NOTES/leacture/26_microservices.md), part 26 §14):

| Call | Timeout | Retries | Circuit breaker | When open |
|---|---|---|---|---|
| submission → assessment (permit) | 2 s | 0 (not idempotent without its key) | yes | "Submit is temporarily unavailable, your work is saved" |
| submission → workspace (snapshot) | 30 s | 2 with the same `snapshotRequestId` (idempotent) | yes | final: fall back to the last autosave; practice: ask to retry |
| workspace → node agent (file read/write) | 3 s | 1 for reads | per node | mark node suspect; IDE shows "reconnecting" |
| gateway → any service | 10 s (60 s for snapshot routes) | 0 | per route | 503 with a Problem Details body |
| ai-assistant → Claude API | 60 s streaming idle timeout | SDK default (2) | yes | "Assistant unavailable" |

Rules of thumb:

- Retry only idempotent operations, with exponential backoff and jitter.
- Never retry at more than one layer. Retries multiply: 3 layers × 3 retries = 27 attempts.
- Timeouts shrink as you go deeper: the outer layer waits longer than the inner one.

### 7.4 Who is calling? (identity propagation)

```mermaid
sequenceDiagram
    participant B as Browser
    participant GW as edge-gateway
    participant SU as submission-service
    participant AS as assessment-service
    B->>GW: POST /api/v1/sessions/{id}/submissions (cookie RJSESSION + X-XSRF-TOKEN)
    GW->>GW: load OAuth2 tokens from Redis session, refresh if needed
    GW->>SU: same request + Authorization Bearer user JWT (TokenRelay)
    SU->>SU: validate JWT, sub = userId, roles
    SU->>AS: POST /internal/v1/sessions/{id}/submission-permits {userId}<br/>Bearer service JWT (client credentials, scope assessment.permits)
    AS->>AS: check scope, then check the session belongs to userId
```

- The **user's** token travels only from the gateway to the first service.
- Deeper calls use the calling **service's** own token, and pass the user id explicitly in the request body. This makes audits clear: "submission-service asked for a permit on behalf of user X".
- Internal endpoints live under `/internal/**`. The gateway never routes that prefix, and each internal endpoint requires a specific scope.

---

## 8. Key flows

### 8.1 Sign in (BFF pattern)

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant GW as edge-gateway
    participant ID as identity-service
    participant GH as GitHub
    B->>GW: GET /oauth2/authorization/rj
    GW-->>B: 302 to auth.devassess.example/oauth2/authorize (PKCE, state)
    B->>ID: GET /oauth2/authorize
    ID-->>B: login page: "Continue with GitHub / Google"
    B->>GH: authorize DevAssess
    GH-->>B: 302 back to identity-service with code
    B->>ID: GET /login/oauth2/code/github?code=...
    ID->>GH: exchange code, read profile and verified email
    ID->>ID: find or create user (just-in-time), link identity
    ID-->>B: 302 to GW /login/oauth2/code/rj?code=...
    B->>GW: GET /login/oauth2/code/rj?code=...
    GW->>ID: POST /oauth2/token (code + PKCE verifier + client secret)
    ID-->>GW: access JWT (10 min), refresh token (rotating), ID token
    GW->>GW: store tokens in Redis session
    GW-->>B: 302 to / + Set-Cookie RJSESSION (HttpOnly, Secure, SameSite=Lax) + XSRF-TOKEN cookie
```

The browser never sees a token. Its only credential is an `HttpOnly` cookie that JavaScript cannot read, so an XSS bug cannot steal it ([ADR-012](10_decisions.md)).

### 8.2 Start a session

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant AS as assessment-service
    participant K as Kafka
    participant WS as workspace-service
    participant DB as workspace DB
    participant R as Redis
    participant NA as node agent
    B->>AS: POST /api/v1/sessions {challengeSlug, stackProfile, mode}
    AS->>AS: check rules, insert session PROVISIONING + outbox SessionCreated (one transaction)
    AS-->>B: 201 {sessionId, status: PROVISIONING}
    AS->>K: SessionCreated (outbox relay)
    K->>WS: SessionCreated
    alt warm sandbox available
        WS->>DB: claim a WARM sandbox (FOR UPDATE SKIP LOCKED)
        WS->>NA: POST /v1/sandboxes/{id}/hydrate (starter archive, sha256)
        NA->>NA: unpack starter into the host directory, chown 10001
    else no warm sandbox
        WS->>WS: choose a node (capacity, image cached, least loaded)
        WS->>NA: POST /v1/sandboxes (image digest, limits)
        NA->>NA: docker create + start under runsc, then hydrate
    end
    NA-->>WS: ready
    WS->>R: SET route:sbx:{sandboxId}
    WS->>K: SandboxReady {sessionId, sandboxId}
    K->>AS: SandboxReady
    AS->>AS: ACTIVE, started_at = now(), deadline_at = now() + limit
    B->>AS: GET /api/v1/sessions/{id} (polls every 1 s while PROVISIONING)
    AS-->>B: ACTIVE, deadline, serverTime
    B->>WS: POST /api/v1/sessions/{id}/stream-tickets
    WS-->>B: {ticket, url: wss://ws.devassess.example/v1/stream}
```

Points to notice:

- **The timer starts at `SandboxReady`, not at the click.** If provisioning fails, the session goes to `FAILED` and no time is used.
- The browser polls only during provisioning (a few seconds). After that, everything streams.
- Provisioning is driven by an **event**, not a synchronous call. A temporary `workspace-service` outage therefore delays starts instead of failing them.

### 8.3 Terminal and file editing

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser (xterm.js, Monaco)
    participant SG as stream-gateway
    participant R as Redis
    participant NA as node agent
    participant GW as edge-gateway
    participant WS as workspace-service
    B->>SG: WebSocket connect wss://ws.devassess.example/v1/stream (Origin checked)
    B->>SG: first frame {type: auth, ticket}
    SG->>R: GETDEL ws:ticket:{ticket}
    R-->>SG: {userId, sessionId, sandboxId}
    SG->>R: GET route:sbx:{sandboxId}
    SG->>NA: mTLS WebSocket /v1/sandboxes/{id}/stream
    B->>SG: term.open {termId: 1, cols: 120, rows: 30}
    SG->>NA: term.open
    NA->>NA: docker exec -it (uid 10001) tmux new-session -A -s t1
    B-->>NA: keystrokes and output flow both ways (binary frames)
    Note over B,NA: File saves use REST, not the WebSocket
    B->>GW: PUT /api/v1/sessions/{id}/files/src/main/App.java (If-Match: hash)
    GW->>WS: relay
    WS->>NA: PUT /v1/sandboxes/{id}/files/... (safe path walk, no symlinks)
    NA-->>WS: 200 {hash}
    NA->>SG: files.changed (inotify, debounced 200 ms)
    SG-->>B: files.changed (other tabs and the tree refresh)
```

- **tmux** inside the container keeps terminals and running processes alive when the WebSocket drops. Reconnecting re-attaches to the same tmux session, with scrollback. This is how FR-11 (reconnect) and FR-14 (one tab controls the session) work.
- File saves go over REST so they get the same authentication, auditing and idempotency as every other write. The WebSocket carries only streams.
- Path safety (no symbolic-link tricks against the host) is covered in [03 §8](03_sandbox_runtime.md).

### 8.4 Run the visible tests

1. Browser: `POST /api/v1/sessions/{id}/visible-tests:run` → `workspace-service` → node agent → `202 {runId}`.
2. The agent runs the stack profile's test command in a dedicated exec, not in the user's terminal. Example: `mvn -o -q test -Dtest='**/visible/**'`.
3. Output streams to the browser as `test.output` frames through `stream-gateway`.
4. When the command ends, the agent parses the JUnit XML reports under `/workspace/.rj/reports`, then sends `test.result {passed, failed, tests: [...]}`.
5. The run is also recorded as an activity event (`VisibleTestsRun`) for the timeline.

Visible results are feedback only. They **never** affect the score.

### 8.5 Submit and grade

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant SU as submission-service
    participant AS as assessment-service
    participant WS as workspace-service
    participant NA as node agent
    participant S3 as S3
    participant K as Kafka
    participant GR as grader-worker
    B->>SU: POST /api/v1/sessions/{id}/submissions {kind: FINAL}<br/>Idempotency-Key: k-123
    SU->>SU: idempotency check (user, key)
    SU->>AS: request permit (FINAL)
    AS->>AS: UPDATE sessions SET status = SUBMITTING WHERE id = ? AND status = ACTIVE
    AS-->>SU: permit {challengeVersionId, stackProfile}
    SU->>SU: insert submission SNAPSHOTTING (id = UUIDv7 made in Java)
    Note over SU: files, image and rules of the challenge: GET /internal/v1/challenge-versions/{id}/grading
    SU->>WS: POST /internal/v1/sandboxes/by-session/{sid}/snapshots {requestId = submissionId, freeze, strict}
    WS->>NA: snapshot
    NA->>NA: freeze container, tar.zst of /workspace (excludes), sha256
    NA->>S3: PUT workspaces/submissions/{submissionId}.tar.zst
    NA-->>WS: {key, sha256, bytes}
    WS-->>SU: snapshot info
    SU->>SU: one transaction: submission QUEUED + outbox GradingJobRequested
    SU-->>B: 202 {submissionId, status: QUEUED}
    B->>SU: GET /api/v1/submissions/{id}/events (SSE)
    SU->>K: grading.jobs.v1 (outbox relay)
    K->>GR: job (share group "graders")
    GR->>K: GradingStarted
    GR->>GR: clean room: pristine starter + allowed files + hidden tests, run, parse JUnit XML
    GR->>K: GradingCompleted {tests[]}
    GR->>K: acknowledge job
    K->>SU: GradingCompleted
    SU->>SU: score with weights, submission GRADED + outbox SubmissionGraded
    SU-->>B: SSE: graded, score per category
    K->>AS: SubmissionAccepted (FINAL: session COMPLETED, already when the files are stored)
```

Why this order?

- The snapshot is in S3 **before** the API answers `202`. "Accepted" therefore means "your work is safe", even if every grader is down. Grading can always happen later.
- `QUEUED` and the job event are written in **one** transaction (outbox), so a crash cannot leave a queued submission without a job.
- If the snapshot fails for now, the answer is `503 SUBMISSION_DELAYED`, not `202`. The reconciler goes on, and a request with the same `Idempotency-Key` continues the same submission.
- The grader writes no database. It reads the job, reads S3 and publishes a result. Grader hosts can therefore be cheap Spot machines that disappear at any time ([04 §13](04_grading_engine.md)).

### 8.6 Timer expiry and auto-submit

The candidate may have closed the laptop. The server still submits.

```mermaid
sequenceDiagram
    autonumber
    participant J as assessment-service expiry job
    participant DB as assessment DB
    participant K as Kafka
    participant SU as submission-service
    participant WS as workspace-service
    loop every 5 seconds, on every instance
        J->>DB: SELECT ... WHERE status = 'ACTIVE' AND deadline_at < now() - interval '10 seconds'<br/>ORDER BY deadline_at LIMIT 50 FOR UPDATE SKIP LOCKED
        J->>DB: UPDATE status = 'EXPIRING' + outbox SessionExpired (same transaction)
    end
    K->>SU: SessionExpired
    SU->>SU: create FINAL submission, source AUTO_EXPIRY (unique index: one FINAL per session)
    SU->>WS: snapshot (freeze first, so no more edits)
    alt sandbox alive
        WS-->>SU: fresh snapshot
    else sandbox lost or suspended
        WS-->>SU: archive built from the latest autosave manifest
    end
    SU->>K: GradingJobRequested
    Note over SU: from here the flow is the same as 8.5
```

Details that make this correct:

- `FOR UPDATE SKIP LOCKED` lets every `assessment-service` instance run the job safely. Each row is claimed by exactly one instance; no ShedLock is needed.
- **10-second grace** covers clock skew and the last in-flight file save. The browser locks the editor at the deadline and flushes pending saves a few seconds before it.
- If the candidate pressed **Submit** in the same second, the partial unique index `one_final_per_session` rejects the second FINAL. Exactly one wins; the other request gets `409`, and the page shows the winner.
- `time_credit_seconds` extends the deadline if *the platform* lost the sandbox (see 8.8). Infrastructure failures never cost the candidate time.

### 8.7 Idle suspend and resume (practice only)

1. The node agent reports in its heartbeat for how long each sandbox has been idle. An open editor counts as activity.
2. The `workspace-service` reconciler finds practice sandboxes with no activity for 20 minutes and no open connection.
3. Suspend: freeze the container → final autosave to S3 → remove the container and the host directory → state `SUSPENDED`. If the autosave fails, nothing is deleted and the next attempt follows. The session itself stays `ACTIVE`; practice sessions have no deadline.
4. Resume: the browser opens the session → `POST workspace:resume` → a new sandbox with a new id, warm if possible ([ADR-033](10_decisions.md)) → the agent restores the files from the latest manifest → `READY`. The candidate sees "Restoring your workspace…" for about 3–5 s.

Timed sessions are **never** suspended. Their clock is running, so the sandbox stays up until the session ends.

### 8.8 Sandbox host failure

```mermaid
sequenceDiagram
    autonumber
    participant NA as node agent (host 7)
    participant WS as workspace-service reconciler
    participant DB as workspace DB
    participant K as Kafka
    participant NA2 as node agent (host 3)
    participant AS as assessment-service
    NA--xWS: heartbeats stop
    WS->>WS: no heartbeat for 30 s, so the node is DOWN
    WS->>DB: sandboxes on host 7 become LOST
    WS->>K: SandboxLost {sessionId, lostAt}
    K->>AS: SandboxLost (timed session: pause the clock)
    loop each LOST sandbox with an active session
        WS->>DB: new sandbox, marked as a continuation
        WS->>NA2: create + restore from the latest autosave manifest
        NA2-->>WS: ready
        WS->>K: SandboxRestored {sessionId, downtimeSeconds}
        K->>AS: add downtimeSeconds to time_credit_seconds, move deadline
    end
    Note over NA: if host 7 comes back, its containers are orphans and the reconciler destroys them
```

The candidate loses at most 30 seconds of edits (the autosave interval) and **no** time: the clock stands still until the workspace is back, for at most 15 minutes. The IDE shows a banner: "Your workspace moved to a new machine. Edits after 10:42:15 may be missing."

A heartbeat can also be missing because `workspace-service` itself was away. After its start it therefore listens for 40 seconds before it calls any node `DOWN`.

### 8.9 Contest leaderboard update

1. `SubmissionGraded` (with `contestId`) → `leaderboard-service`.
2. Store the result in PostgreSQL `contest_submissions` (source of truth). Calculate the total of this user again and write it into the Redis sorted sets with the composite score ([05 §4](05_data_and_apis.md)).
3. `lb:{contestId}:live` gets every result. The public set `lb:{contestId}` gets only submissions made before the freeze, so the public view stops changing ([ADR-034](10_decisions.md)).
4. Browsers **poll** `GET /api/v1/contests/{slug}/leaderboard` every 10 seconds. Responses are cached for 5 seconds and carry an `ETag`.

Polling a cached endpoint scales better than pushing to every browser, because 500 browsers × 1 request every 10 s is only 50 cheap requests per second. It is also simpler to operate. Pushing is kept for *personal* events: your own result, the start of your contest, your final place.

**The end.** `assessment-service` ends the contest on time and publishes `ContestEnded`. The open sessions expire and submit by themselves (§8.6). When none is open any more, `ContestClosed` says how many submissions were accepted. `leaderboard-service` waits for all their results, stores `final_standings`, and publishes `ContestFinalized` and one `SendNotification` per participant.

---

## 9. State machines

### 9.1 Session (owned by `assessment-service`)

```mermaid
stateDiagram-v2
    [*] --> PROVISIONING : POST /sessions
    PROVISIONING --> ACTIVE : SandboxReady (timer starts)
    PROVISIONING --> FAILED : provisioning failed or timed out (3 min)
    ACTIVE --> SUBMITTING : final submit permit
    SUBMITTING --> COMPLETED : snapshot stored
    SUBMITTING --> ACTIVE : snapshot failed and time remains
    ACTIVE --> EXPIRING : deadline + grace passed
    EXPIRING --> COMPLETED : auto-submission stored
    ACTIVE --> COMPLETED : practice "End session"
    ACTIVE --> ABANDONED : practice, no activity for 7 days
    COMPLETED --> [*]
    FAILED --> [*]
    ABANDONED --> [*]
```

Transitions are **guarded SQL updates**, for example:

```sql
UPDATE sessions
   SET status = 'SUBMITTING', version = version + 1
 WHERE id = :id AND status = 'ACTIVE' AND user_id = :userId
```

If the update changes 0 rows, the transition was not allowed (wrong state, or a concurrent request won). There is no read-then-write race. A state-machine library is unnecessary here ([ADR-020](10_decisions.md)).

### 9.2 Sandbox (owned by `workspace-service`)

```mermaid
stateDiagram-v2
    [*] --> WARM : pool manager creates
    [*] --> CREATING : cold start
    WARM --> HYDRATING : claimed for a session
    CREATING --> HYDRATING : container running
    HYDRATING --> READY : files in place
    READY --> SUSPENDING : idle (practice)
    SUSPENDING --> SUSPENDED : saved to S3, container removed
    SUSPENDED --> DESTROYED : resumed as a new sandbox
    READY --> LOST : node DOWN, continued as a new sandbox
    LOST --> [*]
    READY --> DESTROYING : session ended
    DESTROYING --> DESTROYED
    CREATING --> FAILED
    HYDRATING --> FAILED
    DESTROYED --> [*]
    FAILED --> [*]
```

### 9.3 Submission (owned by `submission-service`)

```mermaid
stateDiagram-v2
    [*] --> SNAPSHOTTING
    SNAPSHOTTING --> QUEUED : archive in S3 + job in outbox
    SNAPSHOTTING --> REJECTED : archive invalid (too large, unsafe paths)
    QUEUED --> RUNNING : GradingStarted
    RUNNING --> GRADED : GradingCompleted
    RUNNING --> QUEUED : attempt failed (infrastructure), retry
    RUNNING --> FAILED : infrastructure failed 3 times (on-call alerted)
    GRADED --> QUEUED : admin re-grade (new attempt)
    FAILED --> QUEUED : admin re-grade after the fix
    GRADED --> [*]
    REJECTED --> [*]
    FAILED --> [*]
```

"Candidate code does not compile" is **not** `FAILED`. It is `GRADED` with score 0 and a visible build log. `FAILED` means *the platform* could not grade, which is our bug, not the candidate's.

### 9.4 Contest (owned by `assessment-service`)

```mermaid
stateDiagram-v2
    [*] --> SCHEDULED
    SCHEDULED --> RUNNING : start time
    SCHEDULED --> CANCELLED : by an admin
    RUNNING --> FROZEN : freeze time (optional)
    RUNNING --> ENDED : end time
    FROZEN --> ENDED : end time
    ENDED --> FINALIZED : ContestFinalized from leaderboard-service
    FINALIZED --> [*]
    CANCELLED --> [*]
```

A job changes the status some seconds after the time. Whether somebody may register or start a session is decided by the time itself, not by the status.

---

## 10. Reliable events: outbox and idempotent consumers

### 10.1 The problem

```java
@Transactional
void markGraded(...) {
    repository.save(submission);              // 1. database commit
    kafkaTemplate.send("submission.events.v1", event);  // 2. may fail after 1 succeeded
}
```

If step 2 fails (broker down, process killed), the database says GRADED but nobody hears about it. The leaderboard never updates. Sending first and saving second has the opposite bug: an event for a change that rolled back.

### 10.2 The transactional outbox

Write the event **into the same database, in the same transaction**. A relay publishes it afterwards.

```mermaid
flowchart LR
    subgraph TX["One database transaction"]
        A[UPDATE submissions] --- B[INSERT INTO outbox]
    end
    TX --> C[Outbox relay<br/>polls every 200 ms]
    C -->|acks=all, idempotent producer| D[[Kafka topic]]
    C -->|after the broker acks| E[UPDATE outbox SET published_at]
```

```java
@Transactional
public void markGraded(Submission s, GradingResult r) {
    s.grade(r);                                               // state change on the entity
    outbox.add(Event.of("SubmissionGraded", "submission", s.getId(),
                        "submission.events.v1", s.getSessionId().toString(),   // Kafka key
                        new SubmissionGradedV1(s.getId(), s.getSessionId(), s.getUserId(),
                                               s.getContestId(), s.getScore(), s.getMaxScore())));
}
```

The relay runs as a single leader per service (ShedLock 7.12), which keeps per-key order simple:

```java
@Scheduled(fixedDelay = 200)
@SchedulerLock(name = "outbox-relay", lockAtMostFor = "PT30S")
public void relay() {
    List<OutboxRow> batch = repo.findUnpublished(100);              // ORDER BY seq
    for (OutboxRow row : batch) {
        var record = new ProducerRecord<>(row.topic(), row.msgKey(), row.payload());
        row.headers().forEach((k, v) -> record.headers().add(k, v.getBytes(UTF_8)));  // traceparent
        kafka.send(record).join();                                   // wait for acks=all
        repo.markPublished(row.id());
    }
}
```

- If the relay crashes between `send` and `markPublished`, the event is sent **again** after restart. This is *at-least-once* delivery, so consumers must be idempotent (10.3).
- Published rows are deleted after 7 days by a cleanup job.
- The trace context (`traceparent`) is stored with the row and restored on publish, so a trace continues across the gap.
- Alternative: change data capture with Debezium reading the PostgreSQL write-ahead log. It is more moving parts; polling is enough at this scale ([ADR-005](10_decisions.md)).

### 10.3 Idempotent consumers

```java
@KafkaListener(topics = "submission.events.v1", groupId = "leaderboard-service")
@Transactional
public void on(EventEnvelope<SubmissionGradedV1> e) {
    if (processed.insertIfAbsent("leaderboard-service", e.eventId()) == 0) {
        return;                                   // seen before: skip silently
    }
    standings.applyGraded(e.data());              // same transaction as the processed_events row
}
```

`processed_events (consumer, event_id)` has a primary key. The insert and the side effect commit together, so a redelivered event is a no-op. When the side effect is in Redis (not the same transaction), make the operation itself idempotent instead. Example: "set best score = max(current, new)" gives the same result however many times it runs.

### 10.4 The event envelope

Every event on every topic has the same outer shape ([05 §7](05_data_and_apis.md)):

```json
{
  "eventId": "01938a6e-7f2c-7c1e-9d0a-2f6b8e4c1a77",
  "type": "SubmissionGraded",
  "version": 1,
  "occurredAt": "2027-03-14T10:15:30.123Z",
  "producer": "submission-service",
  "aggregateType": "submission",
  "aggregateId": "01938a6e-5b11-7f00-8c3e-0a1b2c3d4e5f",
  "data": { "...": "type-specific, versioned" }
}
```

The Kafka **key** is the id whose order matters: usually `sessionId`, so all events about one session stay in order in one partition.

---

## 11. The submission saga and its compensations

A *saga* is a business transaction that spans services and has no distributed lock. Each step commits locally. If a later step fails, earlier steps are undone by **compensating** actions. `submission-service` *orchestrates* this saga: one service owns the steps, which makes failures easy to reason about ([ADR-009](10_decisions.md)).

| Step | Service | Action | If it fails | Compensation |
|---|---|---|---|---|
| 1 | submission | Idempotency check, rate limit | 409 / 429 | none |
| 2 | assessment | Permit; FINAL: `ACTIVE → SUBMITTING` | 403 / 409 / 503 | none |
| 3 | submission | Insert `SNAPSHOTTING` | 500 | release permit: `SUBMITTING → ACTIVE` |
| 4 | workspace + agent | Snapshot to S3 | retry 2×, then fail | By the user: after 2 minutes `REJECTED` ("Please try again"), and a FINAL releases its permit. At expiry: after 10 minutes; from Phase 3 on, archive from the last autosave instead |
| 5 | submission | `QUEUED` + outbox job | 500 | the reconciler repeats step 4 (the same `requestId` gives the same archive) and then this step |
| 6 | grader | Grade | infrastructure error | the grader reports `GradingFailed`; submission-service sends a new attempt after 15 s, then 60 s; after 3 failed attempts → `FAILED` + alert. If the grader dies, Kafka gives the same attempt to another one |
| 7 | submission | Score, `GRADED` + outbox | consumer retries | idempotent by `(submissionId, attempt)` |

A **saga reconciler** runs every 2 seconds in `submission-service`. Every unfinished submission has a time, `next_attempt_at`, when somebody must look at it again. The reconciler claims due rows with `FOR UPDATE SKIP LOCKED` and pushes each one forward or compensates it. Combined with the outbox, this means no submission can be silently forgotten.

---

## 12. Failure modes and what the user sees

| Failure | Detection | Automatic response | What the user sees |
|---|---|---|---|
| A sandbox host dies | heartbeats stop (30 s) | restore sessions on other hosts from autosave; credit lost time | "Workspace moved, edits after HH:MM:SS may be missing" |
| The node agent restarts | heartbeat gap under 30 s | containers keep running (state is in Docker and on disk) | terminal reconnects (tmux keeps the session) |
| `stream-gateway` instance dies | ALB health check | browser reconnects to another instance with a new ticket | 1–3 s "Reconnecting…" |
| Kafka broker dies (1 of 3) | controller | partitions fail over; `acks=all`, `min.insync.replicas=2` | nothing |
| All graders down | consumer lag alert | jobs wait in Kafka; graders scale up again | "Grading delayed"; submissions are safe in S3 |
| RDS failover (Multi-AZ) | RDS event | 30–120 s of failed writes; clients retry | short "Please retry" on writes; timers unaffected (they are database timestamps) |
| Redis down | health check | gateway sessions lost (users sign in again); leaderboard serves the last PostgreSQL snapshot | sign in again |
| Claude API down / budget exhausted | circuit breaker | assistant disabled | "Assistant unavailable"; IDE unaffected |
| Config server down | startup check | running services keep their config; new instances use the last cached config | nothing |
| Eureka down | client cache | clients keep the last known registry | nothing for minutes; then degraded |
| A bad deploy | readiness probe, error-rate alert | rolling deploy stops; manual rollback | errors on a slice of traffic |
| Flaky hidden test | validation gate + statistics | challenge version flagged; re-grade after the fix | score changes after re-grade (with a notice) |

---

## 13. Scaling each service

| Service | State | Scale on | Typical (Phase 6) |
|---|---|---|---|
| edge-gateway | stateless (sessions in Redis) | CPU, requests | 2–3 |
| identity-service | stateless | CPU | 2 |
| challenge-service | stateless, cache-friendly | CPU | 2 |
| assessment-service | stateless | CPU | 2 |
| workspace-service | stateless (state in DB + Redis); reconciler runs on the ShedLock leader | file-op rate | 2–3 |
| submission-service | stateless; outbox relay runs on one leader | Kafka lag | 2 |
| stream-gateway | connections are sticky to an instance but disposable | open connections (about 5,000 per instance) | 2 |
| preview-proxy | stateless | bandwidth | 2 |
| leaderboard, activity, notification, ai-assistant | stateless | Kafka lag / requests | 1–2 each |
| sandbox hosts | **stateful** (live sessions) | reserved memory (scale out at 70%), scheduled for contests | 2 → 22 |
| grader hosts | stateless, disposable | `grading.jobs.v1` backlog + scheduled pre-scale | 1 → 16 |

Capacity numbers and formulas: [08 §8](08_operations.md).

---

## 14. Frontend architecture

**Stack:** React 19, Vite 8, TypeScript 7, Monaco (`monaco-editor` 0.58 via `@monaco-editor/react` 4.7), xterm.js (`@xterm/xterm` 6, `@xterm/addon-fit`), TanStack Query 5 for server state, react-resizable-panels 4 for the layout, React Router 8. It is a single-page app, served from S3 through CloudFront ([ADR-010](10_decisions.md)).

### 14.1 The IDE layout

```
┌───────────────────────────────────────────────────────────────────────────────┐
│ HUD: challenge title · ⏱ 47:12 (server time) · autosaved 10:42:15 · [Submit] │
├──────────────┬────────────────┬──────────────────────────────┬────────────────┤
│ Ticket       │ Files          │ Editor (Monaco tabs)          │ AI assistant   │
│ instructions │ ▸ src/main  M  │                               │ (drawer,       │
│ .md          │   App.java  M  │                               │  policy-aware) │
│ (rendered,   │   New.java  U  │                               │                │
│  sanitized)  │ ▸ pom.xml   🔒 │                               │                │
├──────────────┴────────────────┴──────────────────────────────┴────────────────┤
│ Bottom panel: [Terminal 1] [Terminal 2] [Tests] [Preview] [API tester]        │
└───────────────────────────────────────────────────────────────────────────────┘
```

- Badges: `M` modified (hash differs from the starter), `U` new, `🔒` not editable for grading. The padlock is a **hint**: grading ignores changes to those files ([04 §6](04_grading_engine.md)).
- The timer counts down from `deadline_at − serverTime`, both from the server. The client measures its clock offset once per minute. Editing the clock in the browser changes nothing.

### 14.2 Client state

| State | Where | Notes |
|---|---|---|
| Server data (session, submissions, catalog) | TanStack Query cache | refetch on focus; SSE events update the cache |
| Open files | Monaco models | save debounced 800 ms, on blur and before submit; `If-Match` hash detects conflicts with terminal edits |
| Stream connection | one WebSocket per tab | multiplexed channels; exponential backoff reconnect (0.5 s → 8 s); a new ticket per connect |
| Layout | `localStorage` | panel sizes, theme |

### 14.3 Conflict handling

When a file changes on disk (for example, `git checkout` in the terminal) while the editor buffer is unmodified, the editor reloads silently. If the buffer *is* modified, a banner offers **Keep mine / Take disk version / Compare**, the same choice VS Code gives.

---

## 15. Inside one service

Every Spring service follows the same package layout, close to hexagonal architecture ("ports and adapters"). It is a light version: no framework, just packages and rules.

```
submission-service/
└── src/main/java/dev/devassess/submission/
    ├── SubmissionApplication.java
    ├── api/                     # REST controllers, request/response records, Problem Details
    ├── app/                     # use cases: SubmitService, GradingResultHandler, SagaReconciler
    ├── domain/                  # Submission, SubmissionStatus, Score, rules (no Spring imports)
    ├── infra/
    │   ├── persistence/         # JPA entities/repositories, Flyway migrations in resources
    │   ├── messaging/           # Kafka listeners, outbox relay
    │   └── clients/             # @HttpExchange clients for other services
    └── config/                  # security, Kafka, clients, observability
```

Rules:

- `domain` has no Spring imports, so it can be unit-tested in milliseconds.
- `api` never talks to `infra` directly; it goes through `app`.
- Shared code (event envelope, error model, security defaults, outbox) lives in the `platform/` library modules ([09 §2](09_roadmap.md)). Business logic is **never** shared between services through a library.

---

## 16. The AI tutor (`ai-assistant-service`)

Locally, the tutor uses a small model in Ollama, and some rules of the policies are enforced by code ([ADR-036](10_decisions.md)). The Claude API stays the plan for production.

### 16.1 Request flow

1. `POST /api/v1/sessions/{id}/assistant/messages {text}` → gateway → `ai-assistant-service`.
2. Checks: the caller owns the session; the session is active and its AI policy is not `OFF` (asked from `assessment-service`); questions are left (counted in PostgreSQL).
3. The prompt is built from:
   - a **fixed** system prompt for the policy (byte-identical on every request, so prompt caching can reuse it);
   - the ticket, for `HINTS` and `FULL`;
   - the last 10 messages from `ai_messages`;
   - the question.
4. The model may call two **read-only** tools, `listFiles` and `readFile`. They call `workspace-service` internal APIs scoped to this session only.
5. The answer streams back to the browser over SSE: the events `reading` (a file), `text` and `done` (`failed`, `left`).
6. Recorded afterwards: the transcript (`ai_messages`), token usage (`ai_usage`), budget counters, and an `AI_EXCHANGE` activity event for the timeline.

### 16.2 Code sketch (Spring AI 2.1.1, as tested in part 24)

The real code is in `TutorService` and `WorkspaceTools`. It builds the memory from `ai_messages` instead of `ChatMemory`.

```java
@Service
class TutorService {

    private final ChatClient chat;
    private final WorkspaceReadClient workspace;              // @HttpExchange client, scope workspace.read

    TutorService(ChatClient.Builder builder, ChatMemory chatMemory, WorkspaceReadClient workspace) {
        this.chat = builder
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
        this.workspace = workspace;
    }

    Flux<String> answer(TutorContext ctx, String question) {
        return chat.prompt()
                .system(Policies.systemPrompt(ctx.policy()))   // fixed text per policy
                .user(question)
                .tools(new WorkspaceTools(workspace, ctx.sessionId()))
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, ctx.sessionId().toString()))
                .stream()
                .content();
    }
}

class WorkspaceTools {

    private final WorkspaceReadClient workspace;
    private final UUID sessionId;

    WorkspaceTools(WorkspaceReadClient workspace, UUID sessionId) {
        this.workspace = workspace;
        this.sessionId = sessionId;
    }

    @Tool(description = "List the files in the candidate's project")
    List<String> listFiles() {
        return workspace.tree(sessionId).paths();
    }

    @Tool(description = "Read one file of the candidate's project. The path is relative to the project root.")
    String readFile(String path) {
        return workspace.read(sessionId, path, 64 * 1024);     // size-limited; server validates the path
    }
}
```

For budgets you need token counts. Use `.stream().chatResponse()` instead of `.content()`, and read the usage from the last response's metadata.

### 16.3 Policies

| Policy | The tutor may | Allowed in |
|---|---|---|
| `OFF` | nothing (the endpoint returns 403 and the UI hides the drawer) | everything |
| `CONCEPTS` | explain language and framework concepts, link to documentation; no code about the task | assessments |
| `HINTS` | ask guiding questions, point to the area of the problem, short snippets (≤ 5 lines) | practice, contests |
| `FULL` | anything | practice only |

The wording lives in the system prompt, so it is a *soft* control. The hard controls: no task and no files for `CONCEPTS`, code cut after 5 lines for `CONCEPTS` and `HINTS`, per-mode limits, and the transcripts ([06 §9](06_security.md)).

### 16.4 Model, cost and budgets

Defaults:
- model: `claude-opus-5-5`, set in `spring.ai.anthropic.chat.model`;
- effort: Opus 5.5 defaults to `medium`, and plain chat often works well at `low`. Spring AI 2.1.1 exposes this through its `output-config` options.

A typical tutoring exchange is about 9,000 input tokens (system prompt, memory, one or two files read by tools) plus about 1,000 output tokens (answer and thinking). Prices are Anthropic list prices at the time of writing; check the current pricing page before you budget.

| Model | Price per million tokens (input / output) | ≈ cost per exchange | ≈ 30-message session |
|---|---|---|---|
| `claude-opus-5-5` (default) | $4 / $20 | $0.056 | $1.70 |
| `claude-sonnet-5-5` | $2 / $10 | $0.028 | $0.85 |
| `claude-haiku-5-5` | $0.10 / $0.50 | $0.0014 | $0.04 |

Switching models is a one-line configuration change. Whether a cheaper model teaches well enough is a product decision: measure it on real questions first.

**Budgets** (all configurable):

| Limit | Value |
|---|---|
| Messages per session | 30 |
| Messages per minute and person | 10 |
| Per-user daily spend (with a paid model) | $2 |
| Monthly platform alarm | $100 while learning |

When a budget runs out, the drawer says so; the IDE keeps working. Locally, Ollama answers (`spring-ai-starter-model-ollama`, part 25), so development costs nothing.
