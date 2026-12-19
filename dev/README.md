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

The infrastructure must be running first. After changing code: stop, `./mvnw verify`, start.

Two profiles:

- **`dev`** (normal): with Eureka and the Config Server, which reads `dev/config-repo/`.
- **`local`** (lighter): only identity-service, challenge-service and edge-gateway, with fixed addresses. Put `PROFILE=local` in front of each command, for example `PROFILE=local dev/services.sh start`.

| What | Address |
|---|---|
| Public API (gateway) | <http://localhost:8080/api/v1/challenges> (401 until you sign in on the web page) |
| Sign-in (identity-service) | <http://localhost:9000/.well-known/openid-configuration> |
| Gateway health | <http://localhost:9080/actuator/health> |
| API documentation (Swagger UI) | <http://localhost:8081/swagger-ui.html> |
| Eureka dashboard | <http://localhost:8761> |
| Configuration of a service | <http://localhost:8888/challenge-service/default> |

## Sign-in with GitHub

`dev/.env` needs three values:

- `GITHUB_CLIENT_ID` and `GITHUB_CLIENT_SECRET`: on GitHub, open *Settings > Developer settings > OAuth Apps > New OAuth App*. Homepage URL: `http://localhost:5173`. Authorization callback URL: `http://localhost:9000/login/oauth2/code/github`.
- `GATEWAY_CLIENT_SECRET`: any long random text, for example from `openssl rand -hex 24`.

Restart identity-service after changing the GitHub values. After changing `GATEWAY_CLIENT_SECRET`, restart edge-gateway too.

`dev/services.sh start` creates the key that signs the tokens, `dev/.secrets/jwt-signing-key.pem`. Git ignores it. If you delete it, everybody has to sign in again.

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
