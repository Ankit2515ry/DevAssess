# Performance results (generated)

Written by `python3 load-tests/report.py` from `docs/performance/results/*.json`. Do not edit by hand.
Single laptop, load generator on the same machine, loopback network, no TLS.

## Environment

| Item | Value |
|---|---|
| CPU | AMD Ryzen 7 5800HS with Radeon Graphics, 8 logical CPUs in WSL2 |
| Memory | 9.7 GiB, swap 4.0 GiB |
| GPU | NVIDIA GeForce RTX 3050 Laptop GPU, 4096 MiB, 591.86 |
| OS | Ubuntu 24.04.5 LTS, kernel 6.18.58.1-microsoft-standard-WSL2 |
| Java / Docker / Python | openjdk version "25.0.5.1" 2026-11-17 LTS / 29.10.2 / 3.12.3 |
| Service JVMs | -Xmx256m (dev/services.sh) |
| Commit | 159aee2 |

## P1.1 Build and tests

| Measure | Value |
|---|---|
| `./mvnw verify` | exit 0, 14.24 min, 30 modules |
| Unit tests (Surefire) | 164 in 18 classes |
| Integration tests (Failsafe, Testcontainers) | 201 in 23 classes |
| Failed or errored | 0 |
| Frontend tests (Vitest) | 98 (exit 0) |
| Frontend production build | 4.7 s; all JS+CSS 15026.7 KiB (3601.6 KiB gzip), mostly the code editor |
| First page load (files index.html names) | 451.5 KiB (137.6 KiB gzip) in 2 files; the code editor loads later (React.lazy) |
| Java lines (main / test) | 20957 in 300 files / 8854 in 44 files |
| TypeScript lines (main / test) | 6693 / 1968 |

## P1.2 Startup

Infrastructure (6 containers, `up -d --wait`): 11.41 / 11.6 / 11.61 s (min / median / max of 3).

Whole platform (12 services, `dev/services.sh start`): 58.36 / 59.95 / 61.56 s to all healthy (min / median / max of 3); machine CPU peak 800.0 of 800.

| Service | Spring start, all together (s, median) | Spring start, alone (s, median) | Healthy after, alone (s, median) | Slower together |
|---|---|---|---|---|
| discovery-server | 5.6 | 4.0 | 4.78 | 1.4 |
| config-server | 4.2 | 3.07 | 3.5 | 1.4 |
| identity-service | 43.7 | 6.93 | 7.63 | 6.3 |
| challenge-service | 48.7 | 9.12 | 9.99 | 5.3 |
| assessment-service | 43.2 | 7.61 | 8.75 | 5.7 |
| workspace-service | 45.8 | 7.69 | 8.67 | 6.0 |
| submission-service | 47.1 | 8.84 | 9.69 | 5.3 |
| sandbox-node-agent | 30.2 | 4.58 | 5.62 | 6.6 |
| grader-worker | 33.7 | 4.62 | 5.44 | 7.3 |
| stream-gateway | 35.2 | 5.77 | 6.96 | 6.1 |
| preview-proxy | 33.6 | 4.73 | 5.86 | 7.1 |
| edge-gateway | 39.3 | 6.67 | 7.76 | 5.9 |

## P1.3 Idle footprint

12 JVMs: 4336 MB RSS together; 6 containers: 1101 MB. Machine: 6622 MB in use, CPU 61.1 (100 = one CPU), measured for 300 s after 120 s of settling.

| Process | Memory (MB, average) | CPU (100 = one CPU, average) |
|---|---|---|
| submission-service | 460 | 2.8 |
| workspace-service | 427 | 2.9 |
| challenge-service | 416 | 0.4 |
| assessment-service | 415 | 3.1 |
| identity-service | 386 | 2.2 |
| edge-gateway | 358 | 1.7 |
| stream-gateway | 342 | 0.5 |
| grader-worker | 335 | 0.8 |
| sandbox-node-agent | 320 | 0.5 |
| discovery-server | 316 | 2.7 |
| preview-proxy | 306 | 0.6 |
| config-server | 255 | 0.1 |
| devassess-dev-kafka-1 | 663 | 12.0 |
| devassess-dev-mongo-1 | 180 | 4.6 |
| devassess-dev-postgres-1 | 143 | 3.4 |
| devassess-dev-s3-1 | 63 | 0.5 |
| devassess-dev-mailpit-1 | 26 | 0.3 |
| devassess-dev-valkey-1 | 26 | 1.0 |

## P1.4 Grading engine (no platform)

`dev/challenge.sh grade` on the starter plus the reference files; wall time includes about 1 s for the CLI's JVM to start.

| Challenge | Stack | Runs | Seconds (min / median / max) | Score |
|---|---|---|---|---|
| todo-api-validation | java | 5 | 14.99 / 15.22 / 15.31 | 100.00 of 100.00 |
| orders-n-plus-one | java | 5 | 18.26 / 18.53 / 19.17 | 100.00 of 100.00 |
| ticket-booking-race | java | 5 | 14.28 / 14.45 / 15.3 | 100.00 of 100.00 |
| library-loans | python | 5 | 4.68 / 4.73 / 4.85 | 100.00 of 100.00 |
| rate-limiter | node | 5 | 9.35 / 9.48 / 9.57 | 100.00 of 100.00 |

## P1.5 The tutor's model alone

Ollama 0.40.25, qwen3:4b-instruct, OLLAMA_NUM_PARALLEL=1, OLLAMA_FLASH_ATTENTION=1, OLLAMA_KV_CACHE_TYPE=q8_0. Loaded size 2803 MB, 2278 MB of it in GPU memory (0.812); GPU memory peak 2385 MB. Cold first question: model load 7755.2 ms, first text after 8603.5 ms.

| Prompt (10 runs each) | Prompt tokens | Output tokens | First text ms (p50 / p95) | Total ms (p50 / p95) | Output tokens/s (median) |
|---|---|---|---|---|---|
| concept | 269 | 45 | 81.3 / 300.8 | 2244.2 / 2469.9 | 21.2 |
| hint-with-files | 702 | 76 | 97.9 / 449.0 | 3930.0 / 4716.5 | 19.9 |
| refusal | 271 | 40 | 128.0 / 459.8 | 2018.3 / 2446.0 | 21.1 |

## P1.6 Sign-in limit

40 requests without a cookie: 302 × 30, 429 × 10; first 429 at request 31 (expected 31). Redirect ms (p50 / max): 8.17 / 40.35; 429 ms (p50 / max): 3.24 / 3.51.

## P2.1 API capacity (Gatling, open model, 60 s per step)

### catalog: highest step within the SLO = 600 req/s

| Offered req/s | Achieved req/s | p50 ms | p95 ms | p99 ms | max ms | Errors (measured minute) | Errors (15 s settle) | Breaker failed / refused | Gateway mean ms (server, whole run) | In flight | Gatling CPU | Gateway answers after | Meets SLO |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 25 | 25.0 | 11.0 | 15.0 | 23.0 | 111.0 | 0/1500 | 0/375 | – | 11.81 | 0.28 | 4.0 | yes | yes |
| 50 | 50.0 | 9.0 | 12.0 | 16.0 | 21.0 | 0/3000 | 0/750 | – | 8.95 | 0.45 | 5.3 | yes | yes |
| 100 | 100.0 | 8.0 | 11.0 | 15.0 | 38.0 | 0/6000 | 0/1500 | – | 8.04 | 0.8 | 7.5 | yes | yes |
| 200 | 200.0 | 7.0 | 12.0 | 20.0 | 58.0 | 0/12000 | 0/3000 | – | 8.19 | 1.6 | 8.9 | yes | yes |
| 300 | 300.0 | 8.0 | 13.0 | 19.0 | 38.0 | 0/18000 | 0/4500 | – | 8.5 | 2.4 | 9.8 | yes | yes |
| 400 | 400.0 | 9.0 | 21.0 | 39.0 | 140.0 | 0/24000 | 4079/6000 | – | 62.53 | 4.4 | 12.2 | yes | yes |
| 450 | 450.0 | 9.0 | 22.0 | 45.0 | 83.0 | 0/27000 | 0/6750 | – | 11.63 | 4.95 | 11.7 | yes | yes |
| 500 | 500.0 | 10.0 | 26.0 | 44.0 | 90.0 | 0/30000 | 0/7500 | – | 13.85 | 6.5 | 12.0 | yes | yes |
| 550 | 550.0 | 12.0 | 39.0 | 73.0 | 154.0 | 0/33000 | 0/8250 | – | 17.49 | 8.8 | 12.7 | yes | yes |
| 600 | 600.0 | 16.0 | 189.0 | 636.0 | 839.0 | 0/36000 | 0/9000 | – | 39.66 | 26.4 | 14.6 | yes | yes |
| 700 | 700.0 | 10000.0 | 60000.0 | 60001.0 | 60010.0 | 42000/42000 | 5171/10500 | – | – | 9844.8 | 3.5 | **no** | no |

Gatling's numbers cover the measured minute; the server's cover the whole run, settle included. "Gateway answers after": both of its ports still answered 2 s after the step (– = not recorded for that step).

### me: highest step within the SLO = 200 req/s

| Offered req/s | Achieved req/s | p50 ms | p95 ms | p99 ms | max ms | Errors (measured minute) | Errors (15 s settle) | Breaker failed / refused | Gateway mean ms (server, whole run) | In flight | Gatling CPU | Gateway answers after | Meets SLO |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 25 | 25.0 | 9.0 | 11.0 | 15.0 | 20.0 | 0/1500 | 0/375 | 0 / 0 | 8.7 | 0.23 | 5.2 | yes | yes |
| 50 | 50.0 | 8.0 | 10.0 | 13.0 | 23.0 | 0/3000 | 0/750 | 0 / 0 | 7.77 | 0.4 | 5.7 | yes | yes |
| 100 | 100.0 | 6.0 | 9.0 | 12.0 | 57.0 | 0/6000 | 0/1500 | 0 / 0 | 6.67 | 0.7 | 7.6 | yes | yes |
| 200 | 200.0 | 6.0 | 9.0 | 13.0 | 62.0 | 0/12000 | 0/3000 | 0 / 0 | 6.42 | 1.2 | 9.5 | yes | yes |
| 300 | 300.0 | 7.0 | 17.0 | 92.0 | 693.0 | 3030/18000 | 0/4500 | 5 / 3025 | 9.73 | 3.3 | 11.4 | yes | no |

Gatling's numbers cover the measured minute; the server's cover the whole run, settle included. "Gateway answers after": both of its ports still answered 2 s after the step (– = not recorded for that step).

### mix: highest step within the SLO = 600 req/s

| Offered req/s | Achieved req/s | p50 ms | p95 ms | p99 ms | max ms | Errors (measured minute) | Errors (15 s settle) | Breaker failed / refused | Gateway mean ms (server, whole run) | In flight | Gatling CPU | Gateway answers after | Meets SLO |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 25 | 25.0 | 8.0 | 10.0 | 12.0 | 72.0 | 0/1500 | 0/375 | 0 / 0 | 8.11 | 0.2 | 4.1 | yes | yes |
| 50 | 50.0 | 8.0 | 10.0 | 13.0 | 24.0 | 0/3000 | 0/750 | 0 / 0 | 7.55 | 0.4 | 5.7 | yes | yes |
| 100 | 100.0 | 7.0 | 10.0 | 12.0 | 25.0 | 0/6000 | 0/1500 | 0 / 0 | 7.17 | 0.7 | 7.9 | yes | yes |
| 200 | 200.0 | 7.0 | 10.0 | 13.0 | 39.0 | 0/12000 | 0/3000 | 0 / 0 | 7.38 | 1.4 | 8.2 | yes | yes |
| 300 | 300.0 | 7.0 | 13.0 | 21.0 | 43.0 | 0/18000 | 0/4500 | 0 / 0 | 8.26 | 2.4 | 10.8 | yes | yes |
| 400 | 400.0 | 9.0 | 20.0 | 30.0 | 135.0 | 0/24000 | 3000/6000 | 12 / 2988 | 12.33 | 4.0 | 11.5 | yes | yes |
| 450 | 450.0 | 10.0 | 23.0 | 36.0 | 62.0 | 0/27000 | 0/6750 | 0 / 0 | 13.13 | 4.95 | 12.7 | yes | yes |
| 500 | 500.0 | 12.0 | 47.0 | 98.0 | 152.0 | 0/30000 | 0/7500 | 0 / 0 | 17.47 | 8.5 | 12.7 | yes | yes |
| 550 | 550.0 | 14.0 | 56.0 | 100.0 | 233.0 | 0/33000 | 0/8250 | 0 / 0 | 21.88 | 11.0 | 13.5 | yes | yes |
| 600 | 600.0 | 19.0 | 75.0 | 135.0 | 176.0 | 0/36000 | 0/9000 | 0 / 0 | 31.23 | 16.2 | 14.3 | yes | yes |
| 700 | 700.0 | 10000.0 | 10006.0 | 60000.0 | 60006.0 | 42000/42000 | 7284/10500 | – | – | 8033.2 | 4.7 | **no** | no |

Gatling's numbers cover the measured minute; the server's cover the whole run, settle included. "Gateway answers after": both of its ports still answered 2 s after the step (– = not recorded for that step).

### sessions: highest step within the SLO = 200 req/s

| Offered req/s | Achieved req/s | p50 ms | p95 ms | p99 ms | max ms | Errors (measured minute) | Errors (15 s settle) | Breaker failed / refused | Gateway mean ms (server, whole run) | In flight | Gatling CPU | Gateway answers after | Meets SLO |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 25 | 25.0 | 9.0 | 12.0 | 15.0 | 23.0 | 0/1500 | 0/375 | 0 / 0 | 9.56 | 0.25 | 4.8 | yes | yes |
| 50 | 50.0 | 8.0 | 11.0 | 13.0 | 21.0 | 0/3000 | 0/750 | 0 / 0 | 8.13 | 0.4 | 5.4 | yes | yes |
| 100 | 100.0 | 7.0 | 10.0 | 12.0 | 32.0 | 0/6000 | 0/1500 | 0 / 0 | 7.01 | 0.7 | 8.9 | yes | yes |
| 200 | 200.0 | 6.0 | 9.0 | 12.0 | 34.0 | 0/12000 | 0/3000 | 0 / 0 | 6.69 | 1.2 | 8.2 | yes | yes |
| 300 | 300.0 | 6.0 | 12.0 | 18.0 | 225.0 | 2931/18000 | 0/4500 | 5 / 2926 | 7.47 | 2.1 | 10.0 | yes | no |

Gatling's numbers cover the measured minute; the server's cover the whole run, settle included. "Gateway answers after": both of its ports still answered 2 s after the step (– = not recorded for that step).

### Repeated: catalog at 300 req/s

| Run | req/s | p50 ms | p95 ms | p99 ms | max ms | Error rate | Gateway mean ms | Gatling CPU |
|---|---|---|---|---|---|---|---|---|
| 1 | 300.0 | 7.0 | 12.0 | 18.0 | 82.0 | 0.0 | 8.23 | 8.8 |
| 2 | 300.0 | 7.0 | 12.0 | 18.0 | 170.0 | 3e-05 | 8.11 | 8.9 |
| 3 | 300.0 | 7.0 | 12.0 | 16.0 | 53.0 | 0.0 | 7.91 | 9.2 |

Median: {'rps': 300.0, 'p50Ms': 7.0, 'p95Ms': 12.0, 'p99Ms': 18.0, 'maxMs': 82.0, 'errorRate': 0.0}. Server averages (median of runs): gateway 8.11 ms, services {'challenge-service': 2.26}.

### Repeated: mix at 500 req/s

| Run | req/s | p50 ms | p95 ms | p99 ms | max ms | Error rate | Gateway mean ms | Gatling CPU |
|---|---|---|---|---|---|---|---|---|
| 1 | 500.0 | 12.0 | 38.0 | 75.0 | 142.0 | 0.0 | 18.93 | 12.1 |
| 2 | 500.0 | 11.0 | 36.0 | 65.0 | 184.0 | 3e-05 | 15.93 | 12.4 |
| 3 | 500.0 | 11.0 | 30.0 | 61.0 | 128.0 | 0.0 | 15.02 | 12.2 |

Median: {'rps': 500.0, 'p50Ms': 11.0, 'p95Ms': 36.0, 'p99Ms': 65.0, 'maxMs': 142.0, 'errorRate': 0.0}. Server averages (median of runs): gateway 15.93 ms, services {'challenge-service': 2.72, 'identity-service': 1.39, 'assessment-service': 2.06}.

## P2.3 Per-user rate limit

100 req/s for 30 s from one user: {'200': 640, '429': 2360}. Accepted 640 (at most 640 allowed); first second 60, then 20.0 per second. 200 ms (p50 / p95): 9.6 / 15.9; 429 ms (p50 / p95): 5.1 / 6.6.

## P2.4 Circuit breaker

15 req/s for 210 s; challenge-service stopped and started again. Statuses: {'200': 1928, '503': 1222}. Marks (s): {'stopIssued': 30.0, 'stopped': 34.07, 'startIssued': 90.0, 'healthy': 102.89}. Breaker states: [{'t': -0.49, 'state': 'closed'}, {'t': 30.55, 'state': 'open'}, {'t': 111.79, 'state': 'closed'}].

| Measure | Value |
|---|---|
| First error after the stop (s) | 0.13 |
| Breaker open after the stop (s) | 0.55 |
| Failed calls before it opened | 7 |
| 503 while open, ms (p50 / p95 / max) | 7.6 / 10.3 / 19.9 |
| Start command to healthy (s) | 12.89 |
| Healthy to first 200 (s) | 8.51 |
| 200 before the stop, ms (p50 / p95) | 10.2 / 12.7 |

## P3.1 Session start (cold)

| Stack | Runs | Sandbox READY s (p50 / p95 / max) | Terminal output s (p50 / p95 / max) | Within 25 s |
|---|---|---|---|---|
| java | 10 | 0.87 / 0.88 / 0.88 | 0.98 / 1.66 / 1.66 | 1.0 |
| python | 5 | 0.67 / 0.88 / 0.88 | 0.81 / 0.97 / 0.97 | 1.0 |
| node | 5 | 0.88 / 0.88 / 0.88 | 0.96 / 0.97 / 0.97 | 1.0 |

## P3.2 Terminal round trip

| Condition | Round trip | ms (p50 / p95 / p99 / max) | Share under 100 ms | Samples |
|---|---|---|---|---|
| quiet | ping (stream-gateway) | 1.04 / 1.54 / 1.75 / 8.44 | 1.0 | 1000 |
| quiet | keystroke echo (sandbox shell) | 2.49 / 3.15 / 3.52 / 13.19 | 1.0 | 1000 |

## P3.3 Visible tests

| Stack | Runs / p50 / p95 / max (s) |
|---|---|
| java | 10 / 6.37 / 7.84 / 7.84 |
| python | 10 / 0.83 / 0.92 / 0.92 |
| node | 10 / 0.3 / 0.33 / 0.33 |

## P3.4 Submission end to end

todo-api-validation (java-spring-maven@1), reference solution.

| Measure | s (n / p50 / p95 / max) |
|---|---|
| Client: submit to graded event | 10 / 13.06 / 17.55 / 17.55 |
| Database: submitted to graded | 10 / 13.01 / 16.25 / 16.25 |
| Waiting before the grader (snapshot, Kafka, queue) | 10 / 0.23 / 2.46 / 2.46 |
| Grading | 10 / 12.78 / 13.79 / 13.79 |

Saving the result can't be timed from the database: it is written in the same transaction as the attempt's end, so both get the same timestamp.

Accepted (HTTP answer) ms: 112.2 / 2036.1; within 120 s: 1.0.

Free places in the gateway's `submission-events` bulkhead (25 at most) while the one events stream was open: [25.0] (24 = an open stream holds a place).

### Earlier submissions in the database (manual tests)

10 submissions {'GRADED': 10}. End to end (graded once), s (n / p50 / p95 / max): none, because all of them were graded again later; grading: 10 / 13.31 / 31.01 / 31.01.

## P3.5 AI tutor end to end

20 of 20 questions answered. GPU memory peak 2375 MB.

| Kind | Answers | First text s (p50 / p95) | Total s (p50 / p95) | Files read (mean) | Output tokens/s (median) |
|---|---|---|---|---|---|
| hint | 8 | 0.64 / 4.05 | 2.78 / 9.47 | 0.1 | 18.9 |
| concept | 8 | 0.59 / 0.73 | 2.78 / 3.07 | 0.0 | 19.2 |
| refusal | 4 | 0.62 / 0.64 | 1.98 / 2.55 | 0.0 | 18.5 |

