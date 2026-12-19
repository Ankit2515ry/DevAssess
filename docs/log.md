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
