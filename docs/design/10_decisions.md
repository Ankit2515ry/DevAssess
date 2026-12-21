# 10 · Architecture Decision Records

← [Back to the index](README.md)

An **Architecture Decision Record (ADR)** captures one important decision: the situation, what was decided, what it costs, and what else was considered. Records are never edited after acceptance. If a decision changes, add a new ADR that *supersedes* the old one. Then, a year from now, you can still see why things are the way they are.

All records below have the status **Accepted (December 2026)**.

| ADR | Decision |
|---|---|
| [001](#adr-001--microservices-introduced-in-phases) | Microservices, introduced in phases |
| [002](#adr-002--one-postgresql-instance-one-database-per-service) | One PostgreSQL instance, one database per service |
| [003](#adr-003--self-hosted-kafka-44-with-kraft-not-amazon-msk) | Self-hosted Kafka 4.4 with KRaft, not Amazon MSK |
| [004](#adr-004--grading-jobs-through-kafka-share-groups) | Grading jobs through Kafka share groups |
| [005](#adr-005--transactional-outbox-with-a-polling-relay) | Transactional outbox with a polling relay |
| [006](#adr-006--docker--gvisor-behind-a-sandboxprovider-interface) | Docker + gVisor behind a `SandboxProvider` interface |
| [007](#adr-007--the-node-agent-runs-on-the-host-not-in-the-sandbox) | The node agent runs on the host, not in the sandbox |
| [008](#adr-008--black-box-grading-first) | Black-box grading first |
| [009](#adr-009--an-orchestrated-saga-for-submissions) | An orchestrated saga for submissions |
| [010](#adr-010--a-react--vite-single-page-app-not-nextjs) | A React + Vite single-page app, not Next.js |
| [011](#adr-011--our-own-authorization-server-federated-sign-in-only) | Our own Authorization Server, federated sign-in only |
| [012](#adr-012--backend-for-frontend-tokens-never-reach-the-browser) | Backend-for-Frontend: tokens never reach the browser |
| [013](#adr-013--ec2--docker-compose--ansible-first-kubernetes-later) | EC2 + Docker Compose + Ansible first, Kubernetes later |
| [014](#adr-014--eureka-and-config-server-in-v1) | Eureka and Config Server in v1 |
| [015](#adr-015--http-interface-clients-instead-of-openfeign) | HTTP interface clients instead of OpenFeign |
| [016](#adr-016--mongodb-for-activity-data) | MongoDB for activity data |
| [017](#adr-017--redis-sorted-sets-for-live-leaderboards-postgresql-as-the-truth) | Redis sorted sets for live leaderboards, PostgreSQL as the truth |
| [018](#adr-018--content-addressed-autosave) | Content-addressed autosave |
| [019](#adr-019--previews-on-a-separate-registrable-domain) | Previews on a separate registrable domain |
| [020](#adr-020--state-machines-as-guarded-sql-updates) | State machines as guarded SQL updates |
| [021](#adr-021--uuidv7-primary-keys-generated-in-java) | UUIDv7 primary keys generated in Java |
| [022](#adr-022--rustfs-for-local-s3-s3mock-in-tests) | RustFS for local S3, S3Mock in tests |
| [023](#adr-023--the-outbox-arrives-in-phase-1) | The outbox arrives in Phase 1 |
| [024](#adr-024--the-local-node-agent-runs-without-root) | The local node agent runs without root |
| [025](#adr-025--a-shared-secret-instead-of-mtls-on-one-computer) | A shared secret instead of mTLS on one computer |
| [026](#adr-026--no-sandbox-network-until-live-previews) | No sandbox network until live previews |
| [027](#adr-027--challenges-stay-in-this-repository-until-phase-3) | Challenges stay in this repository until Phase 3 |
| [028](#adr-028--the-challenge-cli-is-a-client-of-the-platform) | The challenge CLI is a client of the platform |
| [029](#adr-029--one-grading-job-at-a-time-on-the-laptop) | One grading job at a time on the laptop |
| [030](#adr-030--idempotency-keys-in-postgresql-only) | Idempotency keys in PostgreSQL only |
| [031](#adr-031--everything-on-the-laptop-first-aws-last) | Everything on the laptop first, AWS last |
| [032](#adr-032--previews-through-a-tunnel-sandboxes-stay-without-a-network) | Previews through a tunnel, sandboxes stay without a network |
| [033](#adr-033--a-workspace-continues-in-a-new-sandbox) | A workspace continues in a new sandbox |
| [034](#adr-034--contest-rules-and-a-ranking-that-is-always-calculated) | Contest rules, and a ranking that is always calculated |
| [035](#adr-035--recordings-reviews-and-the-audit-log) | Recordings, reviews and the audit log |

---

## ADR-001 · Microservices, introduced in phases

**Context.** DevAssess has two goals: a production platform, and learning every topic in the notes ([01 §1](01_requirements.md)). A modular monolith would be cheaper to run and simpler to build. But the system has one real, hard boundary: the **control plane** (APIs, data) and the **data plane** (untrusted code in sandboxes and graders) differ in security, scaling and failure behaviour.

**Decision.** Build microservices along business capabilities ([02 §4](02_architecture.md)), but introduce them phase by phase: 4 services in Phase 0, 16 deployable units by Phase 5. Shared infrastructure code lives in `platform/` libraries; business logic is never shared.

**Consequences.**
- ✅ Practises discovery, gateways, events, sagas, per-service data and independent deploys, as in a real job.
- ✅ Sandbox and grading capacity scale independently of the API.
- ❌ More moving parts: distributed tracing, contract tests and careful versioning are mandatory, not optional.
- ❌ Higher fixed cost than a monolith ([08 §9](08_operations.md)).

**Alternatives.** A modular monolith plus separate sandbox and grader daemons. This is the best choice for a startup that only wants the product. The merge options in [02 §4.2](02_architecture.md) let you move toward it if the workload becomes too much.

---

## ADR-002 · One PostgreSQL instance, one database per service

**Context.** "Database per service" means each service owns its data, and nobody else reads its tables. It does not require a separate server per service. A Multi-AZ RDS instance costs about US$270 per month.

**Decision.** One RDS PostgreSQL 18 Multi-AZ instance. Each service has its own **database** and its own **user**, with privileges only on that database ([05 §1](05_data_and_apis.md)). No cross-database queries; data moves through APIs and events.

**Consequences.**
- ✅ Real ownership boundaries at a fraction of the cost.
- ✅ Splitting a busy service onto its own instance later is a dump, a restore and a configuration change.
- ❌ Shared fate: one bad query or an instance failure affects everyone. Mitigated by Multi-AZ, connection limits per user and Performance Insights.

**Alternatives.** One instance per service (expensive, more to operate); one shared schema (no boundaries at all).

---

## ADR-003 · Self-hosted Kafka 4.4 with KRaft, not Amazon MSK

**Context.** Grading needs share groups (KIP-932, production-ready since Kafka 4.2) for queue-style job delivery ([ADR-004](#adr-004--grading-jobs-through-kafka-share-groups)). At the time of writing, Amazon MSK Express brokers do not support KIP-932.

**Decision.** Run Apache Kafka 4.4 on three EC2 instances in KRaft combined mode, installed and configured with Ansible, with SASL_SSL, ACLs and replication factor 3 ([07 §4.3](07_infrastructure_and_deployment.md)).

**Consequences.**
- ✅ Share groups available now; full control over broker configuration.
- ✅ You learn Kafka operations: KRaft, rolling restarts, under-replicated partitions.
- ❌ You operate it yourself: upgrades, disks, certificates, monitoring.
- ❌ Combined mode is not recommended by Apache for critical deployments; dedicated controllers come later.

**Alternatives.** Amazon MSK: check the MSK documentation again before Phase 3. If it supports share groups by then, switching is a configuration change (bootstrap servers and authentication). Classic consumer groups on MSK are the fallback ([04 §11.4](04_grading_engine.md)).

---

## ADR-004 · Grading jobs through Kafka share groups

**Context.** Grading jobs take 30 seconds to 20 minutes. With classic consumer groups, parallelism is capped by the partition count, and one slow job blocks every record behind it in its partition.

**Decision.** Publish jobs to `grading.jobs.v1` and consume them with the share group `graders`: per-record acknowledgement (`acknowledge`, `release`, `reject`), lock renewal for long jobs, and as many consumers as there are slots ([04 §11](04_grading_engine.md)).

**Consequences.**
- ✅ Queue semantics without a second messaging system.
- ✅ Spot interruptions are clean: unfinished jobs are released and picked up elsewhere.
- ❌ A newer Kafka feature, with less community experience and tooling.
- ❌ Delivery is at least once, so result handling must be idempotent per `(submissionId, attempt)` (it is).

**Alternatives.** Amazon SQS would also be a good choice: visibility timeouts and per-message deletes are exactly the queue semantics needed. It was not chosen to keep one broker and to learn the newer Kafka model. The job publisher and consumer are small, so a later switch stays contained. Classic consumer groups are the fallback ([04 §11.4](04_grading_engine.md)). Redis Streams would mean another durability story.

---

## ADR-005 · Transactional outbox with a polling relay

**Context.** A service must change its database *and* publish an event. Doing both directly can lose the event, or publish an event for a change that was rolled back ([02 §10.1](02_architecture.md)).

**Decision.** Write events to an `outbox` table in the same transaction as the change. A relay, made leader-only by ShedLock, polls every 200 ms, publishes in id order and marks rows as published. Consumers deduplicate with `processed_events` ([02 §10](02_architecture.md)).

**Consequences.**
- ✅ No lost or phantom events; simple to understand and test.
- ✅ Kafka can be down without failing user requests.
- ❌ About 200 ms of extra latency, plus polling load (small at this scale).
- ❌ At-least-once delivery, so every consumer must be idempotent.

**Alternatives.** Change data capture with Debezium: lower latency and no polling, but it needs Kafka Connect and replication slots, which fill the disk if the connector stops. Reconsider above about 1,000 events per second.

---

## ADR-006 · Docker + gVisor behind a `SandboxProvider` interface

**Context.** Strangers run arbitrary code with a shell. Plain containers share the host kernel, so one kernel bug becomes a host escape.

**Decision.** Run sandboxes and graders with Docker using the gVisor runtime (`runsc`), which puts a user-space kernel between the code and the host. All runtime calls go through a `SandboxProvider` interface ([03 §3](03_sandbox_runtime.md)), plus the hardening in [03 §14](03_sandbox_runtime.md).

**Consequences.**
- ✅ A strong isolation layer with familiar Docker tooling and images.
- ✅ Swapping the runtime later (Firecracker, Kata Containers, a managed sandbox API) does not touch the rest of the system.
- ❌ gVisor slows I/O-heavy builds; measure, and size time limits accordingly.
- ❌ Locally on WSL2, gVisor may not work; the runc fallback is for development only ([03 §18](03_sandbox_runtime.md)).

**Alternatives.** Firecracker microVMs: stronger isolation and fast starts, but they need KVM, which means bare-metal or nested-virtualization instances, and much more operations work. Browser-side WebContainers: they cannot run Java or Python servers, and code running on the candidate's own machine cannot be trusted for grading.

---

## ADR-007 · The node agent runs on the host, not in the sandbox

**Context.** The research put a "runtime agent sidecar" inside the candidate's container. The candidate has a shell there and can kill, replace or impersonate it.

**Decision.** `sandbox-node-agent` is a systemd service on each sandbox host. It drives containers through the Docker API, reads workspace files from the host disk with race-free path handling, and accepts commands only over mTLS ([03 §2](03_sandbox_runtime.md)). `grader-worker` follows the same rule.

**Consequences.**
- ✅ No platform code or credentials inside any sandbox.
- ✅ Autosave, quotas and terminals keep working even when the candidate breaks their container.
- ❌ The agent is privileged, so it gets systemd hardening, a minimal API and its own tests.

**Alternatives.** A sidecar container (still on the sandbox network, and still needs credentials); a Kubernetes DaemonSet (the v2 form of this same decision, [07 §14](07_infrastructure_and_deployment.md)).

---

## ADR-008 · Black-box grading first

**Context.** In-process hidden tests (JUnit or pytest in the same JVM or process as the candidate's code) can be read, patched, short-circuited with `System.exit(0)`, or fooled by a forged report.

**Decision.** Prefer black-box grading: the candidate's app runs in one container, and grader-owned tests in another container call it over a private network ([04 §5](04_grading_engine.md)). In-process grading is allowed only with canaries, an expected test set and grader-owned configuration ([04 §7](04_grading_engine.md)).

**Consequences.**
- ✅ Tampering with the tests becomes impossible, not just hard.
- ✅ One HTTP test suite grades the Java, Python and Node versions of the same challenge.
- ❌ Only externally visible behaviour can be tested; unit-level checks need in-process mode.
- ❌ Slower: the app has to start before the tests run.

**Alternatives.** In-process tests only (simpler, but easier to cheat); static analysis only (cannot verify behaviour).

---

## ADR-009 · An orchestrated saga for submissions

**Context.** A submission crosses services: snapshot (workspace), permit (assessment), job (Kafka), grading (grader), result (submission). Each step can fail independently.

**Decision.** `submission-service` orchestrates the saga: it owns the state, calls or emits each step, and a reconciler retries stuck steps ([02 §11](02_architecture.md)).

**Consequences.**
- ✅ One place shows where every submission is and why. Failures are easy to reason about.
- ✅ Compensations are explicit ([02 §11](02_architecture.md)).
- ❌ The orchestrator knows about every participant.

**Alternatives.** Choreography (each service reacts to the previous event): looser coupling, but the overall flow is invisible, and debugging a stuck submission means reading five services' logs.

---

## ADR-010 · A React + Vite single-page app, not Next.js

**Context.** The IDE is a client-heavy application: editor, terminals, WebSockets, panels. Search engines do not need to index it.

**Decision.** A React + TypeScript SPA built with Vite, served as static files from S3 through CloudFront ([02 §14](02_architecture.md)).

**Consequences.**
- ✅ No Node server to run or scale; cheap, fast and cacheable.
- ✅ A clean split: the browser talks only to the gateway (BFF).
- ❌ Public marketing pages get no server-side rendering. Generate them statically if ever needed.

**Alternatives.** Next.js: server rendering and React Server Components add a runtime tier and complexity without benefit for an IDE.

---

## ADR-011 · Our own Authorization Server, federated sign-in only

**Context.** Buying identity (Amazon Cognito, Auth0, a hosted Keycloak) is often the right production choice. The learning goal favours building with Spring Authorization Server (parts 17–19). This is a case where the two goals pull apart ([01 §1](01_requirements.md)).

**Decision.** `identity-service` runs Spring Authorization Server. Users sign in **only** through GitHub or Google (OpenID Connect). There are no local passwords. The service issues our own JWTs, with roles, and client-credentials tokens for services ([06 §3](06_security.md)).

**Consequences.**
- ✅ Production-safe despite being self-built: no password database to leak, no reset flow to attack, and no credential stuffing.
- ✅ Full control over claims, scopes and token lifetimes; a deep learning exercise.
- ❌ We own key rotation, upgrades and the availability of a critical service.
- ❌ Enterprise SSO (SAML, per-organization identity providers) is extra work in Phase 7.

**Alternatives.** Amazon Cognito (cheap and managed, less flexible); Keycloak (powerful, heavy to operate); Auth0 (excellent, costly at scale).

---

## ADR-012 · Backend-for-Frontend: tokens never reach the browser

**Context.** Access tokens stored in JavaScript, whether in local storage or in memory, can be stolen by any XSS bug. An IDE that renders user-controlled content has a larger XSS surface than most apps.

**Decision.** `edge-gateway` is a BFF. It runs the OAuth2 login, keeps tokens in a server-side session (Valkey), gives the browser only an `HttpOnly`, `Secure`, `SameSite` session cookie, and relays tokens to services ([02 §8.1](02_architecture.md)).

**Consequences.**
- ✅ An XSS bug cannot steal tokens.
- ❌ The gateway becomes stateful (sessions in Valkey) and must enforce CSRF protection.
- ❌ WebSocket and SSE authentication goes through short-lived tickets ([05 §10](05_data_and_apis.md)).

**Alternatives.** A pure SPA with PKCE and tokens in memory: simpler, but tokens are exposed to scripts. Current OAuth guidance for browser apps recommends a BFF when possible.

---

## ADR-013 · EC2 + Docker Compose + Ansible first, Kubernetes later

**Context.** The notes cover EC2, Docker, Ansible, Terraform and Jenkins, not Kubernetes. Sandbox and grader hosts need privileged host control (gVisor, XFS quotas), which rules out Fargate.

**Decision.** v1 runs on EC2 Auto Scaling groups: Spring services as Compose containers on app hosts; host daemons as systemd services; everything configured by Ansible and provisioned by Terraform ([07](07_infrastructure_and_deployment.md)). v2 moves to EKS when the fleet grows ([07 §14](07_infrastructure_and_deployment.md)).

**Consequences.**
- ✅ Every layer is visible and debuggable with the tools you have learned.
- ✅ No Kubernetes control-plane cost or learning cliff in the first 24 weeks.
- ❌ Rolling deploys, service discovery and autoscaling are partly hand-built ([07 §11](07_infrastructure_and_deployment.md)).

**Alternatives.** Amazon ECS on EC2 (a fine middle ground); EKS from day one (the right end state, but too many new concepts at once).

---

## ADR-014 · Eureka and Config Server in v1

**Context.** Without Kubernetes, services need a way to find each other and to receive configuration. The notes teach Eureka and Spring Cloud Config (part 26).

**Decision.** Two `discovery-server` (Eureka) instances as peers, and two `config-server` instances backed by the `devassess-config` Git repository. Locally, static instances replace Eureka ([07 §13.4](07_infrastructure_and_deployment.md)).

**Consequences.**
- ✅ Client-side load balancing and dynamic membership, with no load balancer per service.
- ❌ Registry caches mean a stopped instance keeps receiving calls for up to about 30 s, unless it is marked `OUT_OF_SERVICE` first ([07 §11.1](07_infrastructure_and_deployment.md)).
- ❌ Two more services to keep highly available.

**Alternatives.** AWS Cloud Map, or an internal load balancer per service with Parameter Store for configuration. Both disappear in v2, where Kubernetes provides discovery and configuration.

---

## ADR-015 · HTTP interface clients instead of OpenFeign

**Context.** Services call each other over HTTP. The notes use OpenFeign (part 26 §9). Spring Cloud OpenFeign is feature-complete and in maintenance, and Spring Framework 7 has native declarative clients.

**Decision.** Use Spring Framework 7 **HTTP interface clients** (`@HttpExchange`, `@ImportHttpServices` groups) on `RestClient`. Spring Cloud adds load balancing and circuit breakers to the groups, and Spring Security adds OAuth2 client credentials (`@ClientRegistrationId`) ([02 §7.2](02_architecture.md)).

**Consequences.**
- ✅ First-party, maintained, and the same programming model as Feign.
- ✅ Per-group configuration of timeouts and base URLs through properties.
- ❌ Newer, with fewer examples online than Feign.

**Alternatives.** OpenFeign (works, but in maintenance); plain `RestClient` calls (more boilerplate).

---

## ADR-016 · MongoDB for activity data

**Context.** Contests and assessments record editor, terminal and test-run activity: many small append-only events, read back per session for playback, and deleted after a retention period.

**Decision.** `activity-service` stores events in MongoDB using the **bucket pattern**: one document per session, minute and part, with a TTL index on `expireAt` ([05 §3](05_data_and_apis.md)). MongoDB Atlas runs it.

**Consequences.**
- ✅ Keeps high-volume writes away from the transactional PostgreSQL instance.
- ✅ TTL deletion matches the retention rules ([06 §11](06_security.md)); flexible event shapes.
- ❌ One more data store, with its own backups, access control and monitoring.

**Alternatives.** Partitioned PostgreSQL tables with dropped partitions for retention, which would work well. MongoDB was chosen to apply part 21 in a place where it fits naturally.

---

## ADR-017 · Redis sorted sets for live leaderboards, PostgreSQL as the truth

**Context.** Contest rankings change constantly and are read by every participant every 10 seconds.

**Decision.** Valkey sorted sets hold live rankings, with a composite score encoding points and penalty ([05 §4](05_data_and_apis.md)). Final standings are computed from PostgreSQL and stored there. If Valkey loses data, the rankings are rebuilt from PostgreSQL.

**Consequences.**
- ✅ Rank, top N and neighbours in O(log n); polling is served from a 5-second cache.
- ✅ Valkey needs no backups ([08 §10](08_operations.md)).
- ❌ Two representations must agree. A recount job verifies them after every contest.

**Alternatives.** SQL window functions on every request (too slow at peak); materialized views (refresh lag and lock contention).

---

## ADR-018 · Content-addressed autosave

**Context.** A host can die at any moment. The target is at most 30 s of lost edits ([01 §5](01_requirements.md)), for hundreds of workspaces at once.

**Decision.** Every 30 s, the agent uploads only changed files, as blobs named by their SHA-256 (`sessions/{sid}/blobs/{sha256}`), plus a small manifest mapping paths to hashes. Unchanged starter files are referenced, not copied ([03 §12](03_sandbox_runtime.md)).

**Consequences.**
- ✅ Cheap incremental saves, built-in integrity checks and fast restores.
- ✅ The same mechanism serves suspend, resume and recovery.
- ❌ Old blobs need garbage collection (lifecycle rules plus a sweeper).

**Alternatives.** A full tarball every 30 s (too much data); EBS snapshots (per volume, slow, and many sandboxes share a volume); rsync to a central server (one more stateful system).

---

## ADR-019 · Previews on a separate registrable domain

**Context.** Live previews show HTML and JavaScript written by candidates. Served from our own domain, that content could attack the app (same-site requests, cookie tossing).

**Decision.** Previews live on `{token}.preview.devassess-usercontent.example`, a separate registrable domain. Each preview gets an unguessable capability subdomain, and `frame-ancestors` restricts embedding ([06 §6](06_security.md)).

**Consequences.**
- ✅ Candidate content is cross-site to the app: browsers isolate cookies and storage.
- ❌ A second domain and wildcard certificate to manage.

**Alternatives.** A subdomain of the main domain (same-site, unsafe); path-based previews (the same origin as the app, worst of all).

---

## ADR-020 · State machines as guarded SQL updates

**Context.** Sessions, sandboxes and submissions move through states, with concurrent actors such as the user, the expiry job and reconcilers ([02 §9](02_architecture.md)).

**Decision.** Each transition is one SQL statement: `UPDATE … SET state = :to WHERE id = :id AND state = :from`. The row count says whether this caller won. Allowed transitions are declared in an enum and covered by tests.

**Consequences.**
- ✅ No read-then-write races; no framework; easy to test.
- ❌ Transition rules live in code, not in a visual model, so keep the diagrams in [02 §9](02_architecture.md) current.

**Alternatives.** Spring Statemachine: a framework with its own persistence and concepts, which is more than these small machines need.

---

## ADR-021 · UUIDv7 primary keys generated in Java

**Context.** Ids are needed *before* insert: in the outbox event and in the S3 key of a snapshot, in the same step ([05 §1](05_data_and_apis.md)). Random UUIDv4 keys fragment B-tree indexes.

**Decision.** UUIDv7 keys (time-ordered), generated by Hibernate with `@UuidGenerator(style = VERSION_7)`. PostgreSQL 18's `uuidv7()` is used for rows created in SQL.

**Consequences.**
- ✅ Index-friendly inserts, no sequence round trip, globally unique across services.
- ✅ Ordering by id is roughly time order, which helps cursor pagination.
- ❌ Ids reveal their creation time. Never use them as secrets; capability tokens use separate random values.

**Alternatives.** `bigint` sequences (not known before insert; they leak counts); UUIDv4 (random index writes).

---

## ADR-022 · RustFS for local S3, S3Mock in tests

**Context.** Local development and tests need S3. MinIO stopped publishing free community Docker images in October 2025, and LocalStack's image has required an auth token since March 2026.

**Decision.** RustFS (S3-compatible) in `dev/compose.yml`, and Adobe S3Mock through Testcontainers in integration tests. Application code uses only the AWS SDK, with an endpoint override and path-style access ([07 §13.3](07_infrastructure_and_deployment.md)).

**Consequences.**
- ✅ Free, light, and no account or token needed.
- ✅ Production code paths stay identical; only the endpoint changes.
- ❌ S3-compatible servers differ in edge cases (Object Lock, some checksum headers). Those features are tested in staging against real S3.

**Alternatives.** Chainguard's MinIO image; LocalStack with a free auth token; real S3 buckets for development (slow and costs money).

---

## ADR-023 · The outbox arrives in Phase 1

**Context.** The roadmap planned `event-schemas`, `kafka-starter` and `outbox-starter` for Phase 2. But starting a session already needs reliable events: `SessionCreated` must not get lost between PostgreSQL and Kafka ([02 §8.2](02_architecture.md)).

**Decision.** Build the three libraries in Phase 1. The `outbox` table gets a `seq` identity column, and the relay publishes in that order. Contract tests and JSON Schemas stay in Phase 2.

**Consequences.**
- ✅ Starting a session works while Kafka is down; the event follows when Kafka returns.
- ✅ Phase 2 reuses tested code.
- ❌ Phase 1 gets bigger.

**Alternatives.** Send to Kafka directly and replace it later (events can get lost, and the work is done twice); a plain HTTP call from assessment-service to workspace-service (starting fails whenever workspace-service is down).

---

## ADR-024 · The local node agent runs without root

**Context.** On AWS the agent runs as root, because it changes file owners to uid 10001 and sets XFS quotas ([03 §8](03_sandbox_runtime.md)). On a laptop, running it with `sudo` would be risky and inconvenient, and WSL2 has no XFS quotas.

**Decision.** Locally the agent and the containers run as the developer's own user. The sandbox image is built with that uid (build argument `RUNNER_UID`; the default is 10001). There are no disk quotas locally. Until the AWS version adds `chown` and quotas (Phase 3), the agent refuses to start as root.

**Consequences.**
- ✅ No `sudo`; the files belong to the developer.
- ✅ A bug in the agent cannot reach more than the developer can.
- ❌ If code escapes from a local sandbox, it runs as the developer. Run only your own code locally.
- ❌ A program can fill the local disk.

**Alternatives.** `sudo` for the agent; rootless Docker or user namespaces (a different setup from production).

---

## ADR-025 · A shared secret instead of mTLS on one computer

**Context.** The design protects workspace-service ↔ node agent with mTLS, and heartbeats use their own port 8483 ([03 §16](03_sandbox_runtime.md)). That needs a private CA and certificates, which Ansible creates in Phase 3.

**Decision.** Locally both sides use plain HTTP on 127.0.0.1 and send a shared secret (`AGENT_SECRET`). Heartbeats go to the normal port 8083. mTLS and port 8483 come in Phase 3, before any agent runs on another computer.

**Consequences.**
- ✅ No certificates to create and renew on a laptop.
- ❌ A shared secret doesn't prove *which* node is calling. That is fine with one node, but not with several.
- ❌ The mTLS code is tested later.

**Alternatives.** Self-signed certificates from a script (more to explain and to break, and replaced in Phase 3 anyway); no check at all (every program on the computer could control containers).

---

## ADR-026 · No sandbox network until live previews

> Superseded by [ADR-032](#adr-032--previews-through-a-tunnel-sandboxes-stay-without-a-network): also previews need no network.

**Context.** The design puts containers on an internal bridge network, because the agent forwards live previews to them ([03 §11](03_sandbox_runtime.md)). Previews arrive in Phase 4. Until then nothing needs to reach a container.

**Decision.** Containers start with the network mode `none`. The bridge, with its firewall rules, comes with previews in Phase 4.

**Consequences.**
- ✅ The strongest isolation, and no firewall rules on the laptop.
- ✅ Inside the container, `localhost` still works, so tests can start a web server.
- ❌ Phase 4 has to change the network and test it again.

**Alternatives.** The internal bridge now (firewall rules needed, with no use for it yet).

---

## ADR-027 · Challenges stay in this repository until Phase 3

**Context.** The design keeps challenges in a private repository ([04 §2](04_grading_engine.md)), because hidden tests must stay secret. Today there is one developer, no other user, and no pipeline for a second repository.

**Decision.** Until Phase 3, challenges live in `dev/challenges/`. Before anybody else can solve them, they move to the private repository `devassess-challenges` with **new** hidden tests, because Git never forgets the old ones.

**Consequences.**
- ✅ One clone, one build; a change of the engine and of a challenge can be tested together.
- ❌ Everybody who can read this repository can read the hidden tests. Keep it private.
- ❌ Moving needs new hidden tests for these three challenges.

**Alternatives.** The private repository now (a second pipeline before there is a need for one).

---

## ADR-028 · The challenge CLI is a client of the platform

**Context.** Publishing was a shell script that wrote into the database of challenge-service. The design plans a Jenkins job that uses the API ([04 §4](04_grading_engine.md)).

**Decision.** `challenge-cli` signs in to identity-service with its own client secret (scope `challenge.publish`), uploads the files to S3 and registers the version through internal endpoints of challenge-service. It uses the same grading library as `grader-worker`: the folder `grading/` holds this library, because neither a service nor a daemon owns it.

**Consequences.**
- ✅ One way to publish, for a person now and for Jenkins later. The database belongs to one service again.
- ✅ The validation runs exactly the code that grades later.
- ❌ One more secret in `dev/.env`.
- ❌ The records do not say which person published. That comes with authors and the admin pages.

**Alternatives.** Keep the script (it goes around the service); endpoints for signed-in authors (there is no author role yet).

---

## ADR-029 · One grading job at a time on the laptop

**Context.** A grader host runs 4 jobs with 3 GiB each ([04 §12](04_grading_engine.md)). WSL2 on the developer's computer has about 10 GB for everything: infrastructure, 11 services, a sandbox and the graders.

**Decision.** Locally, `grader-worker` runs one job at a time, with 2 GB per container. The default stays 3 GB, for AWS.

**Consequences.**
- ✅ A sandbox and a grading job fit at the same time.
- ❌ Submissions wait for each other. Problems of several jobs at once show up only in Phase 3.

**Alternatives.** Smaller containers (Maven and Spring need the memory); no sandbox during grading (then practice would not work).

---

## ADR-030 · Idempotency keys in PostgreSQL only

**Context.** [05 §11](05_data_and_apis.md) planned a record in Valkey for each `Idempotency-Key`, with a unique index in the database as a second protection. Two places can disagree, for example when the service stops between the two writes.

**Decision.** Only the unique index `(user_id, idempotency_key)` decides. A repeated request finds the existing row and returns its current state. If the row belongs to a different request, the answer is 422. The key of a final submission is also the id of its permit, so a repeated request gets the same permit.

**Consequences.**
- ✅ One source of truth, in the same transaction as the work. It also works while Valkey is down.
- ✅ A repeated request can continue work that was interrupted.
- ❌ It returns the state of now, not the first answer byte for byte.
- ❌ A refused request (4xx) leaves no record, so a repetition is checked again.

**Alternatives.** The record in Valkey (a second system to keep right); a table for stored answers (worth it when there are many such endpoints).

---

## ADR-031 · Everything on the laptop first, AWS last

**Context.** The roadmap puts AWS staging (Phase 3) before the remaining features. AWS costs money for every hour, about US$80–100 per month with regular use ([08 §9.1](08_operations.md)). The goal for now is a complete project without running costs. Production may come later.

**Decision.** The order of work changes; the phase numbers stay, because many documents refer to them:

1. Phase 4 and then Phase 5, on the laptop.
2. The parts of Phases 3 and 6 that need no cloud: monitoring, gVisor if it works in WSL2, the escape tests, container images, security and privacy work.
3. Everything that needs AWS: the rest of Phases 3 and 6. Only if the owner decides to spend the money.

What other ADRs and documents postpone "until Phase 3" because of AWS or other users waits for step 3: mTLS, the private repository for challenges, 4 grading slots. It must be done before anybody else uses DevAssess.

**Consequences.**
- ✅ No costs, no cloud account and no domain until the features are complete.
- ✅ Addresses, passwords and limits stay settings, so the services don't change for AWS.
- ❌ Problems that only a real network and several servers show come late.
- ❌ Some acceptance points can't be proven on one computer: the loss of a host, many sessions at once, p95 start times. Each batch says which ones.
- ❌ Until gVisor and the escape tests are done, a sandbox is no safe border. Run only your own code.

**Alternatives.** A small staging environment now (still costs money, and needs care after every use); another cloud provider (a different design for the same lesson).

---

## ADR-032 · Previews through a tunnel, sandboxes stay without a network

**Context.** [ADR-026](#adr-026--no-sandbox-network-until-live-previews) planned an internal bridge network for Phase 4, because the node agent must reach the web server of a candidate. A bridge needs firewall rules as root on every host. On one computer it would also open a way from candidate code to the databases and services of that computer.

**Decision.** Containers keep the network mode `none`. For each preview request, the agent starts a small helper in the container with `docker exec`. The helper connects to `localhost:<port>` and copies bytes between the connection and its standard input and output ([03 §11](03_sandbox_runtime.md)). The agent speaks HTTP/1.1 through it and checks the answer strictly, because hostile code may have written it.

**Consequences.**
- ✅ Candidate code still cannot open any connection to the outside, also if a firewall rule were missing.
- ✅ It works with programs that listen only on `localhost`, which is the default of Django.
- ✅ Nothing to set up on the host.
- ❌ About 0.1–0.2 s more per request, because a process starts each time. Fine for previews, not for load tests.
- ❌ The stack images must contain `bash` and `cat`.
- ❌ At most 20 requests at a time per sandbox.

**Alternatives.** The internal bridge (above); a helper that stays in the container and carries many requests over one connection (faster, but a protocol of our own; possible later).

---

## ADR-033 · A workspace continues in a new sandbox

**Context.** The design let one sandbox row go from `SUSPENDED` or `LOST` back to `HYDRATING`. Then one id could mean two containers: the new one, and the old one on a host that comes back. The design also kept warm sandboxes in a Redis list, next to their rows in PostgreSQL.

**Decision.**
- Resume, reset and recovery each create a **new sandbox with a new id**. The old row ends (`DESTROYED` or `LOST`). An index allows one live sandbox per session.
- A warm sandbox is claimed in PostgreSQL with `FOR UPDATE SKIP LOCKED`, in the same transaction as the rest.
- An autosave is named after its time in milliseconds, because a counter would start again on the new host.
- The agent compares the files with the last autosave every 30 seconds, instead of collecting file events. An event can be lost; a comparison cannot miss a change.

**Consequences.**
- ✅ A host that comes back finds only ids that have ended, so it deletes its old containers. Two containers can never work for one session.
- ✅ Old routes, previews and connections stop by themselves, because they belong to the old id.
- ✅ One source of truth for warm sandboxes, also after a crash.
- ❌ The page must ask for the new id after each move.
- ❌ Comparing reads the file list every 30 seconds, about as much as one `git status`.

**Alternatives.** The same id with a counter for each container (every message and every key would need the counter); the Redis list (two places that can disagree).

---

## ADR-034 · Contest rules, and a ranking that is always calculated

**Context.** The design left rules open: how often may people submit in a contest, what decides the freeze, and when is a ranking final? It also stored only the best result of each user and problem, and changed it with every event. That gives wrong numbers if events arrive in another order, or if a submission is graded again.

**Decision.**
- **Several submissions.** A contest session accepts "Submit" (`MANUAL`) as often as the candidate wants, and ends with "Submit and finish" (`FINAL`) or at its deadline. Every graded submission counts. After a finished session, the problem can be opened again with the starter files.
- **Deadline:** the time limit of the challenge or the end of the contest, whichever is earlier.
- **Registration** is open until the start. The problems stay hidden until then, also in the API.
- **The challenge version is fixed** when the contest is created.
- **All submissions are stored, not only the best.** One SQL query with window functions calculates the ranking from them ([05 §2.6](05_data_and_apis.md)). The sorted sets in Redis are a copy, updated after each result and rebuilt every minute.
- **The freeze goes by the time of submitting.** A result that arrives during the freeze counts in public if it was submitted before.
- **Closing.** When no session of a contest is open any more, or 30 minutes after the end, `ContestClosed` names the number of accepted submissions. `leaderboard-service` waits until it has a result for each of them, also for at most 30 minutes, and then stores the final ranking.
- **`UserUpdated` is sent at every sign-in**, so a service that starts later gets the names again.

**Consequences.**
- ✅ The order of events does not matter, and a re-grade only needs the query again.
- ✅ Without Redis, the ranking is slower but still right.
- ❌ The query reads every submission of a contest. Fine for thousands, not for millions.
- ❌ A participant can see the challenge in the normal catalog before the contest, if it was published there before. Hiding such challenges comes later.

**Alternatives.** One submission per problem (fewer mistakes, but no progress to watch); `user_problem_best` as designed (faster, but hard to correct).

---

## ADR-035 · Recordings, reviews and the audit log

**Context.** The design rebuilds the editor from autosave manifests plus edit operations. Autosaves are 30 seconds apart, are deleted after 60 days (recordings live 180 or 365 days), and belong to another service. It also sends audit entries to Loki and to S3 with Object Lock, which come with AWS.

**Decision.**
- **The recording is complete by itself.** When a file is opened, or changed on disk, the page records its whole text (`SNAPSHOT`), then every change (`EDIT`). The page keeps its own copy of the text and compares it after each change. If they differ, it records a new `SNAPSHOT` instead of a wrong change.
- **Only timed sessions and contests** are recorded, and only after the person accepted the rules. `assessment-service` refuses to start such a session without `rulesAccepted`. Sessions from before this decision are not recorded.
- **The times are those of the server.** The page calculates the difference between the clocks once, from the answer that brought the session. A correction for each batch would depend on how long the request took, and could change the order of events. The server never accepts times in the future.
- **Commands and test runs come from `stream-gateway`**, not from the browser, so a page cannot invent or hide them.
- **`activity-service` is optional.** Without it, sessions and submissions work. The page keeps events for some minutes. After that, the recording has a visible `GAP`.
- **Signals are calculated when somebody asks for them**, by playing the recording. A better rule then also works for old recordings.
- **Similar code** is compared in `submission-service`, only between submissions of different people for the same problem of the same contest. A pair is shown from 70 %.
- **Grading again** runs as a new attempt, at most two at a time. The old result counts until the new one is there, and stays if grading fails three times. `SubmissionRegraded` is another event than `SubmissionGraded`, so nobody gets a "your result is ready" message twice. Finished contests get a new ranking after the last change.
- **Audit entries are events** on `platform.audit.v1`. `identity-service` stores them in the table `audit_log`, where a trigger refuses changes and deletion. Before `activity-service` shows a recording, Kafka must have confirmed the entry. If that fails, nothing is shown.
- **Only administrators review.** The role REVIEWER comes with organizations (Phase 7).

**Consequences.**
- ✅ The replay needs one service and one database.
- ✅ Nobody can look at a recording without leaving a trace.
- ❌ Files that were changed only in the terminal and never opened are not in the replay. The changes of the submission show them.
- ❌ A password typed at a hidden prompt in the terminal looks like a command and is recorded. The rules say so.
- ❌ Whoever controls the browser can send a false editor recording. The terminal, the tests and the submissions stay reliable. Signals are hints anyway.
- ❌ The owner of the database could still remove the trigger. Object Lock comes with AWS.

**Alternatives.** Autosaves as the base (other retention, gaps of 30 seconds); a video of the screen (much larger, and records far more than the work); audit entries only in log files (can be deleted, not searchable without Loki).

---

## ADR-036 · The tutor runs on a small local model, with firm limits around it

**Context.** The design uses the Claude API for the tutor. [ADR-031](#adr-031--everything-on-the-laptop-first-aws-last) says: everything on the laptop, no cost. A model that fits into 4 GB of graphics memory follows rules less reliably than a large one.

**Decision.**
- **Ollama with `qwen3:4b-instruct`** (2.5 GB). It can use tools, and it answers directly. The tag `qwen3:4b` is a variant that always thinks first, which is too slow here. Another model is one line in `application.yml`; Claude needs another Spring AI starter and an API key.
- **`ai-assistant-service` is optional** (`dev/services.sh start tutor`), like the services for contests and reviews.
- **What can be enforced is not left to the prompt:**
  - `CONCEPTS`: the model gets neither the task nor the tools for files.
  - `CONCEPTS` and `HINTS`: `CodeLimiter` cuts each piece of code after 5 lines, and all code of an answer after 10, while the answer streams.
  - `FULL` becomes `HINTS` outside of practice, and `HINTS` becomes `CONCEPTS` in assessments.
  - The session is fixed by the service and is no argument of the tools. The token of the service has only scopes for reading.
- **One table for the chat.** The memory of the model is made from the last 10 messages in `ai_messages`, not from Spring AI's own memory table. So the reviewer, the candidate and the model see the same conversation.
- **Limits are counted in PostgreSQL**, not in Valkey: 30 questions per session, 10 per minute, one answer at a time. One guarded `UPDATE` checks and counts. A question without an answer is given back.
- **The tutor also knows the ticket** for `HINTS` and `FULL`. Without it, it cannot know what the person is trying to do.
- **Every chat is stored**, as the person saw it. In recorded sessions, each question is also an `AI_EXCHANGE` event for the replay. Reading a chat in a review is audited.

**Consequences.**
- ✅ No cost, no key, and no code leaves the computer.
- ✅ Without the service or the model, the IDE works as before.
- ❌ The answers are weaker than those of a large model, and sometimes wrong. The page says so.
- ❌ A hint in plain words can still say too much. The stored chat is the control for that.
- ❌ One answer at a time for the whole computer. More people wait.
- ❌ Daily spending caps, the circuit breaker and the spending alarm only matter for a paid model, and come with it.

**Alternatives.** The Claude API now (better answers, but costs money); a larger local model (does not fit into the graphics memory, so it answers very slowly).
