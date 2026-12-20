# 09 · Roadmap

← [Back to the index](README.md)

How to build DevAssess step by step, from an empty folder to production, and which of your notes to re-read before each step. The plan assumes **about 12–15 hours per week**, which gives an MVP on your laptop after about 9 weeks and production after about 24.

---

## 1. How to use this roadmap

- **Build thin vertical slices.** Each phase ends with something you can *demo*, end to end, not with "all the entities are done". A working ugly path beats a beautiful half-system.
- **Every phase has acceptance criteria.** A phase is finished when its demo script works and the Definition of Done (§8) holds, not when the weeks are over.
- **Timebox, then cut.** If a phase runs more than 50% over, stop and cut scope using §7. Do not let one hard problem eat a month.
- **Write down decisions.** When you choose something not covered in [10_decisions.md](10_decisions.md), add an ADR. Future-you will ask "why did I do this?".
- **Keep a learning log** (`docs/log.md`): one line per day, covering what you built, what broke and what you learned. It becomes interview material.
- **Re-read the notes listed for a phase before you start it.** They were written for exactly this.

---

## 2. Repository layout

One monorepo for code (one CI pipeline, atomic changes across modules), but **every service is deployed on its own** with its own image and version. Two small repositories sit next to it: `devassess-config` (Config Server, no secrets) and `devassess-challenges` (challenge packages, validated by their own pipeline, [07 §10](07_infrastructure_and_deployment.md)).

```
devassess/
├── pom.xml                      parent POM: Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1, plugin versions
├── mvnw, .mvn/                  Maven wrapper (part 02 §21)
├── platform/                    shared libraries: infrastructure code only, never business logic
│   ├── platform-bom/            one place for every version
│   ├── event-schemas/           event records + JSON Schemas for every topic (05 §6–7), compatibility tests
│   ├── web-starter/             Problem Details, request logging, resource-server and scope defaults
│   ├── outbox-starter/          outbox table + relay (ShedLock) + processed_events helper (02 §10)
│   ├── kafka-starter/           producer/consumer defaults, DLT naming, observation
│   └── test-support/            Testcontainers base classes, S3Mock, JWT helpers
├── services/
│   ├── edge-gateway/            identity-service/      challenge-service/     assessment-service/
│   ├── workspace-service/       submission-service/    leaderboard-service/   activity-service/
│   ├── ai-assistant-service/    notification-service/  stream-gateway/        preview-proxy/
│   └── config-server/           discovery-server/
├── grading/                     used by services, daemons and the command line (ADR-028)
│   ├── challenge-model/         challenge.config.json, rules, score (04 §2)
│   ├── grading-engine/          the clean room (04 §6–§10)
│   └── challenge-cli/           package, validate and publish a challenge (04 §4)
├── daemons/
│   ├── sandbox-node-agent/      runs on sandbox hosts as a systemd service (03 §2)
│   └── grader-worker/           runs on grader hosts as a systemd service (04 §12)
├── stacks/                      sandbox and grader images (03 §6)
│   ├── java-spring-maven/Dockerfile
│   ├── python-django/Dockerfile
│   ├── node-express/Dockerfile
│   └── blackbox-junit/Dockerfile
├── frontend/                    React + Vite + TypeScript SPA (02 §14)
├── e2e/                         Playwright end-to-end tests
├── load-tests/                  Gatling simulations (08 §8.5)
├── tools/
│   └── dlt-replay/              re-publish dead letters (08 §6)
├── infra/
│   ├── terraform/               07 §7
│   └── ansible/                 07 §8
├── deploy/releases/             staging.yml, prod.yml: which version of each service is live (07 §9)
├── dev/                         compose.yml, postgres-init/, seed data (07 §13)
├── docs/                        design/ (these documents + ADRs), NOTES/leacture/ (your notes), PROGRESS.md, log.md, runbooks/
├── scripts/                     deploy.sh, smoke.sh, escape-suite.sh, publish-*.sh
└── Jenkinsfile                  07 §10
```

Inside each service, use the package layout from [02 §15](02_architecture.md). Each service module depends on `platform/*` modules, **never on another service's module**. Services share contracts (event schemas, OpenAPI files), not code.

---

## 3. Phases at a glance

| Phase | Weeks | Ends at week | Goal | New services | Requirements |
|---|---|---|---|---|---|
| **0** Foundations | 2 | 2 | skeleton, local infrastructure, catalog | config-server, discovery-server, edge-gateway, challenge-service | FR-4 |
| **1** Sign-in and a live workspace | 3 | 5 | log in, start a session, edit, use a terminal, run the visible tests | identity-service, assessment-service, workspace-service, stream-gateway, sandbox-node-agent | FR-1, FR-2, FR-5–FR-8 |
| **2** Submit and grade | 4 | **9 = MVP** | clean-room grading, results, timed mode | submission-service, grader-worker | FR-10, FR-15–FR-17 |
| **3** AWS staging | 3 | 12 | everything on AWS with gVisor, Terraform, Ansible and Jenkins | | NFR security rows |
| **4** Multi-stack and resilience | 3 | 15 | Python and Node, previews, warm pools, autosave and recovery | preview-proxy | FR-9, FR-11–FR-14, FR-18, FR-27 (part) |
| **5** Contests, AI, review | 5 | 20 | contests, leaderboards, tutor, playback, notifications | leaderboard-, activity-, ai-assistant-, notification-service | FR-19–FR-25 |
| **6** Hardening and launch | 4 | **24 = production** | SLOs, alerts, load, chaos, DR, privacy, production account | | FR-3, FR-27, all NFRs |
| **7** After launch | open | | organizations, EKS, language servers | | FR-2 (org roles), FR-26 |

> **Order since 2026-12-20 ([ADR-031](10_decisions.md#adr-031--everything-on-the-laptop-first-aws-last)):** Phases 4 and 5 come first, on the laptop. Then the local parts of Phases 3 and 6. Everything that needs AWS comes last. The weeks and the chart below show the original plan.

```mermaid
gantt
    title DevAssess roadmap (about 12–15 hours per week)
    dateFormat YYYY-MM-DD
    axisFormat %d %b
    section MVP on your laptop
    Phase 0 Foundations                 :p0, 2027-01-04, 14d
    Phase 1 Sign-in and workspace       :p1, after p0, 21d
    Phase 2 Submit and grade            :p2, after p1, 28d
    MVP demo                            :milestone, m1, after p2, 0d
    section Production on AWS
    Phase 3 AWS staging                 :p3, after p2, 21d
    Phase 4 Multi-stack and resilience  :p4, after p3, 21d
    Phase 5 Contests, AI, review        :p5, after p4, 35d
    Phase 6 Hardening and launch        :p6, after p5, 28d
    Production launch                   :milestone, m2, after p6, 0d
```

With a start on Monday 4 January 2027, the MVP demo falls in early March and the production launch around 20 June 2027. Holidays and exams will move this; that is normal.

---

## 4. The phases in detail

### Phase 0 · Foundations (2 weeks)

**Goal:** a skeleton that builds, tests and runs locally, with one real feature: the challenge catalog.

**Build:**
- [ ] WSL2, Docker Engine, JDK 25, Node 26 inside Ubuntu ([07 §13](07_infrastructure_and_deployment.md)).
- [ ] Monorepo, parent POM, Maven wrapper, `platform-bom`, `web-starter` (Problem Details, logging).
- [ ] `dev/compose.yml` with PostgreSQL, Valkey, Kafka, MongoDB, RustFS and Mailpit.
- [ ] `config-server` (Git-backed, local folder in dev), `discovery-server`, `edge-gateway` (routing only for now).
- [ ] `challenge-service`: entities, Flyway migrations, versions, `GET /api/v1/challenges` with cursor pagination and filters, OpenAPI.
- [ ] Frontend skeleton: Vite + React + TypeScript, router, a challenge list page using TanStack Query.
- [ ] Jenkins in Docker on your laptop (`jenkins/jenkins:lts-jdk25`), with a pipeline that runs `./mvnw verify` and the frontend build.
- [ ] Structured JSON logs and `/actuator/health` everywhere from day one.

**Notes to re-read:** [Maven](../NOTES/leacture/02_maven.md) §18, §21, §22 · [JUnit](../NOTES/leacture/04_junit.md) §13, §18 · [REST APIs](../NOTES/leacture/13_spring_boot_rest_api.md) · [Spring Data JPA](../NOTES/leacture/15_spring_data_jpa.md) §10–§15 · [Microservices](../NOTES/leacture/26_microservices.md) §5–§11 · [Docker](../NOTES/leacture/22_docker.md) §14–§16 · [Training extras](../NOTES/leacture/32_training_module_extras.md) §8, §10, §12, §13, §15 · [Git](../NOTES/leacture/05_git.md).

**Acceptance (demo script):**
1. `docker compose -f dev/compose.yml up -d`, then start the four services.
2. Open the SPA, see seeded challenges, filter by stack, page through with a cursor.
3. Stop `challenge-service`; the gateway returns a clean Problem Details 503, not a stack trace.
4. The Jenkins pipeline is green, including a Testcontainers test against real PostgreSQL.

### Phase 1 · Sign-in and a live workspace (3 weeks)

**Goal:** sign in with GitHub, start a practice session and work in a real container from the browser.

**Build:**
- [ ] `identity-service`: Spring Authorization Server, GitHub login (Google next), users and roles, JWT signing keys ([06 §3](06_security.md)).
- [ ] BFF in `edge-gateway`: OAuth2 login, Redis-backed session, TokenRelay, CSRF ([02 §8.1](02_architecture.md)).
- [ ] `event-schemas`, `kafka-starter` and `outbox-starter` in `platform/` ([ADR-023](10_decisions.md)).
- [ ] `assessment-service`: practice sessions, the session state machine with guarded SQL updates ([02 §9.1](02_architecture.md)).
- [ ] `sandbox-node-agent`: create and destroy containers with docker-java, the safe file walk with `SecureDirectoryStream`, terminals with tmux ([03 §8–§9](03_sandbox_runtime.md)). Locally `runc`, or `runsc` if it works in WSL2.
- [ ] `workspace-service`: placement on one node, file API, stream tickets.
- [ ] `stream-gateway`: WebSocket terminal and file events ([05 §10](05_data_and_apis.md)).
- [ ] IDE screen: resizable panels, Monaco tabs, file tree with badges, xterm terminals, ticket pane ([02 §14](02_architecture.md)).
- [ ] Visible tests: run, stream output, show pass/fail with messages ([03 §10](03_sandbox_runtime.md)).
- [ ] Your first real challenge: a small Spring Boot REST ticket with starter code.

**Notes to re-read:** [Spring Security](../NOTES/leacture/17_spring_security.md) §2, §6, §7, §12, §13 · [JWT](../NOTES/leacture/18_jwt.md) §1, §2, §9 · [OAuth2](../NOTES/leacture/19_oauth2.md) §2, §3, §6, §10 · [Docker](../NOTES/leacture/22_docker.md) §3, §5, §15, §17 · [Linux](../NOTES/leacture/28_linux.md) §16, §17, §20 · [Core Java](../NOTES/leacture/01_core_java.md) §72–§75 (threads, `synchronized`) · [Training extras](../NOTES/leacture/32_training_module_extras.md) §4 (executors, virtual threads). New material, not in the notes: `java.nio.file` (`Files`, `SecureDirectoryStream`); read its JDK documentation.

**Acceptance:**
1. Sign in with GitHub; the browser holds only an HTTP-only session cookie, no tokens.
2. Start a Java session; the IDE is usable; edit a file; run `mvn test` in the terminal.
3. Reload the page: the same terminal comes back with its history (tmux).
4. Run the visible tests and see a structured pass/fail list.
5. Attempts to read `../../etc/passwd` or to follow a symlink out of the workspace through the file API are rejected (unit tests prove it).

### Phase 2 · Submit and grade: the MVP (4 weeks)

**Goal:** the core loop works: submit, grade in a clean room with hidden tests, see the result, in practice and timed mode.

**Build:**
- [ ] `submission-service`: submit API with idempotency keys, snapshot to S3 (RustFS locally), the saga and reconciler, outbox → Kafka ([02 §8.5](02_architecture.md), [02 §10–§11](02_architecture.md)).
- [ ] JSON Schemas for the events, and the first contract tests.
- [ ] `grader-worker`: Kafka share-group consumer, safe extraction, clean-room overlay with the editable allowlist, hidden tests, JUnit XML parsing, scoring, canaries ([04 §6–§11](04_grading_engine.md)).
- [ ] Results UI with live progress over SSE ([05 §12](05_data_and_apis.md)); hidden tests shown by name and category only.
- [ ] Timed mode: server timer from SandboxReady, warnings, the expiry job (`FOR UPDATE SKIP LOCKED`), automatic final submission ([02 §8.6](02_architecture.md)).
- [ ] `challenge-cli`: package a challenge and run the validation checks locally ([04 §4](04_grading_engine.md)).
- [ ] Three challenges, at least one of them graded black-box.

**Notes to re-read:** [Kafka](../NOTES/leacture/27_spring_boot_kafka.md) §7, §11, §14–§19 · [Microservices](../NOTES/leacture/26_microservices.md) §13, §14 · [Spring Data JPA](../NOTES/leacture/15_spring_data_jpa.md) §13, §15 · [JUnit](../NOTES/leacture/04_junit.md) §3 · [Linux](../NOTES/leacture/28_linux.md) §15 (tar) · [Docker](../NOTES/leacture/22_docker.md) §11, §12.

**Acceptance (the MVP demo, recorded as a video):**
1. Practice: submit three times; every attempt is graded within 2 minutes with category scores.
2. Timed: let the timer run out; the final submission is made automatically, exactly once.
3. Submit twice with the same idempotency key: one submission.
4. Kill the grader during a job: the job is redelivered and graded once.
5. Stop Kafka during a submit: the API still answers 202; the event is published when Kafka returns (outbox).
6. Edit a test file in the workspace and submit: the hidden tests and canaries still run unchanged ([04 §7](04_grading_engine.md)).

### Phase 3 · AWS staging (3 weeks)

**Goal:** the MVP runs on AWS exactly as it will in production, behind HTTPS, with gVisor, built and deployed by Jenkins.

**Build:**
- [ ] AWS account hygiene: IAM Identity Center, MFA, budgets ([07 §1](07_infrastructure_and_deployment.md)).
- [ ] Terraform: network, edge, data, Kafka, host groups, registry ([07 §7](07_infrastructure_and_deployment.md)).
- [ ] Ansible roles: common, docker, gvisor, xfs_data, pki, node_agent, grader_worker, app_stack, kafka, observability ([07 §8](07_infrastructure_and_deployment.md)).
- [ ] Jib images in ECR; daemon JARs and the Ansible bundle in S3; the release manifest ([07 §9](07_infrastructure_and_deployment.md)).
- [ ] Jenkins on EC2: the main pipeline through staging, plus the infra pipeline ([07 §10](07_infrastructure_and_deployment.md)).
- [ ] DNS, certificates, CloudFront, WAF, ALB rules, preview domain registered ([07 §6](07_infrastructure_and_deployment.md)).
- [ ] Prometheus, Grafana, Loki and Tempo on the observability host, with a first overview dashboard.
- [ ] The escape regression suite, first version ([06 §14](06_security.md)).

**Notes to re-read:** [Cloud deployment](../NOTES/leacture/23_cloud_deployment.md) §2, §3, §8, §11–§13 · [Terraform](../NOTES/leacture/31_terraform.md) §4, §10, §11, §13, §15–§17 · [Ansible](../NOTES/leacture/29_ansible.md) §4, §10, §11, §13, §14, §16, §20 · [Jenkins](../NOTES/leacture/30_jenkins.md) §7, §9–§12, §14 · [Linux](../NOTES/leacture/28_linux.md) §18, §21 · [Docker](../NOTES/leacture/22_docker.md) §13, §17, §19.

**Acceptance:**
1. `terraform apply` + `site.yml` from nothing to a working staging environment in under 1 hour; `terraform destroy` removes it all.
2. A push to `main` deploys to staging without manual steps, and the E2E tests pass there.
3. The full MVP demo works at `https://app.staging...`.
4. The escape suite passes: no metadata service, no VPC access, no internet, no Docker socket, no host files from inside a sandbox.
5. One trace in Tempo follows a submission from the gateway through Kafka to the grader and back.

### Phase 4 · Multi-stack and resilience (3 weeks)

**Goal:** more stacks, live previews, and the platform survives the failures that will happen.

**Build:**
- [x] `python-django@1` and `node-express@1` stack profiles, with one challenge each ([03 §6](03_sandbox_runtime.md)).
- [x] `preview-proxy` on separate preview addresses, with the tunnel of [ADR-032](10_decisions.md) ([03 §11](03_sandbox_runtime.md), [06 §6](06_security.md)).
- [x] Warm pools per profile, single-use ([03 §7](03_sandbox_runtime.md)).
- [x] Autosave every 30 s, content-addressed; restore on another host; idle suspend and resume ([03 §12–§13](03_sandbox_runtime.md)).
- [x] Host-failure recovery with time credits ([02 §8.8](02_architecture.md)); reconciliation of orphans ([03 §5](03_sandbox_runtime.md)).
- [x] Reset to starter, single controlling tab, diff against starter.
- [x] A first operations console page: nodes, sandboxes, warm pools, grading queue.

**Notes to re-read:** [Docker](../NOTES/leacture/22_docker.md) §6, §11, §19 · [Microservices](../NOTES/leacture/26_microservices.md) §13 · [Linux](../NOTES/leacture/28_linux.md) §14, §15, §20 · [Core Java](../NOTES/leacture/01_core_java.md) §56 (`equals` and `hashCode`), §83–§84 (streams).

**Acceptance:**
1. Warm starts are usable in under 3 s (p95 over 50 starts in staging).
2. Terminate a sandbox host during a session: the session continues elsewhere with at most 30 s of edits lost and the time credited.
3. A Django app and an Express app show live previews; a preview page cannot read cookies of `devassess.example`.
4. Close the laptop lid for an hour: the practice session is suspended, and resumes when you return.

### Phase 5 · Contests, AI and review (5 weeks)

**Goal:** the features that turn a sandbox into a product.

**Build:**
- [x] Contests, registrations, problem sets, freeze; `assessment.contest-events.v1` ([05 §6](05_data_and_apis.md)).
- [x] `leaderboard-service`: Redis sorted sets with the composite score, standings in PostgreSQL ([02 §8.9](02_architecture.md), [05 §4](05_data_and_apis.md)).
- [x] `activity-service`: MongoDB buckets, playback timeline, integrity signals ([05 §3](05_data_and_apis.md), [06 §12](06_security.md)).
- [ ] `ai-assistant-service`: Spring AI with policies, workspace-only tools, budgets, transcripts ([02 §16](02_architecture.md), [06 §9](06_security.md)). Ollama locally.
- [x] `notification-service`: email (locally Mailpit, SES with AWS) and in-app notifications over SSE.
- [ ] The challenge validation pipeline in Jenkins (later); grader revisions and re-grading (done in 5B) ([04 §3](04_grading_engine.md), [04 §14](04_grading_engine.md)).
- [ ] Reviewer screens: playback, diff, test details, signals (done in 5B); AI transcript (5C).

**Notes to re-read:** [MongoDB project](../NOTES/leacture/21_spring_boot_mongodb_project.md) §2, §8, §9, §16 · [Spring AI](../NOTES/leacture/24_spring_ai.md) §6, §9, §11, §12, §15, §17 · [DeepSeek with Ollama](../NOTES/leacture/25_deepseek_ollama_spring_ai.md) §4, §8 · [Kafka](../NOTES/leacture/27_spring_boot_kafka.md) §15–§17 · [REST APIs](../NOTES/leacture/09_rest_api_web_services.md).

**Acceptance:**
1. Run a rehearsal contest in staging with 30 test users (scripted): live leaderboard, freeze, final standings that match a recount from PostgreSQL.
2. With policy `HINTS`, the tutor refuses to write the solution, and every exchange is visible to a reviewer.
3. A reviewer replays a session minute by minute.
4. Fix a hidden test, publish a grader revision, bulk re-grade: old results stay in history, and scores update with an audit entry.

### Phase 6 · Hardening and launch (4 weeks)

**Goal:** meet the non-functional requirements ([01 §5](01_requirements.md)) and launch.

**Build:**
- [ ] SLOs, burn-rate alerts, dashboards, runbooks, the synthetic probe ([08 §1–§6](08_operations.md)).
- [ ] Load tests at 500 sessions and the submission cliff ([08 §8.5](08_operations.md)); fix what breaks.
- [ ] Chaos experiments ([08 §11](08_operations.md)) and a restore drill ([08 §10](08_operations.md)).
- [ ] Security: full escape suite, dependency and image scanning gates, an external penetration test if possible ([06 §14](06_security.md)).
- [ ] Privacy: data export, account deletion, retention jobs, privacy notice ([06 §11](06_security.md)).
- [ ] Production account, production Terraform environment, quotas raised, Savings Plan decided ([08 §9](08_operations.md)).
- [ ] Status page and incident process.

**Notes to re-read:** [Training extras](../NOTES/leacture/32_training_module_extras.md) §12 · [Log4j / logging](../NOTES/leacture/20_log4j.md) §15, §18, §20 · [Spring Security](../NOTES/leacture/17_spring_security.md) §15, §16 · [Jenkins](../NOTES/leacture/30_jenkins.md) §14 · [Terraform](../NOTES/leacture/31_terraform.md) §13, §17 · [Microservices](../NOTES/leacture/26_microservices.md) §16, §17.

**Acceptance:** the production readiness checklist in [08 §12](08_operations.md) is complete, and a full contest rehearsal at 1.2 × the target size passes its SLOs.

### Phase 7 · After launch

Pick by user demand, one at a time:

- **Organizations and assessments** (FR-26): companies invite candidates; org roles (FR-2).
- **Kubernetes (EKS)** following [07 §14](07_infrastructure_and_deployment.md), when ten or more app hosts become painful.
- **Language intelligence in the IDE:** a Java language server (Eclipse JDT LS) per session for completion and diagnostics. It is memory-heavy, so measure first.
- More stacks (Go, Spring WebFlux), proctoring integrations, plagiarism detection across submissions.

---

## 5. What you will have practised

| Area | Where in DevAssess |
|---|---|
| Core Java, concurrency, NIO | node agent, safe file walk, virtual threads, tar streams |
| Spring Boot, REST, validation, JPA, Flyway | every service |
| Spring Security, OAuth2, JWT | identity-service, BFF, client credentials, scopes |
| Microservices patterns | discovery, gateway, config, HTTP interface clients, resilience, saga, outbox, idempotency |
| Kafka | events, share groups, DLTs, ordering by key, outbox relay |
| MongoDB, Redis | activity buckets; sessions, rate limits, sorted-set leaderboards |
| Spring AI | the tutor: tools, memory, streaming, budgets |
| Docker, Linux | images, gVisor, quotas, systemd, cgroups, networking |
| Terraform, Ansible, Jenkins | the whole AWS environment, configuration, CI/CD |
| Operations | metrics, logs, traces, SLOs, alerts, runbooks, DR, chaos, cost |

---

## 6. Risks and how to handle them

| Risk | Likelihood | Mitigation |
|---|---|---|
| Sandbox escape or abuse once strangers use it | medium | gVisor + hardening from Phase 3; escape suite on every deploy; no public sign-up until Phase 6; rate limits ([06 §4–§5](06_security.md)) |
| Scope creep: "just one more feature" | high | the phase table is the contract; new ideas go to Phase 7 |
| WSL2 / Docker / gVisor problems on the laptop | medium | runc fallback locally ([03 §18](03_sandbox_runtime.md)); AWS staging from Phase 3 |
| Learning curve of many tools at once | high | one new tool per phase; re-read the notes first; keep the learning log |
| AWS bill surprise | medium | budgets and alerts from day one; destroy staging when idle ([08 §9.1](08_operations.md)) |
| Kafka share groups behave unexpectedly | low | the classic consumer-group fallback ([04 §11](04_grading_engine.md)) |
| AI cost or misuse | medium | budgets, policies, transcripts; feature flag to switch it off ([02 §16](02_architecture.md)) |
| Spot capacity missing on contest day | low | several instance types, on-demand base, scheduled pre-scaling ([04 §13](04_grading_engine.md)) |
| Burnout: one person, many services | medium | the merge options in [02 §4.2](02_architecture.md) are allowed; finishing beats perfect |

---

## 7. What to cut if you fall behind

Cut from the top of this list first:

1. **Preview proxy** (FR-9). Backend challenges are tested through the API tester panel instead. Saves about 1 week.
2. **The Node stack.** Java and Python prove the design.
3. **activity-service and MongoDB.** Store a minimal activity log in PostgreSQL, and do playback later.
4. **Contest freeze and neighbours on the leaderboard.** Top N and my rank are enough.
5. **AI policies other than `OFF` and `HINTS`.**
6. **Merge services** as described in [02 §4.2](02_architecture.md), for example notification into assessment.

**Never cut:** sandbox isolation and the escape suite, hidden-test protection, the outbox and idempotency, backups, tests, and budgets/alerts. Those are what make it production.

---

## 8. Definition of Done (for every feature)

A feature is done when:

- [ ] unit tests and integration tests (Testcontainers) pass; contract tests if it touches an API or event;
- [ ] errors are Problem Details; inputs are validated; authorization is checked, including ownership;
- [ ] it has metrics, structured logs with `traceId`, and appears in a trace;
- [ ] configuration has no secrets; new secrets are in Secrets Manager;
- [ ] database changes are backward-compatible Flyway migrations;
- [ ] the relevant document here is updated (or an ADR added);
- [ ] it is deployed to staging and the E2E suite is green;
- [ ] you demoed it to yourself from a clean browser.
