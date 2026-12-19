# DevAssess build progress

Claude reads this file at the start of every session and updates it when a step is done.

- **Status values:** `todo` · `doing` · `done YYYY-MM-DD`.
- **Batches:** since 2026-12-19, several steps are built together (about half a phase) and tested by hand once. Batch A is 0.4–0.8 (backend), batch B is 0.9–0.11 (frontend, Jenkins, acceptance).
- **Design references** like "07 §13" mean `docs/design/07_infrastructure_and_deployment.md`, section 13.

**Current phase: Phase 1 · Sign-in and a live workspace** ([09 §4](design/09_roadmap.md))

---

## Phase 0 · Foundations

### 0.1 Tools inside Ubuntu: done 2026-12-19
- **Goal:** JDK 25, Node 26 LTS, Git and Docker are ready inside Ubuntu (WSL2).
- **Design:** 07 §13.1–§13.2
- **Build:** nothing in the repository yet. Install with Claude's help, for example SDKMAN for Java and nvm for Node.
- **Manual test:**
  - `java -version` shows 25;
  - `node -v` shows v26;
  - `docker run --rm hello-world` prints "Hello from Docker!";
  - `docker compose version` works;
  - `git config user.name` is set.
- **Notes:** Java 25.0.5.1 (Temurin, SDKMAN), Node 26.15.1 (nvm), Docker 29.10.2, Compose 5.8.1. `mvn` in Ubuntu is the Windows copy, so always use `./mvnw`.

### 0.2 Repository skeleton: done 2026-12-19
- **Goal:** a multi-module Maven build that compiles and tests with one command.
- **Design:** 09 §2, "Versions" in the design README, ADR-001
- **Build:**
  - the root `pom.xml`: Java 25, with the Spring Boot 4.2.1 and Spring Cloud 2026.0.1 BOMs;
  - the Maven wrapper, `.gitignore`, `.editorconfig`;
  - aggregator POMs for `platform/` and `services/`.
- **Manual test:**
  - `./mvnw -v` uses Java 25;
  - `./mvnw verify` ends with BUILD SUCCESS;
  - `git status` shows no `target/` folders.
- **Notes:** Root POM inherits `spring-boot-starter-parent` and imports the Spring Cloud BOM. Wrapper uses Maven 3.10.3. The enforcer plugin requires JDK 25. No unit tests yet, because there is no Java code.

### 0.3 Local infrastructure: done 2026-12-19
- **Goal:** one command starts PostgreSQL, Valkey, Kafka, MongoDB, RustFS (S3) and Mailpit.
- **Design:** 07 §13.3; 05 §1 (one database and one user per service)
- **Build:**
  - `dev/compose.yml`;
  - `dev/postgres-init/`, which creates the databases and users;
  - `dev/README.md`, explaining how to start, stop and reset;
  - exact versions for the RustFS and Mailpit images instead of `latest`.
- **Manual test:**
  - `docker compose -f dev/compose.yml up -d`, then `docker compose -f dev/compose.yml ps` shows every container running;
  - `docker compose -f dev/compose.yml exec postgres psql -U postgres -P pager=off -c '\l'` lists one database per service;
  - `docker compose -f dev/compose.yml exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list` runs without errors;
  - Mailpit opens at http://localhost:8025, and the RustFS console at http://localhost:9301/rustfs/console/;
  - after `down` and `up` again, data in PostgreSQL is still there.
- **Notes:** Passwords are in `dev/.env` (ignored by Git). PostgreSQL, MongoDB and RustFS keep their data after `down`; Kafka, Valkey and Mailpit start empty. Windows already uses ports 5432 and 27017, so Windows database tools may reach the wrong server (see `dev/README.md`). About 600 MB of memory when idle.

### 0.4 Platform libraries: done 2026-12-19
- **Goal:** shared defaults that every service gets for free.
- **Design:** 09 §2 (`platform/`), 05 §8 (Problem Details), 08 §1.1 (JSON logs)
- **Build:**
  - `platform/platform-bom`;
  - `platform/web-starter`: Problem Details, JSON logging defaults, `/actuator/health`. Its error handling is for Spring MVC services; the gateway (WebFlux) gets its own in 0.8;
  - `platform/test-support`: a Testcontainers PostgreSQL base class.
- **Manual test:** `./mvnw verify` passes. Claude shows you the test that proves an unknown path returns `application/problem+json`. Read it and make sure you understand it.
- **Notes:** `platform-bom` has no parent, because the root POM imports it. Tests named `*IT` run in `verify`. Trace sending is off until Phase 3; trace ids still travel between services.

### 0.5 Discovery and configuration: done 2026-12-19
- **Goal:** services can find each other and read shared configuration.
- **Design:** 02 §4, 07 §12–§13.4, ADR-014
- **Build:**
  - `services/discovery-server` (Eureka, 8761);
  - `services/config-server` (8888), reading the local folder `dev/config-repo/` for now. The separate `devassess-config` repository comes in Phase 3.
  - `/actuator/health` on both servers.
  - Decide together how local runs use them: a `dev` profile with Eureka and Config Server on localhost, and the lighter `local` profile without them (07 §13.4).
- **Manual test:**
  - the Eureka dashboard opens at http://localhost:8761;
  - `curl -s localhost:8888/challenge-service/default` returns JSON with the shared settings.
- **Notes:** `dev` profile: Eureka and Config Server. `local` profile: fixed addresses. `dev/services.sh` starts and stops everything.

### 0.6 challenge-service: data model: done 2026-12-19
- **Goal:** the challenge tables and entities, tested against a real PostgreSQL.
- **Design:** 05 §2 (challenge tables), 02 §15 (package layout), ADR-021 (UUIDv7)
- **Build:** `services/challenge-service` with Flyway migrations, JPA entities, repositories and Testcontainers tests.
  - Not yet: `grader_revisions`, `outbox`, `processed_events` and `shedlock`. They are added in Phase 2, when they are first used.
- **Manual test:**
  - `./mvnw -pl services/challenge-service -am verify` passes;
  - start the service; then `\dt` in its database shows the tables and `flyway_schema_history`.
- **Notes:** Example challenges are in `db/seed`, loaded only by the `dev` and `local` profiles.

### 0.7a challenge-service: list with a cursor: done 2026-12-19
- **Goal:** FR-4, part 1: list published challenges page by page.
- **Design:** 05 §8–§9, 01 §4 (FR-4)
- **Build:**
  - `GET /api/v1/challenges` with `cursor` and `limit`;
  - seed data for local runs.
- **Manual test:**
  - `curl -s 'localhost:8081/api/v1/challenges?limit=2'` returns 2 items and a next cursor;
  - following the cursor returns the next items, with no duplicates;
  - a broken cursor returns 400 with Problem Details.
- **Notes:** Newest first. The cursor is the encoded id of the last item.

### 0.7b challenge-service: filters, details and API docs: done 2026-12-19
- **Goal:** FR-4, part 2: filter the catalog and open one challenge.
- **Design:** 05 §8–§9, 01 §4 (FR-4)
- **Build:**
  - filters `stack`, `difficulty`, `tag`, which also work together with the cursor;
  - `GET /api/v1/challenges/{slug}`;
  - OpenAPI with springdoc.
- **Manual test:**
  - a stack filter works, also across pages;
  - a known slug returns the details; an unknown slug returns 404 with Problem Details;
  - Swagger UI opens.
- **Notes:** The `stack` filter uses the family, for example `java-spring-maven`. Unpublished challenges answer 404.

### 0.8 edge-gateway: done 2026-12-19
- **Goal:** one public entry point on port 8080. There is no sign-in yet; that is Phase 1.
- **Design:** 02 §4, 02 §7.3 (timeouts), 05 §8 (errors)
- **Build:** `services/edge-gateway` (Spring Cloud Gateway, WebFlux):
  - route `/api/v1/challenges/**` to `lb://challenge-service`;
  - timeouts;
  - Problem Details when the service is down (WebFlux error handling, not the MVC one from `web-starter`);
  - `/actuator/health` on the management port 9080 (02 §4).
- **Manual test:**
  - the same curl through `localhost:8080` works;
  - Eureka shows both services;
  - stop challenge-service: the gateway answers 503 with Problem Details, not a stack trace;
  - start it again: it works again within about 30 s.
- **Notes:** 503 when a service is down, 504 after 10 s. Health is on port 9080. The circuit breaker is under Later.

### 0.9a Frontend skeleton: done 2026-12-19
- **Goal:** see the catalog in the browser.
- **Design:** 02 §14; "Versions" in the design README
- **Build:** `frontend/` with Vite, React, TypeScript, React Router and TanStack Query:
  - a plain challenge list page;
  - the dev server proxies `/api` to the gateway.
- **Manual test:**
  - `npm --prefix frontend run dev`, then open http://localhost:5173: the challenges appear;
  - in DevTools, the Network tab shows the request going to `/api/v1/challenges`.
- **Notes:** Vite passes `/api` to the gateway, so the browser sees one address.

### 0.9b Frontend: filters, "Load more" and errors: done 2026-12-19
- **Goal:** a catalog page that is pleasant to use.
- **Design:** 02 §14
- **Build:** filters, "Load more" and a friendly error state.
- **Manual test:**
  - the filters change the list;
  - "Load more" sends the cursor (check the Network tab in DevTools);
  - stop the gateway: the page shows a friendly error, not a blank screen.
- **Notes:** Filters live in the address bar. A page has 3 challenges, so the examples need several pages.

### 0.10a Jenkins on your laptop: done 2026-12-19
- **Goal:** Jenkins runs locally and can read the repository.
- **Design:** 07 §10 (simplified for local use); notes `30_jenkins.md` §7 and §12
- **Build:**
  - Jenkins LTS in Docker (`jenkins/jenkins:lts-jdk25`), on a host port other than 8080, which the gateway uses;
  - a basic `Jenkinsfile` that checks out the code and runs `./mvnw -v`.
  - Decide together how Jenkins reaches the repository: a GitHub repository, or the local folder mounted into the container.
- **Manual test:**
  - the Jenkins page opens and the pipeline is green;
  - break the `Jenkinsfile` on purpose: the pipeline turns red; revert: green again.
- **Notes:** Jenkins runs in Docker on port 8180 (`dev/jenkins/`) and reads commits from the local folder, because there is no GitHub remote.

### 0.10b Jenkins: full build and tests: done 2026-12-19
- **Goal:** every change is built and tested automatically.
- **Design:** 07 §10 (simplified for local use); notes `30_jenkins.md` §7 and §12
- **Build:**
  - access to Docker for Testcontainers;
  - the `Jenkinsfile` runs `./mvnw verify` and the frontend build, and publishes test reports.
- **Manual test:**
  - the pipeline is green;
  - make one test fail on purpose: the pipeline turns red and names the test;
  - revert: green again.
- **Notes:** Green on commit `bef7016` with 58 tests. On a copy of the project, a broken test turned the pipeline red and was named. Testcontainers inside a Jenkins container needs the Docker socket, so expect some debugging.

### 0.11 Phase 0 acceptance: done 2026-12-19
- **Goal:** prove Phase 0 is complete.
- **Design:** 09 §4 (Phase 0 acceptance), 09 §8 (Definition of Done)
- **Build:** nothing new; fix any gaps found.
- **Manual test:** run the four acceptance points from 09 §4, then write a short Phase 0 summary in `docs/log.md`.
- **Notes:** All four acceptance points of 09 §4 pass.

---

## Phase 1 · Sign-in and a live workspace

Built in three batches. Plan: 09 §4.

### 1A Sign-in: done 2026-12-19
- **Goal:** sign in with GitHub; the browser holds only a session cookie, no tokens.
- **Design:** 02 §8.1, 05 §2.1 and §9, 06 §3, ADR-011, ADR-012
- **Build:**
  - `services/identity-service`: Spring Authorization Server, GitHub login, users and roles, JWT signing keys;
  - `edge-gateway` as BFF: OAuth2 login, session in Valkey, token relay, CSRF, sign-out;
  - frontend: sign-in and sign-out, the user's name in the header.
- **Manual test:**
  - sign in with GitHub and see your name; in DevTools the cookie `RJSESSION` is HttpOnly and there are no tokens;
  - `/api/v1/me` without a session gives 401; a POST without the CSRF header gives 403;
  - sign out; the old cookie no longer works.
- **Notes:** Tested automatically with a stand-in for GitHub; the sign-in with real GitHub is still open (needs `GITHUB_CLIENT_ID` and `GITHUB_CLIENT_SECRET`). Every service now needs a token, so the catalog is no longer public. GitHub only for now. `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` and `GATEWAY_CLIENT_SECRET` are in `dev/.env`; the signing key is in `dev/.secrets/`.

### 1B Workspace backend: done 2026-12-19
- **Goal:** start a session and read and save files in a real container, through the API.
- **Design:** 02 §8.2, §9.1–§9.2; 03 §2–§4, §6, §8, §16, §18; 05 §2.3–§2.4; ADR-023 to ADR-026
- **Build:** `event-schemas`, `kafka-starter`, `outbox-starter`, the Java stack image, `sandbox-node-agent`, `assessment-service`, `workspace-service`, the first real challenge.
- **Manual test** (commands in `dev/README.md`, "Work with a session"):
  - start a session; it becomes `ACTIVE`, and `docker ps` shows its container;
  - read a file, save it, and see the change inside the container;
  - saving with an old ETag gives 412; `../../etc/passwd` gives 400; a symbolic link gives 409;
  - with Kafka stopped, a session still starts and becomes `ACTIVE` when Kafka returns;
  - ending the session removes the container.
- **Notes:** Tested automatically and in a live run with a stand-in for GitHub. Still open by hand: sign-in with real GitHub, and a session started by a real user (part of the 1C test). Only `todo-api-validation` can be started, after `dev/publish-challenge.sh`. One sandbox at a time (2 GB). Locally a sandbox is not a security boundary: run only your own code.

### 1C Browser IDE: doing
- **Goal:** solve the challenge in the browser.
- **Design:** 02 §8.3–§8.4, §14; 03 §9–§10; 05 §9–§10
- **Build:**
  - `services/stream-gateway` (8090): the WebSocket between browser and node agent, opened with a one-time ticket;
  - node agent: terminals in tmux, messages about changed files, visible test runs;
  - challenge page with the ticket, and the editor page: files, editor, terminals, test results;
  - `dev/services.sh` starts the services from copies of the JARs.
- **Manual test:** the five acceptance points of Phase 1 in 09 §4:
  - sign in with GitHub; the browser holds only the HttpOnly cookie;
  - start the Java session, change a file, run `mvn test` in the terminal;
  - reload the page: the same terminal, with its history;
  - run the visible tests and see each test as passed or failed;
  - `../../etc/passwd` and a symbolic link are refused.
- **Notes:** Built, waiting for the manual test. It includes the two open points of 1A and 1B: real GitHub, and a session started by a real user.

## Phase 2 · Submit and grade (the MVP)
Break into steps when Phase 1 is done. Plan: 09 §4.

## Phase 3 · AWS staging
Break into steps when Phase 2 is done. **Set up AWS Budgets before creating anything** (08 §9.1). Plan: 09 §4.

## Phase 4 · Multi-stack and resilience
Plan: 09 §4.

## Phase 5 · Contests, AI and review
Plan: 09 §4.

## Phase 6 · Hardening and launch
Plan: 09 §4.

## Phase 7 · After launch
Plan: 09 §4.

---

## Later (ideas that are not part of the current step)

- Circuit breaker per route in `edge-gateway` (02 §7.3). Timeouts and clean 503/504 answers are in place.
- Lint the frontend with `typescript-eslint` when it supports TypeScript 7 (8.76 does not). The strict compiler is on.
- Switch off springdoc and Swagger UI on AWS (Phase 3).
- Sign-in, still missing from design 06 §3: Google; revoking the whole chain when an old refresh token is used again (today the old token is only refused); signing keys with rotation.
- Before running several copies of a service: keep the short sign-in session of identity-service in Valkey, and share the token renewal between gateways (`SharedTokenRenewal`).
- Rate limits at the gateway (02 §7.3).
- Publish `UserRegistered` events (the outbox exists since 1B).
- Phase 2: `Idempotency-Key` when starting a session; JSON Schemas and contract tests for the events.
- Phase 3: node agent as root with `chown` and disk quotas (ADR-024); mTLS and port 8483 (ADR-025).
- Phase 4: live previews in the editor; one tab controls a session (FR-14, `session.takeover`); reset a workspace to the starter files (FR-13); sandbox network for previews (ADR-026); `LOST` and restore after a host fails; suspend idle sandboxes.
- The Docker tests of the node agent (`SandboxAgentIT`, `StreamIT`) are skipped in Jenkins, because Jenkins runs in a container and the test needs folders of the host.
- Phase 5: record terminal commands and test runs for the timeline (with `activity-service`); the countdown with the server's time, for contests.

## Decisions made while building

- [ADR-023](design/10_decisions.md#adr-023--the-outbox-arrives-in-phase-1): the outbox arrives in Phase 1
- [ADR-024](design/10_decisions.md#adr-024--the-local-node-agent-runs-without-root): the local node agent runs without root
- [ADR-025](design/10_decisions.md#adr-025--a-shared-secret-instead-of-mtls-on-one-computer): a shared secret instead of mTLS on one computer
- [ADR-026](design/10_decisions.md#adr-026--no-sandbox-network-until-live-previews): no sandbox network until live previews
