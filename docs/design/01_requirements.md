# 01 · Requirements and Scope

← [Back to the index](README.md)

This file says **what** DevAssess must do and **how well** (measurable targets). Everything else in these documents explains **how**.

---

## 1. Vision

DevAssess measures how well someone does real software engineering work, not how fast they solve puzzles.

- Each challenge is a small but realistic **repository with a ticket**: fix a race condition, add an endpoint, make a failing build pass.
- The candidate works in a **browser IDE** with files, a terminal and a live preview. They can run the **visible tests** whenever they like.
- On **Submit**, **hidden tests** grade the work in a fresh, isolated environment (the *clean room*).

The project has two goals:

1. **Product goal:** run practice sessions, timed assessments and contests safely, for real users on the public internet.
2. **Learning goal:** use the topics from the 32 lecture-note parts together in one coherent system.

When the two goals pull apart (for example, building our own auth server vs buying one), the documents say so. They choose the learning path only where it stays production-safe; see [ADR-011](10_decisions.md).

---

## 2. Users and roles

| Role | Who | Can do |
|---|---|---|
| `CANDIDATE` | anyone who signs in | practice, join contests, take assessments they are invited to, see their own results |
| `AUTHOR` | trusted content creators | create and version challenges, run validation, publish and retire versions |
| `REVIEWER` | interviewers in an organization | see results, diffs, playback and AI transcripts for their organization's assessments |
| `ORG_ADMIN` | a company's admin | create assessments, invite candidates, manage reviewers |
| `ADMIN` | platform operators | everything above, plus the operations console (sessions, nodes, queues, re-grade) |

Organizations (`REVIEWER`, `ORG_ADMIN`) arrive in Phase 7. Until then, `ADMIN` does reviews.

---

## 3. User journeys

### 3.1 Practice a challenge
1. Browse challenges and filter by stack, difficulty and tag.
2. Open one, read the ticket, and pick a stack (Java Spring Boot, Python Django or Node Express).
3. Click **Start**. The IDE opens with the ticket and the entry files already open: within 3 s if a pre-started sandbox is free, about 25 s otherwise.
4. Edit, use the terminal, run the visible tests, and preview the running app.
5. **Submit** as often as you like. A score per category arrives in about 1–2 minutes.
6. Leave and come back tomorrow: the workspace is restored from autosave.

### 3.2 Timed assessment (Phase 7; Phase 2 has a simple "timed mode")
1. Open the invite link and sign in.
2. Read the rules: time limit, AI policy, what is recorded. Accept to continue.
3. Start. The **server** starts the timer only when the IDE is ready.
4. Work, submit, or let the timer run out. At expiry the server submits the last saved state automatically, even if the browser is closed.
5. See "Submitted". The score is shown only if the organization allows it.

### 3.3 Contest (Phase 5)
1. Register before the start time. Contest pages show a countdown.
2. At the start, the problem set unlocks. Each problem is a repository challenge.
3. Every graded submission updates the **live leaderboard** (rank by points, then by time).
4. The leaderboard is frozen for the last 30 minutes. At the end, final standings are published.

### 3.4 Author a challenge (Phase 5; manual upload from Phase 2)
1. Write the challenge in the private challenges Git repository: the ticket, a starter repo per stack, hidden tests, a reference solution and the manifest.
2. Push. The Jenkins validation pipeline builds the images and checks that:
   - the reference solution passes every test, five runs in a row;
   - the starter fails the targeted tests;
   - grading finishes within its time budget.
3. If validation is green, publish the new version. Running sessions keep the version they started with.

### 3.5 Review a candidate (Phase 5 for admins, Phase 7 for organizations)
1. Open a finished session.
2. See the score per category, the per-test results (including hidden ones), and the diff against the starter.
3. Play back the timeline (edits, terminal commands, test runs, AI exchanges) at any speed.
4. Read the integrity signals (large pastes, long tab switches, AI usage). They are inputs for a human decision, never an automatic verdict.

---

## 4. Functional requirements

Phase numbers refer to the roadmap in [09_roadmap.md](09_roadmap.md).

### Accounts and access
| ID | Requirement | Phase |
|---|---|---|
| FR-1 | Sign in with GitHub or Google (OpenID Connect). Email and password are optional, later. | 1 |
| FR-2 | Role-based access (`CANDIDATE`, `AUTHOR`, `ADMIN`); org roles later | 1 / 7 |
| FR-3 | Export my data; delete my account (erasure within 30 days) | 6 |

### Catalog
| ID | Requirement | Phase |
|---|---|---|
| FR-4 | List and filter published challenges (stack, difficulty, tag), with cursor pagination | 0 |
| FR-5 | Challenge page: rendered ticket, available stacks, time limit, AI policy | 1 |

### Sessions and IDE
| ID | Requirement | Phase |
|---|---|---|
| FR-6 | Start a session for one challenge version and one stack; at most one active session per user per context | 1 |
| FR-7 | IDE with a file tree (modified/new/locked badges), multi-tab editor, several terminals and a ticket pane | 1 |
| FR-8 | Run the visible tests: live output plus a structured pass/fail list with assertion messages | 1 |
| FR-9 | Live preview for web apps (iframe) and an API tester panel for backend apps | 4 |
| FR-10 | Timer measured on the server, with warnings at 10 and 1 minutes left, and automatic submission at expiry | 2 |
| FR-11 | Reconnect after a network drop without losing work (at most 30 s of edits) | 4 |
| FR-12 | Practice sandboxes are suspended when idle and restored on return | 4 |
| FR-13 | Reset the workspace to the starter (with confirmation; recorded) | 4 |
| FR-14 | Only one browser tab controls a session at a time; a new tab takes over | 4 |

### Submission and grading
| ID | Requirement | Phase |
|---|---|---|
| FR-15 | Submit many times in practice; exactly one *final* submission in timed modes | 2 |
| FR-16 | Clean-room grading with hidden tests, weighted per test, scored per category | 2 |
| FR-17 | Results: visible tests in detail; hidden tests only by name, category and pass/fail | 2 |
| FR-18 | Diff of the submission against the starter | 4 |
| FR-19 | Re-grade a submission (after a test fix), with an audit trail | 5 |

### Contests, authoring, review, AI, notifications
| ID | Requirement | Phase |
|---|---|---|
| FR-20 | Scheduled contests: registration, start/end, problem set, freeze | 5 |
| FR-21 | Live leaderboard: top N, my rank, neighbours around me | 5 |
| FR-22 | Challenge packages are validated automatically, versioned and immutable once published | 5 |
| FR-23 | Session playback, diff, test details, AI transcript and integrity signals for reviewers | 5 |
| FR-24 | Scoped AI assistant whose policy is set per challenge (`OFF`, `CONCEPTS`, `HINTS`, `FULL`); every exchange is logged | 5 |
| FR-25 | Email and in-app notifications: result ready, invite, contest starting | 5 |
| FR-26 | Organization assessments with invite links and a results dashboard | 7 |
| FR-27 | Operations console: live sessions, nodes, warm pools, grading queue, kill sandbox, re-grade | 4 / 6 |

---

## 5. Non-functional requirements

Targets apply after Phase 6 unless a phase is named. "p95" means 95% of requests are at least this fast.

| Category | Requirement | Target |
|---|---|---|
| Availability | Public API and IDE | 99.5% per month (about 3.6 h of downtime); 99.9% later |
| Session start | Click **Start** → IDE usable | p95 ≤ 3 s with a pre-started (warm) sandbox; p95 ≤ 25 s cold |
| Terminal | Keystroke → echo | p95 ≤ 100 ms inside the region |
| File save | Edit → stored in the sandbox | p95 ≤ 250 ms |
| API latency | Plain reads / writes | p95 ≤ 200 ms / ≤ 400 ms (not counting provisioning or snapshots) |
| Grading latency | Submit → result | p95 ≤ 2 min at normal load; p95 ≤ 10 min in the last minutes of a contest |
| Durability | Work lost if a sandbox host dies | at most 30 s of edits (autosave RPO) |
| Durability | Accepted submission | never lost: stored in S3 *before* the API says "accepted"; job in Kafka with replication factor 3 |
| Capacity | Concurrent sessions | 50 (Phase 3) → 500 (Phase 6); a design path to 5,000 |
| Capacity | Grading throughput | 500 submissions graded within 10 min (contest end, Phase 6) |
| Security | Hidden-test leakage | none: hidden tests never enter a candidate's workspace and are never shown |
| Security | Sandbox network | no internet, no access to the VPC or the cloud metadata service |
| Isolation | Compromised sandbox | must not expose other users' data or any platform credential |
| Integrity | Score tampering | a candidate cannot change the tests or configuration that grade them |
| Fairness | Time limit | measured on the server; starts when the IDE is ready |
| Privacy | Account deletion | personal data erased within 30 days |
| Cost | Learning environment | about US$50–100 per month when used part-time and destroyed when idle (see [08 §9](08_operations.md)) |
| Operability | Releases | zero-downtime deploys; rollback within 10 min; every service has metrics, logs and traces |
| Accessibility | Non-editor screens | WCAG 2.2 AA (keyboard navigation, contrast, labels) |

---

## 6. Scope and non-goals

**In scope for the first production release (end of Phase 6):**
- practice and timed mode;
- contests and leaderboards;
- three stacks (Java Spring Boot, Python Django, Node Express);
- challenge authoring pipeline;
- scoped AI assistant;
- reviewer tools for admins;
- one AWS region.

**Not in scope (and why):**

| Non-goal | Reason |
|---|---|
| Webcam or screen proctoring | Privacy-heavy, legally sensitive, and not needed to learn the architecture |
| Mobile IDE | A repository IDE needs a keyboard and a large screen |
| Multi-region active-active | Disaster recovery by restore is enough at this scale (see [08 §10](08_operations.md)) |
| Payments and billing | No business model yet |
| Full language-server autocomplete for Java | `jdtls` needs about 1 GB of RAM per sandbox; added in Phase 7 if affordable |
| Candidates installing new packages from the internet | All dependencies are baked into images, so sandboxes stay offline |
| Running Docker inside the sandbox | Too much privilege; challenges that need a database get a grading-time service container instead |

---

## 7. Review of the research: what changed and why

The Gemini summary has the right core idea: **the candidate's live workspace and the grading environment are separate, and hidden tests never enter the workspace.** Everything else was checked against how these systems fail in production. Each row below is a change this design makes.

| # | The research said | Problem | This design | Where |
|---|---|---|---|---|
| 1 | A "Runtime Agent sidecar" runs **inside** the sandbox, while "zero credentials" go into the container | The candidate has a shell in that container and can kill or replace the agent. Also, uploads from inside would need credentials | The agent runs **on the host**, outside every container. It drives containers through the Docker API and reads workspace files from the host disk. No credential ever enters a container | [03 §2](03_sandbox_runtime.md) |
| 2 | Locked files get a padlock in the live workspace | The terminal can change anything; a lock cannot be enforced while the candidate has a shell | Padlocks are only hints. Enforcement happens **at grading**: only an allowlist of editable paths is taken from the submission, and everything else comes from the pristine starter | [04 §6](04_grading_engine.md) |
| 3 | A **denylist** of locked paths | A denylist misses new attack files (`conftest.py`, `junit-platform.properties`, `META-INF/services/...`) | Editable **allowlist**, plus deny patterns inside it | [04 §7](04_grading_engine.md) |
| 4 | Hidden tests run in the same container as candidate code | Candidate code shares a process with the test runner. It can read the tests, patch the runner, write a fake report, or call `System.exit(0)` | Prefer **black-box grading**: tests run in a separate grader-owned container and call the app over a private network. For in-process tests, use a canary test, an expected test set, grader-owned config, and never show logs | [04 §5, §7](04_grading_engine.md) |
| 5 | Results show "assertion diffs" | For hidden tests that leaks the test's expected values | Hidden tests show only name, category and pass/fail | [04 §10](04_grading_engine.md) |
| 6 | Preview at `{session}-3000.preview.yourdomain.com`, protected by the session cookie | Candidate HTML served from your own domain can attack your app (same-site requests, cookie tossing). Safari and Firefox block third-party cookies inside iframes | A **separate registrable domain**, an unguessable capability subdomain per preview, and `frame-ancestors` CSP | [06 §6](06_security.md) |
| 7 | "Redis/Kafka" job queue, as if interchangeable | Kafka consumer groups tie parallelism to the partition count, and one slow job blocks the records behind it | Kafka **share groups** (queues for Kafka, production-ready since Kafka 4.2): per-record acknowledgement and lock renewal. A fallback design exists for clusters without them | [04 §11](04_grading_engine.md) |
| 8 | Cold start under 3 s | Only true with **warm pools and pre-pulled images**. Pulling a 1–3 GB image takes 30–90 s | Images are pre-pulled when a challenge is published or a contest is scheduled. Warm pools are per stack profile, not per challenge | [03 §6–7](03_sandbox_runtime.md) |
| 9 | Snapshot "on Submit or timer expiry" | Who submits if the browser is closed? | A server-side expiry job submits automatically, with a short grace window. The timer starts when the IDE is ready | [02 §8.6](02_architecture.md) |
| 10 | Not covered: double-clicks and network retries on **Submit** | Duplicate submissions, double grading | `Idempotency-Key` header, plus a unique *final* submission per session | [05 §11](05_data_and_apis.md) |
| 11 | Not covered: reliable events | "Saved to the database but the event was lost" | Transactional outbox and idempotent consumers | [02 §10](02_architecture.md) |
| 12 | Not covered: lost or orphaned containers | Leaked compute, sessions with no sandbox | A reconciliation loop compares the desired state with the actual state | [03 §5](03_sandbox_runtime.md) |
| 13 | Not covered: host failure | A candidate loses an hour of work | Content-addressed autosave every 30 s, and restore on another host | [03 §12](03_sandbox_runtime.md) |
| 14 | `session_events` in PostgreSQL | High-volume append-only data overloads the main database | Kafka → MongoDB (bucket pattern) with a time-to-live (TTL) | [05 §3](05_data_and_apis.md) |
| 15 | Not covered: challenge quality | One flaky hidden test makes every contest score unfair | Validation gate: the reference solution passes five runs in a row, the starter fails, and grading fits its time budget | [04 §4](04_grading_engine.md) |
| 16 | "3–4 weeks MVP" | Unrealistic for one person who is also learning the tools | MVP in about 9 weeks, production-ready in about 24 weeks, part-time | [09](09_roadmap.md) |
| 17 | Next.js frontend | The IDE is a client-heavy single-page app; server rendering adds complexity without benefit | React + Vite SPA on S3 and CloudFront | [ADR-010](10_decisions.md) |
| 18 | Not covered: capacity and cost numbers | Reactive autoscaling is too slow for the last minutes of a contest; costs surprise you | Worked capacity numbers, scheduled pre-scaling, Spot instances for graders, a cost model | [08 §8–9](08_operations.md) |
| 19 | Not covered: abuse of free compute | Crypto-mining in practice sandboxes | Daily compute quotas and detection of sustained high CPU | [06 §5](06_security.md) |
| 20 | "Disable swap with `--memory-swap`" | Unclear | Set `--memory-swap` **equal to** `--memory`; that is how Docker disables swap | [03 §14](03_sandbox_runtime.md) |
| 21 | Firecracker cold start "~125 ms" | True, but it needs KVM (bare-metal or nested-virtualization instances) and much more operations work | Docker + gVisor first, behind a `SandboxProvider` interface; Firecracker or managed sandboxes later | [ADR-006](10_decisions.md) |
| 22 | The AI proxy "strips secrets" | Filtering is fragile | The AI service has **no permission** to read hidden tests at all; its tools can only read the candidate's own workspace | [06 §9](06_security.md) |
| 23 | Not covered: one test suite for many stacks | Authors would write the same hidden tests three times | Black-box HTTP tests grade the Java, Python and Node versions of the same API challenge with **one** suite | [04 §5](04_grading_engine.md) |

---

## 8. Glossary

| Term | Meaning here |
|---|---|
| **Challenge** | A problem, such as "fix double-spend in wallet transfers". It has versions |
| **Challenge version** | An immutable release of a challenge: ticket, stacks, tests, weights |
| **Stack variant** | One challenge version in one technology (for example, the Java Spring Boot variant of version 3) |
| **Stack profile** | A reusable environment family, such as `java-spring-maven@2`: base image, tools, build and test commands, report format |
| **Session** | One attempt by one user at one stack variant (practice, contest or assessment). Owned by `assessment-service` |
| **Sandbox** | The isolated container, plus its host directory, that serves a session. Owned by `workspace-service` |
| **Workspace** | The files under `/workspace` inside a sandbox |
| **Node / sandbox host** | An EC2 machine that runs sandboxes and one `sandbox-node-agent` |
| **Warm pool** | Sandboxes that are already started but not yet assigned, ready to be claimed in under a second |
| **Snapshot** | A frozen copy of a workspace: an *autosave* (incremental), a *submission* archive, or a *suspend* copy |
| **Submission** | A request to grade a snapshot. *Manual* (practice) or *final* (timed modes) |
| **Grading job** | One attempt to grade a submission in the clean room |
| **Clean room** | A brand-new container built from the pristine image, with only the allowed candidate files and the hidden tests, and no network |
| **Visible / hidden tests** | Tests the candidate can run / tests only the grader runs |
| **Black-box / in-process grading** | Tests call the running app from another container / tests run inside the candidate's build |
| **Canary test** | A hidden test that must **fail**; if it passes, the run was tampered with |
| **BFF** | *Backend for Frontend*: the gateway logs the user in and keeps the tokens; the browser only gets a session cookie |
| **Outbox** | A table written in the same transaction as the business change; a relay publishes its rows to Kafka |
| **Share group** | Kafka's queue mode (KIP-932): any consumer takes any record and acknowledges each record separately |
| **Capability URL** | A URL whose unguessable token *is* the permission, such as a preview subdomain |
| **RPO / RTO** | Recovery point objective (how much data you may lose) / recovery time objective (how long recovery may take) |
| **Valkey** | The open-source fork of Redis, run by the Linux Foundation. It has the same protocol and commands, and Spring Data Redis talks to it unchanged. "Redis" in these documents means Valkey (ElastiCache for Valkey on AWS) |
