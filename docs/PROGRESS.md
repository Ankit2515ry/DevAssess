# DevAssess build progress

Claude reads this file at the start of every session and updates it when a step is done.

- **Status values:** `todo` · `doing` · `done YYYY-MM-DD`.
- **Step size:** small on purpose. Each step is built *and tested by hand* in one sitting of 1–3 hours.
- **Design references** like "07 §13" mean `docs/design/07_infrastructure_and_deployment.md`, section 13.

**Current phase: Phase 0 · Foundations** ([09 §4](design/09_roadmap.md))

---

## Phase 0 · Foundations

### 0.1 Tools inside Ubuntu: todo
- **Goal:** JDK 25, Node 26 LTS, Git and Docker are ready inside Ubuntu (WSL2).
- **Design:** 07 §13.1–§13.2
- **Build:** nothing in the repository yet. Install with Claude's help, for example SDKMAN for Java and nvm for Node.
- **Manual test:**
  - `java -version` shows 25;
  - `node -v` shows v26;
  - `docker run --rm hello-world` prints "Hello from Docker!";
  - `docker compose version` works;
  - `git config user.name` is set.
- **Notes:**

### 0.2 Repository skeleton: todo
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
- **Notes:**

### 0.3 Local infrastructure: todo
- **Goal:** one command starts PostgreSQL, Valkey, Kafka, MongoDB, RustFS (S3) and Mailpit.
- **Design:** 07 §13.3; 05 §1 (one database and one user per service)
- **Build:**
  - `dev/compose.yml`;
  - `dev/postgres-init/`, which creates the databases and users;
  - `dev/README.md`, explaining how to start, stop and reset.
- **Manual test:**
  - `docker compose -f dev/compose.yml up -d`, then `docker compose -f dev/compose.yml ps` shows every container running;
  - `docker compose -f dev/compose.yml exec postgres psql -U postgres -c '\l'` lists one database per service;
  - `docker compose -f dev/compose.yml exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list` runs without errors;
  - Mailpit opens at http://localhost:8025, and the RustFS console at http://localhost:9301;
  - after `down` and `up` again, data in PostgreSQL is still there.
- **Notes:**

### 0.4 Platform libraries: todo
- **Goal:** shared defaults that every service gets for free.
- **Design:** 09 §2 (`platform/`), 05 §8 (Problem Details), 08 §1.1 (JSON logs)
- **Build:**
  - `platform/platform-bom`;
  - `platform/web-starter`: Problem Details, JSON logging defaults;
  - `platform/test-support`: a Testcontainers PostgreSQL base class.
- **Manual test:** `./mvnw verify` passes. Claude shows you the test that proves an unknown path returns `application/problem+json`. Read it and make sure you understand it.
- **Notes:**

### 0.5 Discovery and configuration: todo
- **Goal:** services can find each other and read shared configuration.
- **Design:** 02 §4, 07 §12–§13.4, ADR-014
- **Build:**
  - `services/discovery-server` (Eureka, 8761);
  - `services/config-server` (8888), reading the local folder `dev/config-repo/` for now. The separate `devassess-config` repository comes in Phase 3.
  - Decide together how local runs use them: a `dev` profile with Eureka and Config Server on localhost, and the lighter `local` profile without them (07 §13.4).
- **Manual test:**
  - the Eureka dashboard opens at http://localhost:8761;
  - `curl -s localhost:8888/challenge-service/default` returns JSON with the shared settings.
- **Notes:**

### 0.6 challenge-service: data model: todo
- **Goal:** the challenge tables and entities, tested against a real PostgreSQL.
- **Design:** 05 §2 (challenge tables), 02 §15 (package layout), ADR-021 (UUIDv7)
- **Build:** `services/challenge-service` with Flyway migrations, JPA entities, repositories and Testcontainers tests.
- **Manual test:**
  - `./mvnw -pl services/challenge-service -am verify` passes;
  - start the service; then `\dt` in its database shows the tables and `flyway_schema_history`.
- **Notes:**

### 0.7 challenge-service: catalog API: todo
- **Goal:** FR-4: list and filter published challenges with cursor pagination.
- **Design:** 05 §8–§9, 01 §4 (FR-4)
- **Build:**
  - `GET /api/v1/challenges` (filters `stack`, `difficulty`, `tag`; `cursor`, `limit`);
  - `GET /api/v1/challenges/{slug}`;
  - seed data for local runs;
  - OpenAPI with springdoc.
- **Manual test:**
  - `curl -s 'localhost:8081/api/v1/challenges?limit=2'` returns 2 items and a next cursor;
  - following the cursor returns the next items, with no duplicates;
  - a stack filter works;
  - a broken cursor returns 400 with Problem Details;
  - Swagger UI opens.
- **Notes:**

### 0.8 edge-gateway: todo
- **Goal:** one public entry point on port 8080. There is no sign-in yet; that is Phase 1.
- **Design:** 02 §4, 02 §7.3 (timeouts), 05 §8 (errors)
- **Build:** `services/edge-gateway` (Spring Cloud Gateway, WebFlux):
  - route `/api/v1/challenges/**` to `lb://challenge-service`;
  - timeouts;
  - Problem Details when the service is down.
- **Manual test:**
  - the same curl through `localhost:8080` works;
  - Eureka shows both services;
  - stop challenge-service: the gateway answers 503 with Problem Details, not a stack trace;
  - start it again: it works again within about 30 s.
- **Notes:**

### 0.9 Frontend skeleton: todo
- **Goal:** see the catalog in the browser.
- **Design:** 02 §14; "Versions" in the design README
- **Build:** `frontend/` with Vite, React, TypeScript, React Router and TanStack Query:
  - a challenge list page with filters and "Load more";
  - the dev server proxies `/api` to the gateway.
- **Manual test:**
  - `npm --prefix frontend run dev`, then open http://localhost:5173: the challenges appear;
  - the filters change the list;
  - "Load more" sends the cursor (check the Network tab in DevTools);
  - stop the gateway: the page shows a friendly error, not a blank screen.
- **Notes:**

### 0.10 Jenkins on your laptop: todo
- **Goal:** every change is built and tested automatically.
- **Design:** 07 §10 (simplified for local use); notes `30_jenkins.md` §7 and §12
- **Build:**
  - Jenkins LTS in Docker (`jenkins/jenkins:lts-jdk25`), with access to Docker for Testcontainers;
  - a `Jenkinsfile` that runs `./mvnw verify` and the frontend build, and publishes test reports.
- **Manual test:**
  - the pipeline is green;
  - make one test fail on purpose: the pipeline turns red and names the test;
  - revert: green again.
- **Notes:** Testcontainers inside a Jenkins container needs the Docker socket, so expect some debugging. Jenkins must also reach the repository: either a GitHub repository, if you push there, or the local folder mounted into the container.

### 0.11 Phase 0 acceptance: todo
- **Goal:** prove Phase 0 is complete.
- **Design:** 09 §4 (Phase 0 acceptance), 09 §8 (Definition of Done)
- **Build:** nothing new; fix any gaps found.
- **Manual test:** run the four acceptance points from 09 §4, then write a short Phase 0 summary in `docs/log.md`.
- **Notes:**

---

## Phase 1 · Sign-in and a live workspace
Break this phase into steps when Phase 0 is done (prompt C9 in `docs/HOW_TO_START.md`). Plan: 09 §4.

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

-

## Decisions made while building

- (link each new ADR added to `docs/design/10_decisions.md`)
