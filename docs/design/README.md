# DevAssess: design for a repository-based coding assessment platform

**DevAssess** (working name) gives a candidate a real multi-file repository and a ticket (`instructions.md`) in a browser IDE, with an editor, terminals, a live preview and a scoped AI tutor. Their work is graded by hidden tests in a clean room. It supports practice, timed assessments and contests. It is like the project-style online assessments at large tech companies, or HackerRank Projects and CoderPad, built as **Spring Boot microservices** and deployable to production on AWS.

This folder is the complete design: requirements, architecture, the sandbox and grading engines, data and APIs, security, infrastructure, operations, a 24-week roadmap and the decision records. It started from a short research summary, which was reviewed critically ([01 §7](01_requirements.md)). Nothing has been built yet: code blocks are **sketches** to guide you, written against the library versions listed below.

---

## Documents (read in this order)

| # | Document | What it answers |
|---|---|---|
| 01 | [Requirements](01_requirements.md) | What are we building, for whom, how good must it be, and what changed from the research? |
| 02 | [Architecture](02_architecture.md) | Which services exist, how do they talk, and what happens step by step for every important action? |
| 03 | [Sandbox runtime](03_sandbox_runtime.md) | How do we run strangers' code safely, keep their work, and give them terminals and previews? |
| 04 | [Grading engine](04_grading_engine.md) | How are submissions graded fairly, reproducibly and without cheating? |
| 05 | [Data and APIs](05_data_and_apis.md) | Tables, documents, keys, topics, events, REST and WebSocket contracts |
| 06 | [Security](06_security.md) | Threats, isolation, identity, secrets, privacy, security testing, incidents |
| 07 | [Infrastructure and deployment](07_infrastructure_and_deployment.md) | AWS layout, Terraform, Ansible, Jenkins, zero-downtime deploys, local setup on Windows |
| 08 | [Operations](08_operations.md) | Observability, SLOs, alerts, runbooks, contest day, capacity, cost, disaster recovery |
| 09 | [Roadmap](09_roadmap.md) | Phases 0–7 with acceptance criteria and the notes to re-read before each |
| 10 | [Decisions](10_decisions.md) | 22 Architecture Decision Records: why each important choice was made |

**Diagrams** use Mermaid. GitHub renders them. In VS Code, install the extension **Markdown Preview Mermaid Support** (`bierner.markdown-mermaid`) and open the preview with `Ctrl+Shift+V`.

---

## The big picture

```
                      Browser: React SPA (Monaco editor, xterm.js terminals)
                         │ HTTPS + session cookie         │ WSS + short-lived ticket
            CloudFront + WAF ── S3 (static files)         │
                         │                                │
┌────────────────────────┼──── CONTROL PLANE (trusted, app hosts) ───────────────────┐
│                  edge-gateway (BFF)          stream-gateway      preview-proxy      │
│                         │                          │                   │            │
│  identity · challenge · assessment · workspace · submission                        │
│  leaderboard · activity · ai-assistant · notification                              │
│  config-server · discovery-server                                                   │
│                                                                                     │
│  PostgreSQL (RDS) · Valkey · MongoDB Atlas · S3 · Kafka 4.4 (events + grading jobs) │
└────────────┬─────────────────────────────────────────────────────┬─────────────────┘
             │ grading jobs (Kafka share group)                    │ mTLS commands
┌────────────▼──────────────── DATA PLANE (untrusted code) ────────▼─────────────────┐
│  grader hosts: grader-worker + clean-room containers      (Docker + gVisor)        │
│  sandbox hosts: sandbox-node-agent + candidate sandboxes  (Docker + gVisor)        │
│  no internet · no VPC access · no credentials inside any container                 │
└─────────────────────────────────────────────────────────────────────────────────────┘
```

The one rule behind everything: **the candidate's workspace and the grading environment are separate, and hidden tests never enter the workspace.**

---

## Services

| Service | Port | Phase | In one line |
|---|---|---|---|
| `edge-gateway` | 8080 | 0 | public entry and BFF: login, session cookie, token relay, CSRF, rate limits |
| `identity-service` | 9000 | 1 | Spring Authorization Server; GitHub and Google sign-in; JWTs; client credentials |
| `challenge-service` | 8081 | 0 | catalog, immutable versions, stack variants, publishing |
| `assessment-service` | 8082 | 1 | sessions, server timer, expiry and auto-submit, contests |
| `workspace-service` | 8083 (+ 8483 mTLS, agents only) | 1 | sandbox placement, warm pools, files, snapshots, reconciliation |
| `submission-service` | 8084 | 2 | submit API, the grading saga, scores, results |
| `leaderboard-service` | 8085 | 5 | live rankings (Valkey), final standings (PostgreSQL) |
| `activity-service` | 8086 | 5 | activity events (MongoDB), playback, integrity signals |
| `ai-assistant-service` | 8087 | 5 | the scoped AI tutor (Spring AI; Ollama locally, Claude later), limits, transcripts |
| `notification-service` | 8088 | 5 | email (SES) and in-app notifications |
| `stream-gateway` | 8090 | 1 | WebSockets for terminals, file events and test output |
| `preview-proxy` | 8091 | 4 | live previews on a separate domain |
| `sandbox-node-agent` | 7070 | 1 | on each sandbox host (systemd): containers, files, terminals, autosave |
| `grader-worker` | 8092 | 2 | on each grader host (systemd): clean-room grading |
| `config-server` | 8888 | 0 | configuration from Git |
| `discovery-server` | 8761 | 0 | Eureka registry |

Details: [02 §4](02_architecture.md).

---

## Roadmap at a glance

| Phase | Weeks | Result |
|---|---|---|
| 0 Foundations | 2 | skeleton, local infrastructure, challenge catalog |
| 1 Sign-in and workspace | 3 | GitHub login, live IDE with terminals and visible tests |
| 2 Submit and grade | 4 | **MVP after about 9 weeks**: clean-room grading, results, timed mode |
| 3 AWS staging | 3 | the same on AWS with gVisor, Terraform, Ansible and Jenkins |
| 4 Multi-stack and resilience | 3 | Python and Node, previews, warm pools, recovery from host loss |
| 5 Contests, AI, review | 5 | contests, leaderboards, AI tutor, playback, notifications |
| 6 Hardening and launch | 4 | **production after about 24 weeks**: SLOs, load, chaos, DR, privacy |
| 7 After launch | open | organizations, Kubernetes, language servers |

This assumes about 12–15 hours per week. Details and acceptance criteria: [09](09_roadmap.md).

---

## What the review changed from the research

The research had the right core idea. These are the most important corrections (all 23 are in [01 §7](01_requirements.md)):

1. **The agent runs on the host, not inside the sandbox.** A candidate with a shell can kill anything inside their own container ([ADR-007](10_decisions.md)).
2. **Locks are enforced at grading, not in the editor.** An editable allowlist decides which files are taken from the submission; everything else comes from the pristine starter ([04 §6–§7](04_grading_engine.md)).
3. **Prefer black-box grading.** Hidden tests run in a separate container and call the candidate's app, so they cannot be read or patched ([ADR-008](10_decisions.md)).
4. **Hidden tests never show assertion details.** Only name, category and pass/fail ([04 §10](04_grading_engine.md)).
5. **Previews live on a separate registrable domain** ([ADR-019](10_decisions.md)).
6. **Grading jobs use Kafka share groups**, not a partition-bound consumer group ([ADR-004](10_decisions.md)).
7. **Reliability patterns the research missed:** idempotent submit, transactional outbox, reconciliation loops, autosave every 30 s with restore on another host ([02 §10–§12](02_architecture.md)).
8. **Realistic numbers:** about 9 weeks to an MVP and 24 to production, part-time; worked capacity figures; a cost model of about US$80–100 per month for learning and US$2.1–2.6k per month for a production baseline ([08 §8–§9](08_operations.md)).

---

## From your notes to this project

Every part of the lecture notes has a job in DevAssess. Before each phase, the roadmap lists the exact sections to re-read.

| Notes | Where it is used here |
|---|---|
| [01 Core Java](../NOTES/leacture/01_core_java.md) | records for events, threads and `synchronized` (§72–§75), streams; virtual threads in the agent and workers |
| [02 Maven](../NOTES/leacture/02_maven.md) | multi-module monorepo, wrapper, BOM ([09 §2](09_roadmap.md)); the offline repository in Java sandboxes ([03 §6](03_sandbox_runtime.md)) |
| [03 Gradle](../NOTES/leacture/03_gradle.md) | not used: Maven was chosen; a candidate stack could offer Gradle later |
| [04 JUnit](../NOTES/leacture/04_junit.md) | visible and hidden tests, JUnit XML reports parsed by the grader ([04 §9](04_grading_engine.md)) |
| [05 Git](../NOTES/leacture/05_git.md) | monorepo, config repository, challenges repository, release manifest ([07 §9](07_infrastructure_and_deployment.md)) |
| [06 DSA](../NOTES/leacture/06_dsa.md) | sorted sets (skip lists) for leaderboards, hashing for content addressing, bin-packing for placement ([03 §4](03_sandbox_runtime.md)) |
| [07 JDBC](../NOTES/leacture/07_jdbc.md) | connection pools, transactions, `FOR UPDATE SKIP LOCKED` ([02 §8.6](02_architecture.md)) |
| [08 Servlets & JSP](../NOTES/leacture/08_servlets_jsp.md) | the servlet filter chain under Spring MVC and Spring Security |
| [09 REST](../NOTES/leacture/09_rest_api_web_services.md) | API conventions, status codes, Problem Details ([05 §8](05_data_and_apis.md)) |
| [10 ORM](../NOTES/leacture/10_orm.md) · [11 Hibernate](../NOTES/leacture/11_hibernate.md) | entities, UUIDv7 ids ([ADR-021](10_decisions.md)), optimistic locking |
| [12 Spring Framework](../NOTES/leacture/12_spring_framework.md) | dependency injection everywhere; HTTP interface clients ([02 §7.2](02_architecture.md)) |
| [13 Spring Boot REST](../NOTES/leacture/13_spring_boot_rest_api.md) · [16 MVC project](../NOTES/leacture/16_spring_boot_mvc_project.md) | every service's controllers and layering ([02 §15](02_architecture.md)) |
| [14 Spring JDBC](../NOTES/leacture/14_spring_jdbc.md) | guarded state updates ([ADR-020](10_decisions.md)), the outbox relay, ShedLock |
| [15 Spring Data JPA](../NOTES/leacture/15_spring_data_jpa.md) | repositories, `@Modifying`, transactions in every service |
| [17 Spring Security](../NOTES/leacture/17_spring_security.md) · [18 JWT](../NOTES/leacture/18_jwt.md) · [19 OAuth2](../NOTES/leacture/19_oauth2.md) | the BFF, the Authorization Server, resource servers, client credentials ([06 §3](06_security.md)) |
| [20 Log4j](../NOTES/leacture/20_log4j.md) | log levels, MDC and structured JSON logs with `traceId` ([08 §1](08_operations.md)) |
| [21 MongoDB](../NOTES/leacture/21_spring_boot_mongodb_project.md) | activity buckets with TTL ([05 §3](05_data_and_apis.md)) |
| [22 Docker](../NOTES/leacture/22_docker.md) | sandboxes, stack images, Compose on app hosts, Jib images |
| [23 Cloud deployment](../NOTES/leacture/23_cloud_deployment.md) | EC2, RDS, account safety, costs ([07](07_infrastructure_and_deployment.md)) |
| [24 Spring AI](../NOTES/leacture/24_spring_ai.md) · [25 Ollama](../NOTES/leacture/25_deepseek_ollama_spring_ai.md) | the AI tutor: tools, memory, streaming; Ollama locally ([02 §16](02_architecture.md)) |
| [26 Microservices](../NOTES/leacture/26_microservices.md) | the whole architecture: Eureka, gateway, resilience ([02](02_architecture.md)) |
| [27 Kafka](../NOTES/leacture/27_spring_boot_kafka.md) | events, outbox, DLTs, share groups ([04 §11](04_grading_engine.md), [05 §6](05_data_and_apis.md)) |
| [28 Linux](../NOTES/leacture/28_linux.md) | hosts, systemd, users and permissions, quotas, hardening ([03](03_sandbox_runtime.md)) |
| [29 Ansible](../NOTES/leacture/29_ansible.md) | host configuration and rolling deploys ([07 §8](07_infrastructure_and_deployment.md)) |
| [30 Jenkins](../NOTES/leacture/30_jenkins.md) | CI/CD and the challenge validation pipeline ([07 §10](07_infrastructure_and_deployment.md)) |
| [31 Terraform](../NOTES/leacture/31_terraform.md) | the whole AWS environment ([07 §7](07_infrastructure_and_deployment.md)) |
| [32 Training extras](../NOTES/leacture/32_training_module_extras.md) | Actuator and metrics, OpenAPI, validation, Mockito and test slices, executors |

---

## Versions this design was written against

Checked on Maven Central, npm and Docker Hub in December 2026. For Java libraries, **use the versions Spring Boot manages** (its BOM pins Hibernate, Flyway, Kafka clients, JUnit, Testcontainers and Micrometer). Override a managed version only for a specific fix, because newer releases (Flyway 13, for example) are not tested with Boot 4.2. Use the newest patch release when you start each phase.

| Area | Versions |
|---|---|
| Java and Spring | JDK 25 · Spring Boot 4.2.1 · Spring Framework 7.1 · Spring Security 7.2.1 · Spring Cloud 2026.0.1 · Spring Kafka 4.2.1 · Spring AI 2.1.1 (official Anthropic Java SDK underneath) |
| Persistence | Hibernate 7.4 · Flyway 12.11 · PostgreSQL 18 · MongoDB 8.2 · Valkey 9.2 |
| Messaging | Apache Kafka 4.4 (KRaft, share groups) |
| Libraries | ShedLock 7.12 · docker-java 3.7.1 · AWS SDK for Java 2.61 · commons-compress 1.28 · zstd-jni 1.6 · springdoc-openapi 3.3 · Micrometer 1.18 |
| Testing | JUnit Jupiter 6.1 · Mockito 5.24 · Testcontainers 2.0.5 · S3Mock 5.2 · Spring Cloud Contract 5.0 · Gatling 3.17 (Maven plugin 4.23) · Playwright 1.66 |
| Frontend | React 19.3 · Vite 8.4 · TypeScript 7.1 · monaco-editor 0.58 · @xterm/xterm 6.0 · TanStack Query 5 · React Router 8 |
| Stacks for candidates | Temurin 25 + Maven · Python 3.14 + Django 6.1 + pytest 9 · Node 26 LTS + Express 5.3 |
| Infrastructure | Terraform 1.17 · AWS provider 6.75 · ansible-core 2.22 · Jenkins LTS 2.580 · Jib 3.5.4 · gVisor (pinned dated release) |
| AI | Claude Opus 5.5 (`claude-opus-5-5`) by default; alternatives and costs in [02 §16.4](02_architecture.md) |

---

## Start here

1. Read [01](01_requirements.md) and [02](02_architecture.md) completely. Skim the rest.
2. Set up WSL2 and Docker on your laptop ([07 §13](07_infrastructure_and_deployment.md)).
3. Start Phase 0 ([09 §4](09_roadmap.md)).
