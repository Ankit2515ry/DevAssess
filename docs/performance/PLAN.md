# Performance evaluation plan (batch 6E)

Approved 2026-12-23. The goal is honest, measured numbers about DevAssess on one laptop: concurrency, throughput, latency, status codes, resource use and end-to-end times. The results go to [README.md](README.md) and [results/](results/). The scripts are in [load-tests/](../../load-tests/).

## Limits that shape the plan

- **20 requests per second per user.** The gateway limits each signed-in user to 20 requests per second with a burst of 40 (`GatewayResilienceConfig`), and the key is the user id. With one test user, any test above 20 req/s measures the limiter. For the capacity tests only, edge-gateway is restarted with the existing properties `devassess.rate-limit.general.replenish` and `.burst` raised through `SPRING_APPLICATION_JSON`. No code or config file changes.
- **One real user.** Sign-in is GitHub only. The mock sign-in provider for load tests exists only in staging (design 08 §8.5). The tests send many parallel requests as one user, not as many users.
- **One sandbox, one grader, one GPU.** The node agent has 2048 MB, enough for one Java sandbox. The grader runs one job at a time (ADR-029). Ollama answers one question at a time (`OLLAMA_NUM_PARALLEL=1`). These get one-at-a-time timings, not concurrency tests.
- **One machine.** The load tool and the platform share the laptop and talk over loopback, with no real network and no TLS. Every number says so.

## Method

- **Open workload:** requests arrive at a fixed rate (Poisson arrivals), whether or not earlier answers have come back. A closed tool waits for each answer before sending the next request, so a stall slows the tool down too and disappears from the numbers ("coordinated omission"). Latency is measured from the planned send time.
- **Percentiles:** p50, p95, p99 and the maximum, plus the error rate and the status codes. Nearest-rank method.
- **Knee:** the rate goes up in steps. Capacity is the highest step where p95 stays under the SLO (GET under 200 ms, design 08 §3) and errors stay under 0.1%.
- **Little's law:** requests in flight = rate × time per request.
- **Repeats:** 3 runs for each headline number; we report the middle value and the spread.
- **Cross-check:** `/actuator/prometheus` is read before and after each run, and the server-side numbers are compared with the client-side ones.
- **Resources:** every second, CPU and memory for each JVM (`/proc`), each container (cgroup v2), the whole machine (CPU, memory, swap, pressure) and the GPU (`nvidia-smi`).
- **Load generator:** pinned to 2 of the 8 logical CPUs (`taskset -c 6,7`). A run doesn't count if the generator uses more than about 80% of them.
- **Conditions:** laptop plugged in, no builds running during measurements. Each result records the commit, the versions, the JVM flags (`-Xmx256m`) and the running services.

## Tests

| # | What | How |
|---|---|---|
| P1.1 | Build and tests | Full `./mvnw verify`; frontend tests and production build |
| P1.2 | Startup | Containers ×3; whole platform from cold ×3; each service restarted alone ×3 |
| P1.3 | Idle footprint | Core services and containers left idle for 5 minutes |
| P1.4 | Grading engine per stack | `dev/challenge.sh grade` on each reference solution, with the platform off |
| P1.5 | Model alone | Ollama API: cold load, then 3 fixed prompts ×10 |
| P1.6 | Sign-in limiter | 40 quick requests to `/oauth2/authorization/rj` (the path the web page uses); 30 should pass, then 429 |
| P2.1 | API capacity | Gatling step test on the catalog, `/api/v1/me`, `/api/v1/me/sessions` and a mix |
| P2.2 | Gateway cost | At half the knee rate: the gateway's average time minus the service's average time |
| P2.3 | Rate limiter | Normal limits, one user sending 100 req/s for 30 s |
| P2.4 | Circuit breaker | 15 req/s on the catalog; challenge-service stopped at 30 s and started again at 90 s |
| P3.1 | Session start (cold) | Start practice, wait for a ready sandbox and the terminal's `ready` message, end the session |
| P3.2 | Terminal round trip | Ping and answer to stream-gateway, and keystroke and echo through the sandbox's shell |
| P3.3 | Visible tests | Run tests ×10 per stack |
| P3.4 | Submission | Reference solution ×10, result over the event stream; database timestamps split the time |
| P3.5 | AI tutor | 20 fixed questions: time to first token, total time, tokens/s, VRAM |
| P3.6 | Load on the laptop | The resource recorder runs through P2 and P3 |

Optional, only if asked: time to grade everything again, warm-pool starts, recovery after killing the grader, and page load in a real browser.

## Data and secrets

- P1 and P2 write no app data, only short-lived keys in Valkey. P3 adds practice sessions, submissions and tutor messages to the dev database. Before P3, `load-tests/backup-db.sh` saves every PostgreSQL database to `dev/.run/perf-backup/`.
- The scripts read the session cookie from `dev/.run/session-cookie` (written by `dev/api.sh login`) while they run. They never print or copy it. No script reads `dev/.env` or `dev/.secrets/`. Result files contain no cookies or tokens.

## Resume wording

- X-Y-Z: "Accomplished [X], as measured by [Y], by doing [Z]."
- Give the percentile, the load, the error rate and the environment ("measured on one laptop"), and keep the scripts and raw results in the repository.
- Don't claim "500 users" or "scales to …". That figure comes from the design's capacity estimate (08 §8), not from a measurement.
- Don't claim "X% faster" without a measured before and after. Round down.
