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
