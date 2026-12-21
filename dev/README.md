# Local development

## Infrastructure

PostgreSQL, Valkey, Kafka, MongoDB, RustFS (S3) and Mailpit for development, all in Docker.
Run every command in the **Ubuntu** terminal, from the project folder (`~/code/DevAssess`).

## First time only

```bash
cp -n dev/.env.example dev/.env
```

Open `dev/.env` and replace each `change-me`. Git ignores this file. Do this **before** the first start: PostgreSQL reads the passwords only once, when its volume is empty.

## Daily use

| I want to | Command |
|---|---|
| start everything and wait until it is ready | `docker compose -f dev/compose.yml up -d --wait` |
| see what is running | `docker compose -f dev/compose.yml ps` |
| read one container's log | `docker compose -f dev/compose.yml logs -f kafka` (`Ctrl+C` stops reading) |
| start only some containers | `docker compose -f dev/compose.yml up -d --wait postgres kafka` |
| stop everything, keep the data | `docker compose -f dev/compose.yml down` |

`down` keeps PostgreSQL, MongoDB and RustFS data. Kafka, Valkey and Mailpit start empty again.

## The services

Build first; this creates the JAR files:

```bash
./mvnw verify
```

| I want to | Command |
|---|---|
| start all services | `dev/services.sh start` |
| see their state | `dev/services.sh status` |
| stop or start one | `dev/services.sh stop challenge-service`, then `dev/services.sh start challenge-service` |
| stop all | `dev/services.sh stop` |
| read a log | `tail -f dev/.run/challenge-service.log` (`Ctrl+C` stops reading) |
| read a log nicely | `jq -r '"\(.level) \(.message)"' dev/.run/challenge-service.log` |

The infrastructure must be running first. After changing code: `./mvnw verify`, then `dev/services.sh stop` and `dev/services.sh start`. Each service runs from its own copy of the JAR in `dev/.run/`, so you can build while they run.

Two profiles:

- **`dev`** (normal): with Eureka and the Config Server, which reads `dev/config-repo/`.
- **`local`** (lighter): without Eureka and the Config Server, with fixed addresses. Put `PROFILE=local` in front of each command, for example `PROFILE=local dev/services.sh start`.

| What | Address |
|---|---|
| Public API (gateway) | <http://localhost:8080/api/v1/challenges> (401 until you sign in on the web page) |
| Sign-in (identity-service) | <http://localhost:9000/.well-known/openid-configuration> |
| Browser connection of the editor (stream-gateway) | `ws://localhost:8090/v1/stream`, health: <http://localhost:9190/actuator/health> |
| Live previews (preview-proxy) | `http://<token>.preview.localhost:8091`, health: <http://localhost:9191/actuator/health> |
| Gateway health | <http://localhost:9080/actuator/health> |
| API documentation (Swagger UI) | <http://localhost:8081/swagger-ui.html> |
| Eureka dashboard | <http://localhost:8761> |
| Configuration of a service | <http://localhost:8888/challenge-service/default> |

## Sign-in with GitHub

`dev/.env` needs three values:

- `GITHUB_CLIENT_ID` and `GITHUB_CLIENT_SECRET`: on GitHub, open *Settings > Developer settings > OAuth Apps > New OAuth App*. Homepage URL: `http://localhost:5173`. Authorization callback URL: `http://localhost:9000/login/oauth2/code/github`.
- `GATEWAY_CLIENT_SECRET`: a random password between our own programs. `dev/services.sh start` adds it, and the others like it, if they are missing. `dev/services.sh secrets` only adds them.

Restart identity-service after changing the GitHub values. After changing `GATEWAY_CLIENT_SECRET`, restart edge-gateway too.

`dev/services.sh start` creates the key that signs the tokens, `dev/.secrets/jwt-signing-key.pem`. Git ignores it. If you delete it, everybody has to sign in again.

## Work with a session

First publish the challenges (see "Challenges" below). Then start the web page, open **Reject invalid todo items** and click **Start practice**. In the editor:

- **Files** save by themselves after a short pause in typing. `Ctrl+S` saves immediately. `M` means modified, `U` means new, and a lock means that changes to this file don't count for grading.
- **Terminals** (up to 4) keep running when you reload or close the page. To select text with the mouse, hold `Shift`. The command `exit` ends a terminal.
- **Run tests** in the tab **Tests** starts the visible tests next to your terminals and lists what passed and failed.
- If a file changes in the terminal while you have unsaved changes, choose **Keep mine** or **Take disk version**.
- **Submit** stores your files and grades them with hidden tests. The tab **Results** shows the progress and the points. In practice you can submit as often as you like, with at most 3 submissions waiting.
- **Preview** shows your running program next to the editor. Start it in a terminal first; the tab names the command. **API tester** in the same tab sends single requests.
- **Changes** compares your files with the starter files.
- **Start over** brings back the starter files. Your current files are lost.
- Every 30 seconds, changed files are backed up. The time of the last backup is above the editor. Not included: `target`, `node_modules`, hidden folders such as `.git`, and files over 5 MB.
- Only one tab controls a session. The other one offers **Use this tab**.
- **End session** deletes the container and its files.

The files are in `dev/.run/sandboxes/workspaces/`, and `docker ps --filter label=rj.sandbox` shows the containers. Only one sandbox runs at a time; the next one waits up to 3 minutes for memory. Sandboxes survive a restart of the services.

### Timed sessions

**Start timed** starts the timer when the workspace is ready. You submit once with **Submit and finish**. When the time is over, the server submits for you, even if the page is closed.

To try it without waiting an hour, start assessment-service with a short limit for every timed session:

```bash
dev/services.sh stop assessment-service
DEVASSESS_TIMED_LIMIT=3m dev/services.sh start assessment-service
```

Stop and start it without the variable to get the normal times back.

### Idle workspaces

A practice workspace without an open page is suspended after 20 minutes: its files are backed up and its container is deleted. When you open the session again, it comes back. To try it without waiting:

```bash
dev/services.sh stop workspace-service
DEVASSESS_IDLE_LIMIT=1m dev/services.sh start workspace-service
```

Stop and start it without the variable to get 20 minutes back.

## Contests

Contests need two more services, which are not part of the normal start. Start them **before** you create a contest:

```bash
dev/services.sh start contests
```

They are `leaderboard-service` (8085) and `notification-service` (8088), and need about 500 MB together. Without them, the rest of DevAssess works, and the bell next to your name is missing. `dev/services.sh stop contests` stops them.

- An administrator creates a contest under **Contests > New contest**. `dev/make-admin.sh` makes you one (see "The operations page").
- Everybody registers **before** the start. The problems appear at the start.
- **Submit** can be used as often as you like. **Submit and finish** closes the workspace of the problem. At the end, open workspaces are submitted by themselves.
- Emails go to Mailpit, <http://localhost:8025>, and never to a real address. Registered people get a reminder 15 minutes before the start.

`dev/contest-rehearsal.sh CONTEST` fills a running contest with 30 invented people and their results. `CONTEST` is the last part of the address of its page. After the final ranking, `dev/contest-rehearsal.sh check CONTEST` calculates it again in Python and compares.

`docker compose down` empties Kafka. A contest that was created while the two services were stopped is then unknown to them, so create a new one.

## Reviews

Timed sessions and contests can be recorded, so that an administrator can replay them. This needs one more service (8086, about 250 MB), which stores the recordings in MongoDB:

```bash
dev/services.sh start review
```

- Start it **before** the session. Without it, sessions work as usual. The page keeps some minutes of events, and after that the recording has a gap.
- **Administration > Reviews** lists the recorded sessions. **Grade again** repeats the grading after a correction of hidden tests. **Audit log** shows who looked at what.
- `dev/services.sh stop review` stops it.

## The AI tutor

A chat next to the editor. It reads the files of the session and gives as much help as the challenge allows (`aiPolicy` in `challenge.config.json`: `OFF`, `CONCEPTS`, `HINTS` or `FULL`). The model runs on this computer with [Ollama](https://ollama.com): no account, no key, no cost, and no code leaves the computer.

Once:

```bash
sudo apt install zstd        # unpacks the download
dev/ollama.sh install        # 1.8 GB Ollama and 2.5 GB model; asks first
```

Then, whenever you want the tutor:

```bash
dev/ollama.sh start
dev/services.sh start tutor  # 8087, about 250 MB
```

- `dev/ollama.sh status` shows the model and whether it runs on the graphics card. `dev/ollama.sh ask "..."` asks the model directly.
- The first answer takes longer, because the model is loaded. After 10 minutes without a question, the graphics memory is free again.
- Sessions, submissions and reviews work without the tutor. The panel then says that it is not available.
- Stop both with `dev/services.sh stop tutor` and `dev/ollama.sh stop`.
- Another model: download it with Ollama, then change `spring.ai.ollama.chat.model` in `services/ai-assistant-service` and `MODEL` in `dev/ollama.sh`. It must be able to use tools.

## The operations page

Administrators see the computers, sandboxes, warm sandboxes and the grading queue under **Operations** in the menu of their name. `dev/make-admin.sh` lists the users; `dev/make-admin.sh USER_ID` makes one an administrator, and `dev/make-admin.sh USER_ID remove` takes the role away. Sign out and in again afterwards.

**Warm sandboxes** wait, already started, for the next session. Each one needs 0.75 to 1.5 GB, so the target is 0 on this computer. With target 1, the next session starts from it.

### Try the loss of a host

`dev/services.sh start second-node` starts a second node agent (ports 7072 and 7073) that plays a second computer. Stop the first one with `dev/services.sh stop sandbox-node-agent`: after about 30 seconds, its session moves to the second. Afterwards start the first one again, end the session, and run `dev/services.sh stop second-node`.

### The same through the API

`dev/api.sh` calls the API as you. Sign in on the web page, then run `dev/api.sh login` and paste the value of the cookie `RJSESSION` (F12 > Application > Cookies). The cookie is like a password: don't share it.

| I want to | Command |
|---|---|
| start a session | `dev/api.sh POST /api/v1/sessions '{"challengeSlug":"todo-api-validation","stackProfile":"java-spring-maven@1"}'` |
| see my sessions | `dev/api.sh GET /api/v1/me/sessions` |
| list the files | `dev/api.sh GET /api/v1/sessions/ID/tree` |
| read a file | `dev/api.sh GET /api/v1/sessions/ID/files/pom.xml` |
| submit; repeat it with the same key and you get the same submission | `dev/api.sh POST /api/v1/sessions/ID/submissions '{"kind":"MANUAL"}' -H "Idempotency-Key: $(uuidgen)"` |
| see a result | `dev/api.sh GET /api/v1/submissions/SUBMISSION_ID` |
| end the session, delete its container and files | `dev/api.sh POST /api/v1/sessions/ID:end` |

**Run only your own code in a sandbox.** On this computer the containers use the normal Docker runtime, which is no safe border against hostile code.

## Challenges

A challenge is a folder in `dev/challenges/` (design 04 §2). The services must be running for `publish`; the other commands need only Docker.

| I want to | Command |
|---|---|
| check a challenge: the starter must fail, the solution must pass 5 times | `dev/challenge.sh validate todo-api-validation` |
| check, upload and show it in the catalog | `dev/challenge.sh publish todo-api-validation` |
| do it for all challenges | `dev/challenge.sh publish all` |
| grade a folder without the platform | `dev/challenge.sh grade todo-api-validation FOLDER` |
| build the images again after changing `stacks/` | `dev/challenge.sh images` |

These challenges have files and hidden tests; the other entries of the catalog are only examples:

| Challenge | Stack | Graded by |
|---|---|---|
| `todo-api-validation` | Java Spring | tests inside the build |
| `orders-n-plus-one` | Java Spring | tests inside the build |
| `ticket-booking-race` | Java Spring | HTTP tests against the running app |
| `library-loans` | Python Django | tests inside the project (pytest) |
| `rate-limiter` | Node Express | HTTP tests against the running app |

Checking takes about two minutes per Java challenge, and less than one minute for Python and Node. The result is kept in `dev/.build/`, so an unchanged challenge is not checked again. The first call also builds the images, which takes some minutes more.

grader-worker runs one job at a time with 2 GB. `docker ps --filter label=rj.grader=true` shows its containers. `validate`, `grade` and `publish` use the same label, and a starting grader removes all of them, so do not restart it while one of these commands is running.

## The web page

Needs the services above. First time, and after `package.json` changed:

```bash
npm --prefix frontend ci
```

| I want to | Command |
|---|---|
| start the page | `npm --prefix frontend run dev`, then open <http://localhost:5173> (`Ctrl+C` stops it) |
| run its tests | `npm --prefix frontend test` |
| check types and build it | `npm --prefix frontend run build` |

The page reloads by itself when you save a file in `frontend/src`. It sends `/api`, `/oauth2`, `/login/oauth2` and `/logout` requests to the gateway on port 8080.

## Jenkins

Jenkins builds and tests the commits on `main` of this folder. It cannot see changes that are not committed. Stop the services first if your computer gets slow.

`dev/.env` needs `JENKINS_ADMIN_PASSWORD` and `DOCKER_GID`; `dev/.env.example` explains both.

| I want to | Command |
|---|---|
| start it (the first time takes some minutes) | `docker compose --env-file dev/.env -f dev/jenkins/compose.yml up -d --build` |
| stop it, keep its history | `docker compose --env-file dev/.env -f dev/jenkins/compose.yml down` |
| read its log | `docker compose --env-file dev/.env -f dev/jenkins/compose.yml logs -f` |

Open <http://localhost:8180>, sign in as `admin`, open **devassess** and click **Build Now** once. After that first build, Jenkins looks for new commits every minute.

Jenkins can use Docker on this computer, because the tests start databases. That gives it full control over Docker, so use this setup only locally and only for our own code.

## Infrastructure addresses

| What | Address | Sign-in |
|---|---|---|
| PostgreSQL | `localhost:5432` | database `challenge`, user `challenge_svc`, and so on; `SERVICE_DB_PASSWORD` in `dev/.env` |
| Valkey | `localhost:6379` | none |
| Kafka | `localhost:9092` | none |
| MongoDB | `localhost:27017` | none |
| RustFS, S3 API | `http://localhost:9300` | `S3_ACCESS_KEY` and `S3_SECRET_KEY` in `dev/.env` |
| RustFS console | <http://localhost:9301/rustfs/console/> | the same two values |
| Mailpit | <http://localhost:8025> (SMTP on 1025) | none |

The ports are open only to this computer.

## Observability (optional)

Every service exposes `/actuator/prometheus` on its management port. To keep laptop memory free, Prometheus, Alertmanager, Loki, Tempo and Grafana live in a separate Compose file (capped around ~900 MB total when running, 0 MB when stopped):

```bash
docker compose -f dev/compose.observability.yml up -d
docker compose -f dev/compose.observability.yml down
```

- Grafana: <http://localhost:3000> (no login locally; includes the **DevAssess Overview** dashboard)
- Prometheus: <http://localhost:9090> (`/targets` and `/alerts`)
- Alertmanager: <http://localhost:9093>
- Tempo OTLP HTTP receiver: `http://localhost:4318/v1/traces` (disabled by default in services so no errors appear when Tempo is stopped)
- Dead-letter helper: `tools/dlt-replay.sh list | inspect <topic.dlt> | replay <topic.dlt> <target>`
- Runbooks: `docs/runbooks/`

## Security, backup & load tests

| I want to | Command |
|---|---|
| run local sandbox escape & gateway checks | `scripts/escape-suite.sh` |
| scan secrets & frontend dependencies | `dev/security-scan.sh` (uses `gitleaks` / `trivy` if installed) |
| generate CycloneDX SBOM files | `./mvnw -Psbom -DskipTests package` |
| run PostgreSQL backup & restore drill | `dev/backup-drill.sh` (uses temp `_drill_tmp_*` DBs, drops them after) |
| run a lightweight concurrency smoke test | `python3 load-tests/smoke-load.py` |

For the full 500-user Gatling staging scenarios and gVisor escape checks on AWS, see `docs/design/08_operations.md §8.5` and `docs/design/06_security.md §14.1`.

## Delete all data and start again

**This permanently deletes the local PostgreSQL, MongoDB and RustFS data.** The `-v` removes the volumes.

```bash
docker compose -f dev/compose.yml down -v
docker compose -f dev/compose.yml up -d --wait
```

You need this after changing a password in `dev/.env` or a script in `dev/postgres-init/`, because those scripts run only on an empty volume.

## Problems

- **A Windows program shows the wrong database.** If PostgreSQL or MongoDB is also installed on Windows, `localhost:5432` or `localhost:27017` in a *Windows* program can reach that one. Our services run inside Ubuntu and reach the containers. To look at the container's data, use `docker compose -f dev/compose.yml exec postgres psql -U postgres`.
- **`required variable ... is missing a value`:** `dev/.env` does not exist yet. See "First time only".
- **`port is already allocated` or `address already in use`:** something else inside Ubuntu uses that port. Find it with `ss -ltnp`.
- **A container is not `healthy`:** read its log with the command above.
