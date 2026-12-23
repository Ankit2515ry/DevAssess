# DevAssess performance on one laptop

Measured on 2026-12-23 at commit `159aee2` (batch 6E). Every number here comes from a run whose result file is in [results/](results/); nothing is estimated. The generated tables are in [RESULTS.md](RESULTS.md), the plan and method in [PLAN.md](PLAN.md), and the scripts in [load-tests/](../../load-tests/README.md).

## In short

- **API:** through the gateway, the platform sustained **500 requests per second** in 3 runs of 2 minutes each. p95 was **36 ms**, with at most 2 errors in 60,000. The ceiling is about 600 req/s, set by one thread in the gateway.
- **Coding sandbox:** a new sandbox is usable in **under 1 second** (median 0.8–1.0 s, at most 1.7 s; the target is 25 s). A keystroke comes back from its shell in **2.5 ms** (p99 3.5 ms).
- **Grading:** a submission is graded **13 s** after the click (median of 10, all graded 100 of 100). Visible tests take 6.4 s for Java, 0.8 s for Python and 0.3 s for Node.
- **Tutor:** a local model with 4 billion parameters, on the laptop's 4 GB GPU, starts answering in **0.6 s** (median) and finishes a typical answer in **2.7 s**, writing about **19 tokens per second**.
- **Protection:** the rate limiter let through exactly its quota (640 of 3,000 requests). The circuit breaker opened 0.55 s after a service stopped, and answered in 8 ms instead of letting requests hang.
- **Three limits found, with evidence:**
  - one Valkey client thread caps the gateway at about 600 req/s;
  - above that rate, the gateway's heap fills and it stops answering;
  - a hidden bulkhead of 25 calls per route (a library default) turns short stalls into 10-second outages.

## The test machine

One laptop: AMD Ryzen 7 5800HS (8 logical CPUs given to WSL2), 9.7 GiB of memory and 4 GiB of swap, NVIDIA RTX 3050 Laptop GPU with 4 GB, Ubuntu 24.04 on WSL2, Java 25, Docker 29. The 12 platform services run as separate JVMs with `-Xmx256m` (`dev/services.sh`); PostgreSQL, Kafka, MongoDB, Valkey, an S3 mock and Mailpit run in containers.

The load generator runs on the same laptop, pinned to 2 of the 8 CPUs, and talks to the platform over loopback without TLS. So the numbers show the limits of the software on this machine, not what a user would see over a network.

## How it was measured

- **Open workload.** Requests arrive at a fixed average rate (random, Poisson arrivals), whether or not earlier ones have been answered, like real users. A tool that waits for each answer before sending the next request slows down together with the server and hides its stalls ("coordinated omission").
- **Steps.** The rate goes up in steps of 60 measured seconds, each after 15 seconds of settling. A step is within the SLO when p95 is at most 200 ms and at most 0.1% of requests fail (design 08 §3). The test stops at the first step that fails.
- **Warm-up.** A freshly started gateway broke at 450 req/s, which a warm one handled, so a test that starts high, and every repeated run, first gets 60 seconds of load that isn't recorded.
- **Cross-checks.** The server's own metrics (`/actuator/prometheus`) are read before and after every run, CPU and memory of every JVM and container every second, and the generator's CPU (a run counts only if it stays under 80% of its 2 CPUs; it never went above 15%).
- **Percentiles.** Python scripts use the nearest-rank method; Gatling computes its own, in whole milliseconds.
- **Changes made while running**, each after the first runs showed why:
  - finer steps between 400 and 600 req/s;
  - the warm-up;
  - recording the errors of the settle phase and the circuit breakers' counters;
  - checking the gateway's limit with 100 requests instead of 60;
  - in the P3 scripts, a heartbeat on the terminal stream, like the browser's;
  - waiting until a new session is ACTIVE, and until the gateway has found a tutor that was just started, before using them.

## Results

### Build and tests (P1.1)

| Measure | Result |
|---|---|
| `./mvnw verify`, all 30 modules | 14.2 min, 0 failures |
| Backend tests | 365: 164 unit tests (18 classes) and 201 integration tests (23 classes) against real PostgreSQL, Kafka, MongoDB, Valkey and S3 in Testcontainers |
| Frontend tests (Vitest) | 98, all pass |
| Frontend production build | 3.4–4.7 s (two runs) |
| First page load | 451.5 KiB, 137.6 KiB gzipped, in 2 files. The code editor (Monaco, most of the 15 MiB of JavaScript) loads only when a session opens. |
| Code size | Java: 20,957 lines in 300 files, plus 8,854 lines of tests. TypeScript: 6,693 lines, plus 1,968 lines of tests. SQL migrations: 817 lines in 29 files. |

### Startup and idle footprint (P1.2, P1.3)

- The 6 containers are healthy after 11.4–11.6 s.
- All 12 services, started together, are healthy after 58.4 / 60.0 / 61.6 s (min / median / max of 3). All 8 CPUs are busy the whole time, so startup is limited by CPU: one service started alone is healthy after 3.5 s (config-server) to 10.0 s (challenge-service), but 5–7 times slower when all start at once.
- Idle, the 12 JVMs use 4,336 MB of memory together (255–460 MB each) and the containers 1,101 MB (Kafka alone 663 MB). The laptop then has 6.6 of 9.7 GB in use, plus 1.2 GB of swap. Idle CPU is about 0.6 of one CPU, a fifth of it Kafka.

### Grading engine per stack (P1.4)

`dev/challenge.sh grade` on the starter plus the reference solution, 5 runs per challenge, with the platform off. Every run scored 100 of 100. The time includes about 1 s for the CLI's JVM to start.

| Challenge | Stack | Median (s) | Min – max (s) |
|---|---|---|---|
| todo-api-validation | Java (Spring, Maven) | 15.2 | 15.0 – 15.3 |
| orders-n-plus-one | Java | 18.5 | 18.3 – 19.2 |
| ticket-booking-race | Java | 14.5 | 14.3 – 15.3 |
| library-loans | Python (Django) | 4.7 | 4.7 – 4.9 |
| rate-limiter | Node (Express) | 9.5 | 9.4 – 9.6 |

### The tutor's model alone (P1.5)

Ollama with `qwen3:4b-instruct` on the RTX 3050: 2.8 GB loaded, 81% of it in GPU memory (8,192-token context). The first question after loading takes 8.6 s (7.8 s of it loading the model). Warm, over 10 runs each of 3 fixed prompts: the first words arrive after 81–128 ms (median), the model writes about 20–21 tokens per second, and a whole answer takes 2.0–3.9 s (median).

### Sign-in limit (P1.6)

40 quick sign-in requests from one address: exactly 30 pass (302 to the sign-in page), and from the 31st on the answer is 429, in 3.2 ms (median).

### API capacity (P2.1)

Gatling sends GET requests through edge-gateway as one signed-in user. The per-user limit (20 req/s) was raised for this test only, by restarting edge-gateway with `SPRING_APPLICATION_JSON`; nothing else changed.

**Catalog** (`GET /api/v1/challenges`, challenge-service and PostgreSQL behind the gateway):

| Offered req/s | p50 ms | p95 ms | p99 ms | Errors |
|---|---|---|---|---|
| 100 | 8 | 11 | 15 | 0 of 6,000 |
| 300 | 8 | 13 | 19 | 0 of 18,000 |
| 500 | 10 | 26 | 44 | 0 of 30,000 |
| 550 | 12 | 39 | 73 | 0 of 33,000 |
| 600 | 16 | 189 | 636 | 0 of 36,000 |
| 700 | – | – | – | all 42,000: the gateway stopped answering |

All steps are in [RESULTS.md](RESULTS.md). 600 req/s only just met the SLO, and an earlier run broke at 600 after about 20 seconds; 550 req/s is the rate with room to spare. On the server side, challenge-service took about 2.4 ms per request and the gateway 8–14 ms in total, up to 500 req/s (except the 400 req/s step, see below).

**User profile and sessions list** (`GET /api/v1/me` from identity-service, `GET /api/v1/me/sessions` from assessment-service):

| Offered req/s | `/me` p50 / p95 / p99 ms | `/me` errors | sessions p50 / p95 / p99 ms | sessions errors |
|---|---|---|---|---|
| 100 | 6 / 9 / 12 | 0 of 6,000 | 7 / 10 / 12 | 0 of 6,000 |
| 200 | 6 / 9 / 13 | 0 of 12,000 | 6 / 9 / 12 | 0 of 12,000 |
| 300 | 7 / 17 / 92 | 3,030 of 18,000 | 6 / 12 / 18 | 2,931 of 18,000 |

Both failed at 300 req/s for the same reason, and not because they were slow. The route's bulkhead, which allows 25 calls at a time, refused 5 calls at once. The circuit breaker counted them as failures, opened, and refused about 10 seconds of requests (see [What limits the platform](#what-limits-the-platform)). The services themselves took 1.1 ms (identity-service) and 1.6 ms (assessment-service) per request.

**Mix** (half catalog, a quarter each of the other two):

| Offered req/s | p50 ms | p95 ms | p99 ms | Errors |
|---|---|---|---|---|
| 200 | 7 | 10 | 13 | 0 of 12,000 |
| 400 | 9 | 20 | 30 | 0 of 24,000, but 3,000 of 6,000 in the 15 s of settling before it, when two breakers opened |
| 500 | 12 | 47 | 98 | 0 of 30,000 |
| 600 | 19 | 75 | 135 | 0 of 36,000 |
| 700 | – | – | – | all 42,000: the gateway stopped answering |

**Repeats.** Each rate was run 3 times for 120 s, after a warm-up that wasn't recorded (the gateway had just been restarted). Each value is the median of the 3 runs, with the lowest and highest in brackets.

| Workload, offered rate | p50 ms | p95 ms | p99 ms | max ms | Errors per run |
|---|---|---|---|---|---|
| Mix, 500 req/s | 11 (11–12) | 36 (30–38) | 65 (61–75) | 142 (128–184) | 0, 2 and 0 of 60,000 |
| Catalog, 300 req/s | 7 (7–7) | 12 (12–12) | 18 (16–18) | 82 (53–170) | 0, 1 and 0 of 36,000 |

The 3 errors were 503s for calls that failed within 0.3–0.4 ms without reaching a service. That is how the bulkhead described below refuses calls. They were too few to open a breaker.

### Gateway cost (P2.2)

At 300 req/s on the catalog, about half the knee, the gateway measured 8.11 ms per request on the server side (median of the 3 runs above). Of that, challenge-service took 2.26 ms, so **the gateway adds about 5.9 ms per request**. In that time it:
- reads the session from Valkey;
- checks the rate limit in Valkey;
- replaces the browser's cookie with the user's token;
- runs the circuit breaker;
- makes the second HTTP call.

Its single Valkey client thread was about 45% busy at this rate, which is about 1.5 ms of that thread's time per request. In the mix at 500 req/s, the gateway took 15.9 ms per request and the services 1.4–2.7 ms, so it added about 14 ms. Its Valkey thread was then about 71% busy, and requests started to wait for it.

### Rate limiter (P2.3)

One user sent 100 req/s to the catalog for 30 s, with the normal limit (a burst of 40, then 20 per second).

- **Passed:** 640 of the 3,000 requests. That's exactly the most the limit allows (40 + 20 × 30): 60 in the first second, then 20.0 per second. The other 2,360 got 429.
- **Cost of a refusal:** small. A 429 took 5.1 ms (p50) and 6.6 ms (p95) at the client, and 4.3 ms on average in the gateway. Accepted requests took 9.6 ms (p50) and 15.9 ms (p95).
- **Cross-check:** the gateway's own counters agree, with 2,360 × 429 and 640 × 200.
- **Refill in steps:** tokens come in whole-second steps, because the gateway's limiter script reads the time from Valkey in whole seconds. So 60 requests within one second can all pass, and the scripts now check the limit with 100.

### Circuit breaker (P2.4)

15 req/s to the catalog for 210 s; challenge-service was stopped at 30 s and started again at 90 s.

| Moment | What happened |
|---|---|
| Before the stop | 450 requests, all 200: p50 10.2 ms, p95 12.7 ms |
| Stop (30 s) | First 503 after 0.13 s. The breaker opened after 0.55 s, after 7 failed calls (9–48 ms each). |
| While open | 891 requests got a 503 at once from the fallback: p50 7.6 ms, max 19.9 ms. No request hung. |
| Start (90 s) | challenge-service was healthy 12.9 s later. |
| After healthy | The first 200 came 8.5 s later: the time to find the new instance through Eureka, and for the breaker's next trial call. |
| Whole run | 1,928 × 200 and 1,222 × 503 of 3,150 requests; no other answers. |

Users got 503 for 81.5 s: the 73 s that challenge-service was stopped or starting, plus those 8.5 s. The breaker failed fast, as designed.

### Session start from cold (P3.1)

20 practice sessions ran one at a time. Each one went through these steps:
1. the session starts;
2. its sandbox, a new Docker container with no warm pool, becomes READY;
3. the terminal stream is ready;
4. the shell prints its first output.

Each session was ended, and its sandbox removed, before the next one started. workspace-service's database confirms 20 new sandboxes in 20 different containers.

| Stack | Runs | Sandbox READY, s (p50 / max) | First terminal output, s (p50 / p95 / max) |
|---|---|---|---|
| Java (Spring, Maven) | 10 | 0.87 / 0.88 | 0.98 / 1.66 / 1.66 |
| Python (Django) | 5 | 0.67 / 0.88 | 0.81 / 0.97 / 0.97 |
| Node (Express) | 5 | 0.88 / 0.88 | 0.96 / 0.97 / 0.97 |

- **Within target:** every start was usable within 1.7 s. The design's target is 25 s for 95% of starts (08 §3), set for AWS, where a server may first have to download the image. Here the images are already on the laptop and the starter files are small.
- **Rounding:** the script asks for the sandbox's state every 0.2 s, so READY times are rounded up to that step.
- **The steps in between:** starting the session (the POST) took 26 ms (median), a stream ticket 13 ms, and the WebSocket from connecting to "ready" 20 ms (median; once 800 ms).
- **First start of the day:** with workspace-service and the node agent not yet used, it took 4.5 s to READY. That run stopped on a script error, so it isn't in the result file.

### Terminal round trip (P3.2)

1,000 samples of each, in an open Java practice session, with nothing else running in the sandbox:

| Round trip | p50 ms | p95 ms | p99 ms | max ms |
|---|---|---|---|---|
| Ping: browser to stream-gateway and back | 1.04 | 1.54 | 1.75 | 8.4 |
| Keystroke echo: one typed letter through stream-gateway, the node agent, tmux and bash, and back | 2.49 | 3.15 | 3.52 | 13.2 |

All of them were under the design's 100 ms target (08 §3). Over a real network, the network's own round-trip time comes on top.

### Visible tests (P3.3)

10 runs per stack, in one practice session per stack, measured from "Run tests" to the result on the stream. The starter code was tested as it is, so some tests fail; only the time counts.

| Stack | First run in a new sandbox, s | Later runs, s (p50, min – max) |
|---|---|---|
| Java (Spring, Maven) | 7.8 | 6.4 (6.2 – 6.6) |
| Python (Django) | 0.92 | 0.83 (0.81 – 0.90) |
| Node (Express) | 0.32 | 0.30 (0.29 – 0.33) |

All 30 runs finished. For Java, each run starts Maven inside the sandbox: it compiles, then runs the tests in a new JVM limited to 2 CPUs (`challenge.config.json`).

### Submission end to end (P3.4)

The reference solution of `todo-api-validation` (Java) was submitted 10 times, one at a time, at least 12 s apart (the limit is 6 per minute). The client measured from the submit request to the "graded" event on the result stream. The database's timestamps split each submission into waiting (snapshot, Kafka, queue) and grading.

| Measure | p50 s | min – max s |
|---|---|---|
| Client: submit to "graded" event | 13.06 | 12.96 – 17.55 |
| Database: submitted to graded | 13.01 | 12.91 – 16.25 |
| Waiting before the grader started | 0.23 | 0.17 – 2.46 |
| Grading (build and hidden tests in the grader's sandbox) | 12.78 | 12.66 – 13.79 |

- **Results:** all 10 were graded 100 of 100, and all within the design's target of 95% within 2 minutes (08 §3). The slowest was the first, which waited 2.46 s before the grader started.
- **The request's answer:** the submit request answered in 98–131 ms, and in 2.0 s the first time.
- **A typical run, as the stream showed it:** queued after 0.13 s, the build began at 0.22 s, the tests at 3.35 s, and "graded" came at 12.99 s.
- **Saving the result:** the database can't time this part alone, because the result and the attempt's end are written in one transaction, which gives both the same timestamp. The client got the "graded" event about 50 ms after the database's time.

### AI tutor end to end (P3.5)

20 fixed questions about `todo-api-validation` (8 asking for hints, 8 about concepts, 4 asking for the solution, which must be refused) went through the gateway to ai-assistant-service and the local model (`qwen3:4b-instruct` in Ollama on the RTX 3050). They ran in one practice session, at least 7 s apart (the limit is 10 per minute).

| Measure | p50 | p95 | max |
|---|---|---|---|
| First text on screen, s | 0.60 | 0.82 | 4.05 |
| Whole answer, s | 2.66 | 3.15 | 9.47 |
| Output, tokens per second | 19.0 | 20.2 | – |

- **All answered:** 20 of 20, and the token counts that ai-assistant-service stored (`ai_usage`) match all 20. The model used 2.4 GB of the GPU's 4 GB.
- **Reading files:** one hint question made the tutor read a file first. That answer took 4.05 s to its first text and 9.47 s in total. The other 7 hints and all concept questions were answered without reading files. In an earlier run of the same questions, no hint read a file, so the small model decides this itself.
- **Refusals:** the 4 requests for the solution were refused, in 1.98 s (median).
- **Cold start:** the first question after the tutor and the model had just been started took 16.5 s to the first text and 20.8 s in total. Most of that is loading the model (7.8 s alone in P1.5) and the service's first request. That run is kept in `load-tests/out/p3-tutor/`.
- **Two script fixes found by running it:** right after a start, the gateway needs a few seconds to find the tutor through Eureka (it answered 503 until then). And just after the sandbox is READY, the session isn't ACTIVE yet for a moment, so the first question got 409. The script now waits for both.

### Earlier submissions in the database (P3.4b)

The 10 submissions from manual testing were all graded. All of them were graded again later (2–3 attempts each), which changes their end time, so none of them can show the end-to-end time. Their first attempts waited 0.58 s (median) for the grader, and grading took 13.3 s (median). P3.4 measures the end-to-end time live.

## What limits the platform

1. **One thread in the gateway.** At 550–600 req/s, the gateway's single Valkey client thread (`lettuce-epollEventLoop`) was 71–80% busy, while each of its 8 HTTP threads was about 10% busy (recorded with [`thread_cpu.py`](../../load-tests/thread_cpu.py) every 5 s). Every request reads the session and checks the rate limit in Valkey, and the work that follows the answer runs on that one thread: about 1.3 ms per request, so the gateway tops out a little above 600 req/s no matter how many CPUs are free.
2. **No protection against overload.** Above that rate, requests queue up inside the gateway. With an open workload nothing slows the arrivals, so within seconds the 256 MB heap fills with waiting requests and the JVM runs out of memory. The process then stays alive but serves nothing, on both ports, and doesn't stop on a normal stop signal. A freshly started gateway broke at 450 req/s, because before the JIT compiler had done its work it served fewer than 100 req/s.
3. **A hidden limit of 25 calls at a time per route, which opens the circuit breakers.** Spring Cloud CircuitBreaker puts a Resilience4j *bulkhead* inside every circuit breaker unless it's switched off. The switch is `spring.cloud.circuitbreaker.bulkhead.resilience4j.enabled` (default `true`). Resilience4j's default bulkhead allows 25 calls in flight at once and makes no one wait (`maxConcurrentCalls` 25, `maxWaitDuration` 0). Nothing in DevAssess configures it, and the design doesn't mention it. The gateway's metrics show it: `resilience4j_bulkhead_max_allowed_concurrent_calls` is 25.

   The 26th call is refused at once, and because the bulkhead sits inside the breaker, each refusal counts as a failure. Each breaker judges only its last 10 calls, which at 300 req/s is 0.03 seconds of traffic. When 5 of them fail it opens, and then refuses the whole route for 10 seconds. So any short stall that lets more than 25 requests pile up becomes a 10-second outage of that route:
   - **At 300 req/s:** on `/api/v1/me`, 5 calls failed (0.25 ms each on average), then 3,025 were refused. On the sessions list, 5 failed (0.13 ms each), then 2,926 were refused.
   - **In the mix at 400 req/s:** the breakers of challenge-service and identity-service opened while it settled (5 failures each, 0.11–0.12 ms, then 2,988 refused).
   - **On a freshly started gateway:** before the JIT compiler has done its work, the gateway is slow. 60 catalog requests in one second gave 25 × 200 and 35 × 503. A Java Flight Recorder recording of exactly this showed `BulkheadFullException: Bulkhead 'challenge-service' is full and does not permit further calls`.

   In every run where the gateway's metrics were saved, the failed calls took 0.1–0.4 ms on average: they were refused at once and never sent to a service. The 400 req/s catalog step (4,079 × 503) ran before the metrics were saved, but looks the same. The logs couldn't show any of this, because the fallback (`FallbackController`) replaces the original exception with a plain 503. What stalls the gateway long enough at a steady 300 req/s wasn't measured.

   Long-lived streams don't use up the bulkhead. While one `submission-events` stream was open in P3.4, the gateway's bulkhead for that route had 25 of 25 places free, in all 10 readings. The gateway gives the place back as soon as the response headers arrive, so only ordinary calls count, and only while they're being processed.
4. **CPU during startup and memory overall.** Starting everything takes a minute because all 8 CPUs are busy, and the idle platform already uses 6.6 of the laptop's 9.7 GB.

These are listed under "Later" in [PROGRESS.md](../PROGRESS.md) with ideas for fixes.

## Not measured, and why

- **Many different users.** Sign-in is GitHub only; the mock sign-in for load tests exists only in staging (design 08 §8.5). All tests run as one user, with many parallel requests.
- **Several sandboxes or gradings at once.** On this laptop the node agent has room for one Java sandbox, the grader runs one job at a time (ADR-029) and Ollama answers one question at a time. These were timed one at a time.
- **Network, TLS and the browser.** Everything runs over loopback; page rendering was not measured.
- **The AWS design's capacity.** The "500 users" figure in design 08 §8 is an estimate, not a measurement.

## For a resume

Each line follows "accomplished X, as measured by Y, by doing Z". Every number is in this report.

- Load-tested a 12-service Spring Boot microservice platform on one laptop with Gatling (open workload, Poisson arrivals). It sustained 500 req/s through the API gateway at p95 36 ms, with at most 2 errors in 60,000 requests over 3 two-minute runs.
- Found the gateway's ceiling of about 600 req/s by sampling CPU per thread: a single Valkey client thread spent 1.3–1.5 ms per request. Above the ceiling, the gateway ran out of heap and stopped answering.
- Traced unexplained 10-second API outages to a library default, a 25-call Resilience4j bulkhead inside every Spring Cloud circuit breaker, using Java Flight Recorder, Prometheus metrics and the library's bytecode.
- Measured a Docker coding sandbox from cold to a usable terminal in under 1 s (median 0.98 s for Java, 20 of 20 starts), and keystroke round trips of 2.5 ms (p99 3.5 ms over 1,000 samples).
- Measured end-to-end grading of a Java submission at 13 s (median of 10, all graded 100/100). Database timestamps split it into 0.23 s of queueing and 12.8 s of build and hidden tests.
- Served an AI coding tutor from a local 4-billion-parameter model (Ollama, 4 GB laptop GPU) through the platform's gateway: first text after 0.6 s and whole answers in 2.7 s (median of 20), at 19 tokens/s.
- Built the measurement tooling in Python, with 29 unit tests: latency counted from the planned send time (no coordinated omission), Prometheus deltas, and per-second CPU, memory and GPU sampling.

## Reproduce

See [load-tests/README.md](../../load-tests/README.md) for the commands, in order. Raw data (one row per request, resource samples, logs) goes to `load-tests/out/`, which Git ignores.
