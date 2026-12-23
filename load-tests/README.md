# Load and performance tests

Scripts for the local performance evaluation (batch 6E). The plan is [docs/performance/PLAN.md](../docs/performance/PLAN.md), and the results are in [docs/performance/](../docs/performance/README.md). Everything runs on this computer. Python scripts use only the standard library; Gatling comes from Maven Central.

| File | What it measures |
|---|---|
| `perflib.py` | Shared code: percentiles, environment record, HTTP client, open-model sender, resource recorder, Prometheus parser, a small WebSocket client |
| `test_perflib.py` | Unit tests for `perflib.py`: `python3 -m unittest discover -s load-tests -p 'test_*.py'` |
| `p1_build.py` | P1.1: `./mvnw verify`, frontend tests and build, bundle size, lines of code |
| `p1_startup.py` | P1.2: container, whole-platform and single-service start times |
| `p1_idle.py` | P1.3: memory and CPU with no traffic |
| `p1_grading.py` | P1.4: `dev/challenge.sh grade` on each reference solution (platform off) |
| `p1_ollama.py` | P1.5: the tutor's model alone (load, time to first text, tokens/s, VRAM) |
| `p1_signin_limiter.py` | P1.6: the per-IP sign-in limit (30 per minute) |
| `gatling/` | P2.1: `ApiCapacitySimulation`, GET requests at a fixed arrival rate |
| `p2_capacity.py` | P2.1/P2.2: runs Gatling in steps or repeats, and adds server metrics and resources |
| `p2_limiter.py` | P2.3: the per-user limit (20 per second, burst 40) |
| `p2_breaker.py` | P2.4: circuit breaker when challenge-service stops and comes back |
| `thread_cpu.py` | CPU per thread of one process, every few seconds (it found the gateway's bottleneck) |
| `sessions.py` | Shared code for P3: practice sessions, workspace, stream, terminal |
| `p3_session_start.py` | P3.1: session start until the terminal shows output |
| `p3_terminal.py` | P3.2: ping and keystroke round trips over the WebSocket |
| `p3_visible_tests.py` | P3.3: Run tests until the result arrives |
| `p3_submission.py` | P3.4: submission end to end, split by database timestamps |
| `p3_history.py` | P3.4b: earlier submissions in the database (read-only) |
| `p3_tutor.py` | P3.5: the AI tutor through the gateway |
| `backup-db.sh` | Saves every PostgreSQL database before P3 |
| `smoke-load.py` | The old 6D smoke test (closed model; not used for the results) |

## Before you start

- Infrastructure and services: `docker compose -f dev/compose.yml up -d --wait`, then `dev/services.sh start`.
- P2 and P3 need a sign-in. Open http://localhost:5173 (`cd frontend && npm run dev`), sign in with GitHub, then run `dev/api.sh login` and paste the `RJSESSION` cookie. The scripts read `dev/.run/session-cookie` while they run and never print it. No script reads `dev/.env` or `dev/.secrets/`.
- P3 adds practice sessions, submissions and tutor messages to the dev database. Run `load-tests/backup-db.sh` first.
- Keep the laptop plugged in, and don't run builds during measurements.

## Commands

```bash
python3 load-tests/p1_build.py                    # about 15 minutes
python3 load-tests/p1_startup.py containers 3     # services must be stopped
python3 load-tests/p1_startup.py platform 3
python3 load-tests/p1_idle.py 120 300
python3 load-tests/p1_startup.py single 3
python3 load-tests/p1_grading.py 5
dev/ollama.sh start && python3 load-tests/p1_ollama.py 10 && dev/ollama.sh stop
python3 load-tests/p1_signin_limiter.py           # sign-in is blocked for a minute afterwards

# P2.1 needs the per-user limit raised, only for this test:
dev/services.sh stop edge-gateway
SPRING_APPLICATION_JSON='{"devassess":{"rate-limit":{"general":{"replenish":100000,"burst":200000}}}}' \
  dev/services.sh start edge-gateway
python3 load-tests/p2_capacity.py knee catalog    # then me, sessions, mix; stops at the first step that breaks the SLO
# After a failing step the gateway has usually run out of heap and no longer answers: stop it
# (kill -9 "$(cat dev/.run/edge-gateway.pid)" if dev/services.sh stop gives up) and start it again as above.
python3 load-tests/p2_capacity.py repeat mix 500 3 120         # 3 runs of 120 s just below the knee (600 here)
python3 load-tests/p2_capacity.py repeat catalog 300 3 120     # P2.2 at about half the knee: gateway time minus service time
# Optional, in a second terminal while a test runs: CPU per thread of the gateway
python3 load-tests/thread_cpu.py "$(cat dev/.run/edge-gateway.pid)" 1800 5 load-tests/out/gateway-threads.log
# back to the normal limit for P2.3 and later:
dev/services.sh stop edge-gateway && dev/services.sh start edge-gateway
# A freshly started gateway often opens a circuit breaker on its first burst (docs/performance, "What limits
# the platform", point 3), so warm it first under the limit: 15 req/s for 60 s
(cd load-tests && python3 -c 'import perflib; perflib.open_load("/api/v1/challenges", rate=15, seconds=60)')
python3 load-tests/p2_limiter.py
python3 load-tests/p2_breaker.py

load-tests/backup-db.sh
python3 load-tests/p3_history.py
python3 load-tests/p3_session_start.py 10 5 5
python3 load-tests/p3_terminal.py 1000
python3 load-tests/p3_visible_tests.py 10 10 10
python3 load-tests/p3_submission.py 10
dev/ollama.sh start && dev/services.sh start tutor
python3 load-tests/p3_tutor.py
dev/services.sh stop tutor && dev/ollama.sh stop
```

Each script prints a short summary and saves the full result as JSON in `docs/performance/results/`. Raw data (logs, one row per request, resource samples) goes to `load-tests/out/`, which Git ignores. Gatling's HTML reports are in `load-tests/gatling/target/gatling/`.

## How to read the numbers

- CPU 100 = one logical CPU fully busy; the laptop has 8 (800).
- Latencies are measured from the planned send time (open model), so a slow server can't hide its delay by slowing the sender.
- The Python scripts use nearest-rank percentiles. Gatling computes its own percentiles, in whole milliseconds.
- A step test keeps the earlier steps of the same workload unless it measures the same rate again. A step test that
  starts above 100/s, and every repeat, begins with 60 s of load that isn't recorded: a freshly started (cold)
  gateway broke at 450/s, which a warm one handled.
- Errors in a step's 15-s settle phase don't count for the SLO, but the result keeps them (`settle`), together with
  the calls the gateway's circuit breakers saw (`breakers`).
- The scripts check the gateway's limit with 100 requests in one second. With the normal limit at most 60 pass
  (40 at once, then 20 more each whole second), so some get 429; with the raised limit none does. A 503 there means
  a circuit breaker is open: wait 15 s and run again.
- The load generator runs on the same laptop, pinned to CPUs 6 and 7. A run counts only if Gatling's average CPU stays under 160 (80% of its two CPUs).
