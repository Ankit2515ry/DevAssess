# DevAssess

A repository-based coding assessment platform built as Spring Boot microservices with a React browser IDE, isolated Docker sandboxes, clean-room hidden-test grading, timed sessions, contests, live rankings, session replay, re-grading, and a local AI tutor.

Everything runs locally on one laptop at zero cost. Cloud deployment (AWS) is designed but intentionally postponed ([ADR-031](docs/design/10_decisions.md#adr-031--everything-on-the-laptop-first-aws-last)).

## Documentation

| Guide | What's inside |
|---|---|
| **[docs/RUNNING_GUIDE.md](docs/RUNNING_GUIDE.md)** | Full step-by-step guide to running everything locally (infra, core & optional services, frontend, AI tutor, observability, Jenkins, ports, troubleshooting) |
| **[docs/ADDING_A_CHALLENGE.md](docs/ADDING_A_CHALLENGE.md)** | Complete guide to adding, validating, grading, and publishing a new coding problem (`IN_PROCESS` and `BLACK_BOX`) |
| [docs/PROJECT_CONTEXT.md](docs/PROJECT_CONTEXT.md) | Architecture, modules, API endpoints, database tables, auth flow, and Kafka topics |
| [docs/PROGRESS.md](docs/PROGRESS.md) | Build status of every phase and batch |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Current state, last test results, and next steps |
| [docs/log.md](docs/log.md) | Developer learning log |
| [docs/design/README.md](docs/design/README.md) | Complete system design (`01`–`10`) and ADRs |
| [docs/runbooks/](docs/runbooks/) | Actionable incident runbooks for alerts and failures |
| [dev/README.md](dev/README.md) | Local development reference notes |

## Quick start

Run from the project root in **Ubuntu (WSL2)**:

```bash
# 1. Start infrastructure (PostgreSQL, Valkey, Kafka, MongoDB, RustFS, Mailpit)
docker compose -f dev/compose.yml up -d --wait

# 2. Start the 12 core services (after building JARs with ./mvnw verify)
dev/services.sh start

# 3. Start the web app (in a second terminal)
npm --prefix frontend run dev
```

Open **<http://localhost:5173>**. For first-time setup (`dev/.env`, GitHub OAuth app, challenge publishing, optional `contests`, `review`, `tutor`, `observability`, and `jenkins`), see **[docs/RUNNING_GUIDE.md](docs/RUNNING_GUIDE.md)**.

## Tech stack

- **Backend:** Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1 (Gateway, Eureka, Config), Maven Wrapper
- **Frontend:** React 19.3, TypeScript 7.1 (strict), Vite 8.4, TanStack Query 5, Monaco, xterm
- **Data:** PostgreSQL 18.7 (one DB per service), MongoDB 8.2, Valkey 9.2, Kafka 4.4, RustFS (S3 API)
- **Auth & Security:** GitHub OAuth2 → Spring Authorization Server (JWT, refresh-token reuse detection) → BFF cookie gateway (CSRF, Resilience4j circuit breakers, Valkey rate limits)
- **AI Tutor:** Spring AI 2.1.1 with local Ollama (`qwen3:4b-instruct`)
- **Observability (optional):** Prometheus, Alertmanager, Loki, Tempo, Grafana
- **CI & Supply chain:** Local Jenkins, CycloneDX SBOM (`-Psbom`), `.gitleaks.toml`, local escape suite, backup drill
