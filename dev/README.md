# Local infrastructure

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

## Addresses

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
