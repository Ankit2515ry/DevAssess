# Running DevAssess locally (Complete Guide)

This guide covers everything needed to start, use, inspect, test, and stop **DevAssess** on one laptop using **Ubuntu (WSL2)** at zero cost.

> Run every command below from the **project root** (`~/code/DevAssess`) inside your **Ubuntu** terminal unless a step says otherwise. Always use `./mvnw` (not `mvn`, which on WSL may point to a Windows copy).

**Which part do I need?**
- New laptop, or you have the GitHub link or a ZIP of the repo: start at [Section 2](#2-first-time-setup), once.
- The project already works on this laptop: use the quick start below every day.
- Done for today: [Section 7](#7-stopping-everything).
- Want to know what each word of a command means: [COMMANDS_EXPLAINED.md](COMMANDS_EXPLAINED.md).

## Quick start (every day, after the first-time setup)

**Ubuntu Terminal 1** (infrastructure + backend):
```bash
cd ~/code/DevAssess
docker compose -f dev/compose.yml up -d --wait   # databases, Kafka, S3, mail (about 30 s)
dev/services.sh start                            # 12 core services (1–2 min)
dev/services.sh status                           # all should say "healthy"
```
Only if you need them: `dev/ollama.sh start` and `dev/services.sh start tutor` (AI tutor), `dev/services.sh start contests`, `dev/services.sh start review`.

**Ubuntu Terminal 2** (web page):
```bash
cd ~/code/DevAssess/frontend
npm run dev
```
Open <http://localhost:5173> and sign in with GitHub.

## Quick stop

`Ctrl+C` in Terminal 2, then in Terminal 1:
```bash
cd ~/code/DevAssess
dev/services.sh stop                     # all backend services, the optional ones too
dev/ollama.sh stop                       # only if you started the tutor
docker compose -f dev/compose.yml down   # containers; your data is kept (never add -v)
```
Details, partial stops and freeing memory: [Section 7](#7-stopping-everything).

---

## 1. Prerequisites

| Tool | Version used | Purpose |
|---|---|---|
| Java (Temurin JDK) | `25` | Backend services, daemons, challenge CLI |
| Node.js | `26` | React frontend (Vite) |
| Docker Engine + Compose | recent | Infrastructure containers, sandboxes, clean-room grading |
| Git | recent | Source control |
| `zstd` *(only for AI tutor)* | any | Unpacks the local Ollama download (`sudo apt install zstd`) |

Quick check:
```bash
java -version
node -v
docker compose version
```

---

## 2. First-time setup

Do this once per laptop. Section 1's tools must be installed first. WSL2, Ubuntu and Docker Engine: see `docs/HOW_TO_START.md` A1 (design 07 §13.1).

### 2.0 Get the code

Put the project **inside Ubuntu** (`~/code/DevAssess`), never in a Windows folder like `/mnt/c/...`: builds there are many times slower, and file permissions and line endings break.

**From the GitHub link** (best: you keep the Git history and can pull updates):
```bash
mkdir -p ~/code && cd ~/code
git clone https://github.com/Ankit2515ry/DevAssess.git
cd DevAssess
```
Later, to get new commits: `git pull`.

If the repository is private, GitHub asks you to sign in: give your GitHub user name and, as the password, a *personal access token* (GitHub → Settings → Developer settings → Personal access tokens), not your normal password. Never put the token in a file of the project.

**From a ZIP file** (for example *Code → Download ZIP* on GitHub). First copy the ZIP into Ubuntu; Windows' Downloads folder is `/mnt/c/Users/<you>/Downloads`:
```bash
sudo apt install unzip                      # once
mkdir -p ~/code && cd ~/code
cp /mnt/c/Users/<you>/Downloads/DevAssess-main.zip .
unzip DevAssess-main.zip
mv DevAssess-main DevAssess                 # GitHub adds "-main" to the folder name
cd DevAssess
chmod +x mvnw dev/*.sh scripts/*.sh tools/*.sh   # a ZIP can lose the "may run" flag of scripts
```
A ZIP has no Git history (`git status` says "not a git repository"). That's fine for running the project; to commit or pull, clone from GitHub instead.

> If a script fails with `/bin/bash^M: bad interpreter`, the files got Windows line endings (the ZIP was unpacked or edited on Windows). Unpack the ZIP inside Ubuntu as shown, or clone with Git.

**What the repository does not contain** (that's why the next steps exist): your `dev/.env` and `dev/.secrets/` (secrets), the database data, the built JARs (`target/`), `frontend/node_modules/`, the sandbox Docker images, and the tutor's model. A new laptop also starts with no users and no challenges.

### 2.1 Create `dev/.env` (secrets stay out of Git)
```bash
cp -n dev/.env.example dev/.env
```
Open `dev/.env` and replace every `change-me` placeholder with your own local values:
- `POSTGRES_PASSWORD`, `SERVICE_DB_PASSWORD`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`
- `GITHUB_CLIENT_ID` and `GITHUB_CLIENT_SECRET`: create a GitHub OAuth App at *GitHub → Settings → Developer settings → OAuth Apps → New OAuth App*:
  - **Homepage URL:** `http://localhost:5173`
  - **Authorization callback URL:** `http://localhost:9000/login/oauth2/code/github`
- Internal service secrets (`GATEWAY_CLIENT_SECRET`, `ASSESSMENT_CLIENT_SECRET`, `SUBMISSION_CLIENT_SECRET`, `CHALLENGE_CLI_SECRET`, `AI_ASSISTANT_CLIENT_SECRET`, `AGENT_SECRET`) are generated automatically by `dev/services.sh start`.

> Never commit `dev/.env` or `dev/.secrets/`. If you edit PostgreSQL passwords after the very first start, existing volumes keep the old password.

### 2.2 Install frontend packages
```bash
npm --prefix frontend ci
```

### 2.3 Build the backend JARs (and run all tests)
```bash
./mvnw verify
```
*(Fast rebuild without running tests when you already verified code: `./mvnw -DskipTests package`.)*

### 2.4 Build sandbox images & publish the 5 real challenges
```bash
dev/challenge.sh images
```
*(You publish them right after starting the infrastructure and core services in Section 3.)*

### 2.5 Optional: install local AI tutor (Ollama + `qwen3:4b-instruct`, ~4.3 GB)
Only needed if you want the **AI Tutor** tab:
```bash
sudo apt install zstd
dev/ollama.sh install
```
This asks for confirmation before downloading Ollama `0.40.25` (~1.8 GB) and `qwen3:4b-instruct` (~2.5 GB), verifies SHA-256, and removes the `.tar.zst` archive after unpacking.

---

## 3. Normal startup (in order)

### Ubuntu Terminal 1 — infrastructure and backend services
1. Start PostgreSQL, Valkey, Kafka, MongoDB, RustFS (S3), and Mailpit:
   ```bash
   cd ~/code/DevAssess
   docker compose -f dev/compose.yml up -d --wait
   ```
2. Start the **12 core services** (`discovery`, `config`, `identity`, `challenge`, `assessment`, `workspace`, `submission`, `sandbox-node-agent`, `grader-worker`, `stream-gateway`, `preview-proxy`, `edge-gateway`):
   ```bash
   dev/services.sh start
   ```
   *(First boot can take 1–2 minutes on a laptop. Check anytime with `dev/services.sh status`.)*
3. *(First time only, after services are healthy)* publish the 5 real challenges:
   ```bash
   dev/challenge.sh publish all
   ```
4. *(Optional features — start only what you need to save laptop RAM)*:
   ```bash
   dev/services.sh start contests     # leaderboard-service (8085) + notification-service (8088)
   dev/services.sh start review       # activity-service (8086, MongoDB recordings & replay)
   dev/ollama.sh start                # Ollama model server (127.0.0.1:11434)
   dev/services.sh start tutor        # ai-assistant-service (8087)
   dev/services.sh start second-node  # simulated 2nd sandbox host (7072/7073) for failover tests
   ```

> **Lighter mode (`local` profile):** put `PROFILE=local` before `dev/services.sh` (for example `PROFILE=local dev/services.sh start`) to run without `discovery-server` (Eureka) and `config-server`, using fixed localhost addresses.

### Ubuntu Terminal 2 — web page (Vite)
```bash
cd ~/code/DevAssess/frontend
npm run dev
```
Open **<http://localhost:5173>** in your browser and sign in with GitHub.

### Make yourself an administrator (once per user)
After signing in once:
```bash
dev/make-admin.sh            # lists users and their IDs
dev/make-admin.sh USER_ID    # grants ADMIN role
```
Sign out and sign back in on the web page so your new role enters your JWT.

*(To remove it: `dev/make-admin.sh USER_ID remove`.)*

---

## 4. Optional monitoring, CI, and developer tools

### 4.1 Observability stack (Prometheus, Alertmanager, Loki, Tempo, Grafana)
Kept in a separate Compose file so it uses **0 MB RAM** when stopped:
```bash
docker compose -f dev/compose.observability.yml up -d
```
Stop it anytime with:
```bash
docker compose -f dev/compose.observability.yml down
```

### 4.2 Local Jenkins CI
Requires `JENKINS_ADMIN_PASSWORD` and `DOCKER_GID` in `dev/.env` (see `dev/.env.example`):
```bash
docker compose --env-file dev/.env -f dev/jenkins/compose.yml up -d --build
```
Open **<http://localhost:8180>**, sign in as `admin`, open **devassess**, and click **Build Now**. Jenkins polls new **committed** code on `main` every minute.

---

## 5. All local URLs and ports

| What | Address | Notes |
|---|---|---|
| **Web app (React / Vite)** | <http://localhost:5173> | Main UI |
| Privacy & data export | <http://localhost:5173/privacy> | Download JSON / delete account |
| `security.txt` | <http://localhost:5173/.well-known/security.txt> | RFC 9116 contact info |
| Admin console | <http://localhost:5173/admin> | Needs `ADMIN` role |
| Public API (`edge-gateway`) | `http://localhost:8080/api/v1/...` | `401` without cookie session |
| Gateway health & metrics | <http://localhost:9080/actuator/health> / `/actuator/prometheus` | Management port only |
| Identity service | <http://localhost:9000/.well-known/openid-configuration> | Health/metrics on `:9001` |
| Challenge Swagger UI | <http://localhost:8081/swagger-ui.html> | OpenAPI explorer |
| Eureka dashboard | <http://localhost:8761> | Service registry (`dev` profile) |
| Config Server | <http://localhost:8888/challenge-service/default> | Reads `dev/config-repo/` |
| Stream gateway (WebSocket) | `ws://localhost:8090/v1/stream` | Health/metrics on `:9190` |
| Preview proxy | `http://<token>.preview.localhost:8091` | Health/metrics on `:9191` |
| Grader worker health/metrics | <http://localhost:8092/actuator/health> | Takes jobs from Kafka |
| Sandbox node agent health | <http://localhost:7071/actuator/health> | API on `127.0.0.1:7070` |
| Mailpit (caught emails) | <http://localhost:8025> | SMTP on `:1025` |
| RustFS (S3 console) | <http://localhost:9301/rustfs/console/> | S3 API on `:9300` |
| PostgreSQL | `localhost:5432` | One DB/user per service |
| Valkey (Redis API) | `localhost:6379` | Sessions, rate limits, rankings |
| Kafka | `localhost:9092` | Events & grading jobs |
| MongoDB | `localhost:27017` | Recordings (`activity` DB) |
| Ollama *(optional)* | `http://127.0.0.1:11434` | Local AI model |
| Grafana *(optional)* | <http://localhost:3000> | **DevAssess Overview** dashboard |
| Prometheus *(optional)* | <http://localhost:9090> | `/targets` and `/alerts` |
| Alertmanager *(optional)* | <http://localhost:9093> | Local alert receiver |
| Tempo / Loki *(optional)* | `:3200` (OTLP `:4318`) / `:3100` | Traces / logs |
| Jenkins *(optional)* | <http://localhost:8180> | Local CI |

---

## 6. Useful everyday commands

| Task | Command |
|---|---|
| Check all service statuses | `dev/services.sh status` |
| Restart one service | `dev/services.sh stop challenge-service && dev/services.sh start challenge-service` |
| Read a service log | `tail -f dev/.run/edge-gateway.log` (`Ctrl+C` stops reading, not the service) |
| Find errors in a service log | `grep -i error dev/.run/challenge-service.log \| tail -n 20` |
| Use your code change in one service | `./mvnw -pl services/challenge-service -am -DskipTests package`, then restart that service (row above) |
| Use a change in a daemon | same with `-pl daemons/grader-worker` (or `daemons/sandbox-node-agent`) |
| See which ports are in use | `ss -ltnp` |
| Check Docker containers | `docker compose -f dev/compose.yml ps` |
| Call the API as yourself | `dev/api.sh login`, then `dev/api.sh GET /api/v1/me` |
| Fill a running contest with 30 fake users | `dev/contest-rehearsal.sh <contest-slug>` |
| Verify final contest ranking math | `dev/contest-rehearsal.sh check <contest-slug>` |
| Check Ollama & GPU/CPU split | `dev/ollama.sh status` |
| Ask Ollama directly (without DevAssess) | `dev/ollama.sh ask "What is a record in Java?"` |
| Inspect / replay dead-letter Kafka topics | `tools/dlt-replay.sh list` / `inspect` / `replay` |
| Local sandbox & gateway security checks | `scripts/escape-suite.sh` |
| PostgreSQL backup & restore drill | `dev/backup-drill.sh` |
| Secrets & frontend dependency scan | `dev/security-scan.sh` |
| Generate CycloneDX SBOM inside JARs | `./mvnw -Psbom -DskipTests package` |
| Lightweight concurrency smoke test | `python3 load-tests/smoke-load.py http://127.0.0.1:8080/api/v1/me 100 10` |
| Frontend typecheck / tests / build | `npm --prefix frontend run typecheck && npm --prefix frontend test && npm --prefix frontend run build` |
| Timed session with short timer (testing) | `DEVASSESS_TIMED_LIMIT=3m dev/services.sh start assessment-service` |
| Practice idle suspend after 1 min (testing) | `DEVASSESS_IDLE_LIMIT=1m dev/services.sh start workspace-service` |

---

## 7. Stopping everything

### 7.1 Before you stop
- You don't need to finish an open session: your files are autosaved every 30 s, and you can continue a practice session after the next start (a timed session's clock keeps running while everything is stopped). Its sandbox container (`rj-…`) may keep running after you stop; the platform cleans it up at the next start.
- Use **End session** only for a practice session you're done with: it deletes the workspace and all changes (your results stay). **Submit and finish** also ends a session.

### 7.2 Stop everything (end of the day)
1. In **Ubuntu Terminal 2**, press `Ctrl+C` to stop Vite.
2. In **Ubuntu Terminal 1**:
   ```bash
   cd ~/code/DevAssess
   dev/services.sh stop                                   # optional services first, then the 12 core ones
   dev/ollama.sh stop                                     # if the tutor ran
   docker compose -f dev/compose.observability.yml down   # if monitoring ran
   docker compose -f dev/compose.yml down                 # infrastructure containers
   ```
3. Check that nothing is left:
   ```bash
   dev/services.sh status        # every line says "stopped"
   docker ps                     # no DevAssess containers (devassess-dev-..., rj-...)
   ```

> **Keep your data:** `docker compose down` keeps PostgreSQL, MongoDB, and RustFS data intact. **Do NOT add `-v`**, and don't run `docker system prune --volumes`, unless you want to permanently wipe all local databases and uploaded files.
>
> *(Note: Kafka uses `tmpfs`, so stopping `dev/compose.yml` clears Kafka topics. Restarting services recreates them automatically.)*

### 7.3 Stop only a part
| Stop | Command |
|---|---|
| The AI tutor (saves about 2.5 GB of GPU memory) | `dev/services.sh stop tutor` then `dev/ollama.sh stop` |
| Contests / review | `dev/services.sh stop contests` / `dev/services.sh stop review` |
| One service | `dev/services.sh stop challenge-service` |
| Only the web page | `Ctrl+C` in Terminal 2 |
| Pause the containers but keep them | `docker compose -f dev/compose.yml stop` (start again with `up -d --wait`) |

### 7.4 Free your laptop's memory completely
Stopping the services gives back most of the RAM. WSL2 itself still keeps some. To give everything back to Windows, run this in **Windows PowerShell** (not Ubuntu):
```powershell
wsl --shutdown
```
This closes all Ubuntu terminals. Next time, open Ubuntu again and use the quick start; Docker Engine starts with Ubuntu, and if `docker ps` says it can't connect, run `sudo service docker start`.

### 7.5 If something won't stop
- `dev/services.sh stop` says "still running after 40 seconds": run `dev/services.sh status`, then `kill <pid>` with the number from `pgrep -f <service-name>.jar`. Use `kill -9 <pid>` only if that fails too.
- Vite doesn't react to `Ctrl+C`: close Terminal 2, or `pkill -f vite`.

---

## 8. Common problems & fixes

- **Services fail immediately with `PSQLException` / connection refused:** Docker infrastructure isn't running yet. Run `docker compose -f dev/compose.yml up -d --wait`, then `dev/services.sh start`.
- **Forgot `dev/.env` error (`required variable ... is missing`):** run `cp -n dev/.env.example dev/.env` and fill in the `change-me` values.
- **`Port already in use`:** another process inside Ubuntu is listening on that port. Find it with `ss -ltnp`.
- **Windows DB tools show the wrong PostgreSQL/MongoDB:** if Windows has its own PostgreSQL or MongoDB installed, use `docker compose -f dev/compose.yml exec postgres psql -U postgres` inside Ubuntu to inspect container data.
- **Tutor says model is not running:** run `dev/ollama.sh start` (and confirm `dev/ollama.sh status` works).
- **Challenge doesn't start from the catalog:** only real published challenges have starter files. Run `dev/challenge.sh publish all` once the core services are healthy.
- **Need to diagnose an alert or stuck submission:** check the runbooks in `docs/runbooks/`.
