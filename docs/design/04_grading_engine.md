# 04 · Grading Engine

← [Back to the index](README.md)

Grading turns a submission archive into a fair, explainable score. A candidate who disagrees with a score should be able to see exactly which tests failed and why, without learning what the hidden tests check. An attacker should not be able to fake a pass.

---

## 1. Goals

| Goal | Meaning |
|---|---|
| **Fair** | The same code gets the same score, every time, on any grader host |
| **Tamper-resistant** | The candidate cannot change the tests, the test runner or the build that grade them |
| **Confidential** | Hidden tests are never shown, never present in a candidate's sandbox, never leaked through logs or error messages |
| **Explainable** | Scores break down by category and test, with weights the candidate can see |
| **Fast enough** | p95 ≤ 2 min normally; ≤ 10 min in the last minutes of a contest |
| **Recoverable** | A grader crash means a retry, never a lost or doubled score |

---

## 2. The challenge package

Challenges live in a private Git repository (`devassess-challenges`), one directory per challenge. Until Phase 3 they are in `dev/challenges/` ([ADR-027](10_decisions.md)).

```
wallet-double-spend/
├── challenge.config.json        manifest (below)
├── ticket.md                    the "Jira ticket" shown to the candidate
├── stacks/
│   ├── java/
│   │   ├── starter/             a real Maven project: what the candidate receives
│   │   ├── reference/           overlay: only the files the reference solution changes
│   │   └── hidden/              in-process hidden tests (e.g. src/test/java/**/hidden/**)
│   ├── python/ ...
│   └── node/ ...
├── blackbox/                    optional: ONE HTTP test suite that grades every stack
│   └── src/test/java/...
└── AUTHOR_NOTES.md              never shipped anywhere
```

### 2.1 The manifest

```json
{
  "schemaVersion": 1,
  "slug": "wallet-double-spend",
  "title": "Fix the double-spend in wallet transfers",
  "difficulty": "MEDIUM",
  "tags": ["concurrency", "transactions", "spring"],
  "timeLimitMinutes": 90,
  "aiPolicy": "HINTS",

  "stacks": {
    "java-spring-maven@2": {
      "starterDir": "stacks/java/starter",
      "referenceDir": "stacks/java/reference",
      "entryFiles": ["src/main/java/com/acme/wallet/TransferService.java"],
      "editable": ["src/main/**", "README.md"],
      "deny": ["**/META-INF/services/**", "**/junit-platform.properties", "**/*.jar"],
      "preview": { "port": 8080, "kind": "API" },
      "grading": {
        "mode": "IN_PROCESS",
        "hiddenTestsDir": "stacks/java/hidden",
        "buildCommand": "mvn -o -q -B test-compile",
        "testCommand": "mvn -o -q -B surefire:test",
        "reports": "target/surefire-reports",
        "timeoutSeconds": 240
      }
    },
    "python-django@1": { "...": "same shape" },
    "node-express@1": { "...": "same shape" }
  },

  "blackBox": {
    "suiteDir": "blackbox",
    "runnerProfile": "blackbox-junit@1",
    "app": { "port": 8080, "healthPath": "/health", "startTimeoutSeconds": 90 }
  },

  "scoring": {
    "categories": { "correctness": 60, "concurrency": 30, "regression": 10 },
    "rules": [
      { "match": "TransferServiceTest#*",     "category": "correctness", "weight": 1 },
      { "match": "ConcurrentTransferTest#*",  "category": "concurrency", "weight": 3 },
      { "match": "RegressionSuite#*",         "category": "regression",  "weight": 1 }
    ],
    "canaries": ["IntegrityCanaryTest#*"]
  },

  "validation": { "referenceRuns": 5, "maxGradingSeconds": 180, "starterMaxScorePercent": 30 }
}
```

What changed from the research's `challenge.config.json`:

| Research | Here | Why |
|---|---|---|
| `lockedPaths` (denylist) | `editable` allowlist + `deny` patterns | Unknown new files are ignored by default. A denylist always misses something ([§7](#7-anti-tampering-rules)) |
| one hidden grader per challenge | per-stack in-process tests *and* an optional stack-neutral black-box suite | write the API tests once, grade Java, Python and Node with them |
| `weights` as a flat map | categories with points + matching rules | candidates see "concurrency 10/30" instead of a bare number |
| — | `canaries`, validation settings | tamper detection and the quality gate |

`scoring.displayNames` is optional: it gives a hidden test a friendly name for the results ([§10](#10-what-the-candidate-sees)). Without it, `rejectsALongTitle` becomes "Rejects a long title".

`ManifestReader` in `grading/challenge-model` checks the manifest and reports all problems together. Unknown fields are errors. The CLI and the services share it, so there is only one set of rules.

---

## 3. Versions and grader revisions

- A **challenge version** is immutable once published: ticket, starters, editable rules, weights and stack images.
- Sometimes a hidden test turns out to be wrong *after* publishing. Fix it with a new **grader revision** of the same version. A grader revision may change **only** the hidden tests and their rules, and it goes through the same validation gate.
- Every grading attempt records the grader revision, the image digest and the worker version it used. A re-grade ([§14](#14-re-grading)) uses the latest revision and keeps the history.

---

## 4. The validation gate

No challenge version reaches candidates without passing this automated gate. Locally: `dev/challenge.sh validate <slug>`. Publishing the same content twice changes nothing, and a change of only the hidden tests or rules becomes a new grader revision ([§3](#3-versions-and-grader-revisions)). It runs in Jenkins on every push to the challenges repository ([07 §10](07_infrastructure_and_deployment.md)), using the **same grader code and images** as production.

```mermaid
flowchart LR
    P[git push] --> L[lint + JSON Schema]
    L --> B[build starter offline<br/>in the profile image]
    B --> S["starter + hidden tests<br/>score <= 30%"]
    S --> R["reference + hidden tests<br/>100%, 5 runs, identical"]
    R --> T[time budget check]
    T --> E[editable covers every<br/>file the reference changed]
    E --> C[canaries fail]
    C --> X[collect expected test ids]
    X --> REP[validation report]
    REP -->|all green| PUB[register version in<br/>challenge-service: VALIDATED]
    PUB --> HUMAN[author clicks Publish]
```

| Check | Catches |
|---|---|
| Starter builds **offline** in the profile image | a dependency that is not baked into the image (sandboxes have no internet) |
| Starter scores ≤ 30% | a ticket that is already solved, or tests that pass for the wrong reason |
| Reference scores 100%, **5 runs, identical results** | wrong tests; **flaky** tests (the most common way to make a contest unfair) |
| p95 grading time ≤ budget | tests too slow for contest-end load |
| `editable` covers every file the reference solution changes | a manifest that would silently ignore part of a correct solution |
| Canaries fail on the reference | a canary written so that it passes (useless as a tripwire) |
| Black-box suite: reference 100% on **every** stack | stack variants that drifted apart |
| Size limits | starters too large for fast hydration |

The gate's output, the **expected test ids** (for example `ConcurrentTransferTest#parallelTransfersKeepBalance`), is stored with the grader revision. Grading compares against this list ([§9.2](#92-integrity-checks)).

---

## 5. Two grading modes

```mermaid
flowchart TB
    subgraph IP["IN_PROCESS: tests inside the candidate's build"]
        direction TB
        W1[work dir: pristine starter<br/>+ allowed candidate files<br/>+ hidden tests] --> M1[mvn test in ONE container]
        M1 --> R1[JUnit XML]
    end
    subgraph BB["BLACK_BOX: tests call the running app"]
        direction LR
        A2["container A: candidate app<br/>built from the work dir<br/>listens :8080"]
        T2["container B: grader-owned runner<br/>hidden suite mounted read-only"]
        T2 -->|HTTP over a private job network| A2
        T2 --> R2[JUnit XML in B only]
    end
```

| | In-process | Black-box |
|---|---|---|
| What the tests can check | internals: classes, methods, units | behavior through the API: status codes, JSON, concurrency effects |
| Candidate code and tests share a process? | **yes** | **no** (separate containers) |
| Tamper resistance | medium: mitigations, not guarantees ([§7](#7-anti-tampering-rules)) | high: the candidate cannot touch the runner or its reports |
| One suite for many stacks? | no, one per stack | **yes**, the same HTTP tests grade Java, Python and Node |
| Speed | faster (one build, one JVM) | slower (build + start the app + run the runner) |
| Good for | algorithmic fixes, refactoring, unit-level tasks | API tickets, bug fixes with observable behavior, contests |

**Default for contests and assessments: black-box.** Use in-process only when the ticket is about internal structure and the stakes are lower (practice). Many challenges use both: black-box for behavior points, in-process for a few unit-level checks.

---

## 6. Assembling the clean room

The clean room is built from **trusted parts first**; candidate files are let in one at a time through an allowlist.

```mermaid
flowchart TB
    J[job: submissionId, archive key + sha256,<br/>challenge version, stack, grader revision]
    J --> D[download archive from S3, verify sha256]
    D --> X[safe extract to cand/]
    P[pristine starter<br/>from the content bucket] --> W[work/]
    X -->|for each file: editable AND NOT deny| W
    X -->|everything else| IGN[ignored list<br/>shown to the candidate]
    H[hidden tests + grader config<br/>from the hidden bucket, KMS] --> W
    W --> RUN[run]
```

### 6.1 Safe extraction

```java
Path target = candDir.resolve(entry.getName()).normalize();
if (!target.startsWith(candDir)) throw new UnsafeArchive("path escapes: " + entry.getName()); // zip-slip
if (entry.isSymbolicLink() || entry.isLink() || entry.isCharacterDevice()
        || entry.isBlockDevice() || entry.isFIFO()) throw new UnsafeArchive("special entry");
if (++count > 5_000 || (total += entry.getSize()) > 200L << 20) throw new UnsafeArchive("too large");
```

Archives from our own node agent should never contain such entries. The grader checks anyway: defense in depth, and the grader also grades archives produced in other ways (admin uploads, restores).

### 6.2 The allowlist overlay

```java
var fs = FileSystems.getDefault();
List<PathMatcher> editable = manifest.editable().stream().map(g -> fs.getPathMatcher("glob:" + g)).toList();
List<PathMatcher> deny     = manifest.deny().stream().map(g -> fs.getPathMatcher("glob:" + g)).toList();

for (Path rel : candidateFiles) {
    boolean allowed = editable.stream().anyMatch(m -> m.matches(rel))
                   && deny.stream().noneMatch(m -> m.matches(rel));
    if (allowed) copy(candDir.resolve(rel), workDir.resolve(rel));
    else ignored.add(rel);                                    // reported: "pom.xml was not graded"
}
// a starter file the candidate deleted, and that is editable, is deleted in work/ as well
```

- **Everything not on the allowlist comes from the pristine starter**: `pom.xml`, build scripts, test configuration. The padlock in the IDE is just a friendly warning; this overlay is the real lock.
- Candidate-modified visible tests are **not** copied. Visible test directories come from the starter, so only grader-owned tests run.
- The candidate sees the ignored list in the result: "These changes were not graded: `pom.xml` (locked)". No surprises.

---

## 7. Anti-tampering rules

### 7.1 What attacks look like (in-process mode)

Candidate code runs in the same JVM as the hidden tests. It could:

| Attack | Example |
|---|---|
| Add a test-engine hook | a `META-INF/services/org.junit.platform.launcher.TestExecutionListener` file that rewrites results |
| Change test configuration | `junit-platform.properties` that excludes tests; a `conftest.py` that skips them (Python) |
| Change the build | a `pom.xml` that skips tests or points Surefire at another directory |
| Exit early "successfully" | `Runtime.getRuntime().halt(0)` in a static initializer |
| Write fake reports | find `target/surefire-reports` and write passing XML files |
| Read hidden tests | scan the classpath, read the test classes, special-case their inputs |

The Java Security Manager could once have sandboxed code inside the JVM. It was permanently disabled in JDK 24 (JEP 486), so there is no in-JVM isolation to rely on.

### 7.2 Defenses

| Defense | Stops |
|---|---|
| Allowlist overlay (§6.2): only `src/main/**`-style paths are taken | hook files, test configuration, build changes |
| `deny` patterns inside the allowlist: `**/META-INF/services/**`, `**/junit-platform.properties`, `**/conftest.py`, `**/pytest.ini`, `**/*.jar` | hooks placed under allowed directories |
| Grader-owned build files and runner configuration | skipping tests, redirecting reports |
| **Expected test set**: every expected test id must appear in the report | early exit, excluded tests (missing tests are scored as failed) |
| **Canary tests**: tests that must fail; if one passes, the run is flagged | blanket "mark everything passed" tampering |
| **Two-phase build**: compile candidate code first, then hidden tests | leaking hidden-test source through compiler errors ([§10](#10-what-the-candidate-sees)) |
| No hidden-run logs shown to the candidate | reading hidden tests and printing them to the log |
| Static scan of the candidate's diff for `org.junit`, `surefire`, `System.exit`, `Runtime.halt`, reflection on test classes | raises a **review flag**, not an automatic penalty |
| **Black-box mode for high-stakes work** | everything above, by construction |

In-process grading is "trust, but verify". Black-box grading is "isolate". For contests and hiring assessments, prefer black-box ([ADR-008](10_decisions.md)).

---

## 8. Running the clean room

### 8.1 Container settings

Same hardening as sandboxes ([03 §14](03_sandbox_runtime.md)), with three differences:

- `--network none` for in-process mode. For black-box mode, a per-job internal network: `docker network create --internal rj-job-<id>` connects only the app and the runner.
- Hidden tests and grader configuration are mounted **read-only**.
- Resources per job slot: 2 CPUs, 3 GiB, 512 pids.

### 8.2 Phases and time limits

| Phase | In-process | Black-box | Limit | On timeout |
|---|---|---|---|---|
| 1. Build candidate code | `mvn -o test-compile` without hidden tests | `mvn -o package -DskipTests` | 120 s | `BUILD_TIMEOUT`, score 0 |
| 2. Compile hidden tests | add hidden tests, compile again | — | 60 s | `HIDDEN_COMPILE_FAILED`, score 0, generic message |
| 3. Start the app | — | `java -jar app.jar`, wait for `healthPath` | 90 s | `APP_START_TIMEOUT`, score 0 |
| 4. Run tests | `mvn -o surefire:test` | runner: JUnit Platform console launcher against `BASE_URL` | 180 s + per-test `@Timeout` | remaining tests `TIMEOUT` (failed) |
| 5. Collect | parse JUnit XML | parse the runner's XML | — | — |
| Whole job | | | 6 min | `JOB_TIMEOUT` |

Timeouts caused by **candidate code** (an infinite loop, a deadlock) complete the job with failed tests; that is a fair result. Timeouts caused by **infrastructure** (image pull, S3) release the job for another attempt ([§11](#11-the-job-queue-kafka-share-groups)).

### 8.3 Environment pinned for determinism

`TZ=UTC`, `LANG=C.UTF-8`, fixed CPU quota, no network, fixed JVM flags (`-XX:ActiveProcessorCount=2 -Xmx1g` for the forked test JVM), and test random seeds fixed by the author.

---

## 9. Parsing and scoring

### 9.1 Normalizing reports

All stacks produce JUnit XML (Surefire, pytest `--junitxml`, Node's `--test-reporter=junit`, the JUnit console launcher). The grader normalizes each `<testcase>` to:

```
id        = "<simple class or suite name>#<test name>"     e.g. ConcurrentTransferTest#parallelTransfersKeepBalance
status    = PASSED | FAILED | ERROR | SKIPPED | TIMEOUT | MISSING
duration  = ms
message   = first 2 KB of the failure message (stored; shown only for visible tests)
```

### 9.2 Integrity checks

- `MISSING`: in the expected set but not in the report. Scored as failed.
- `UNEXPECTED`: in the report but not expected. Ignored for scoring and flagged.
- A canary with status `PASSED`: the submission is flagged `INTEGRITY_REVIEW`. In assessments, the score is withheld until a reviewer looks. In practice, it is shown with a warning.

### 9.3 Score formula

For each category *c* with points *P(c)*:

```
score(c) = P(c) × (Σ weight of PASSED tests in c) / (Σ weight of all expected tests in c)
total    = Σ score(c)                    (max = Σ P(c), usually 100)
```

Rules match test ids in order; the first match wins. A test that matches no rule fails validation, so every test has a category.

Example: correctness 60 (12 tests, weight 1 each, 10 passed) → 50.0; concurrency 30 (2 tests, weight 3 each, 1 passed) → 15.0; regression 10 (5 of 5) → 10.0. Total **75.0 / 100**.

### 9.4 Contest ranking inputs

The grader reports results only. Ranking (best score per problem, time penalty) is computed by `leaderboard-service` ([02 §8.9](02_architecture.md), [05 §4](05_data_and_apis.md)).

---

## 10. What the candidate sees

| Item | Candidate | Reviewer / admin |
|---|---|---|
| Total and per-category score | ✅ | ✅ |
| Visible tests: name, status, message, duration | ✅ | ✅ |
| Hidden tests: display name, category, status | ✅ (no message, no stack trace) | ✅ with messages |
| Build errors from phase 1 (their own code) | ✅ full compiler output | ✅ |
| Phase 2 failure (hidden tests do not compile against their code) | ⚠️ generic: "Hidden tests could not compile against your code. Did you change a public method signature the ticket asked you to keep?" | ✅ full output |
| Runtime logs of the hidden run | ❌ | ✅ |
| Ignored files list | ✅ | ✅ |
| Integrity flags | ❌ (assessments) / ⚠️ warning (practice) | ✅ |

Why so strict? Each detail leaks information. Assertion messages, stack traces and logs from the hidden run all reveal hidden inputs or expected outputs. Leaked hidden tests spread quickly and end a challenge's useful life. Authors can set a friendly `displayName` per hidden test that describes the behavior without giving away inputs: "transfers stay consistent under parallel load".

---

## 11. The job queue: Kafka share groups

### 11.1 Why not an ordinary consumer group?

In a classic consumer group, each partition is read by one consumer, in order. Grading jobs take 30 seconds to 6 minutes, so this has two problems:

- **Head-of-line blocking**: a 6-minute job blocks every job behind it in the same partition, even while other graders sit idle.
- **Parallelism = partitions**: 64 grader slots need at least 64 partitions. Scaling graders triggers rebalances.

**Share groups** (KIP-932, "Queues for Kafka", production-ready since Apache Kafka 4.2) behave like a queue. Any consumer in the group can take any record. Each record is *locked* to one consumer and acknowledged on its own. Parallelism no longer depends on partitions.

### 11.2 Configuration (Spring Kafka 4.2)

```java
@Bean
ShareKafkaListenerContainerFactory<String, String> gradingJobs(ShareConsumerFactory<String, String> consumers,
        GraderProperties grader) {
    var factory = new ShareKafkaListenerContainerFactory<>(consumers);      // max.poll.records = 1
    factory.setConcurrency(grader.slots());                                 // 4 jobs at once per host
    factory.getContainerProperties().setShareAckMode(ShareAckMode.EXPLICIT);
    factory.getContainerProperties().setShareAutoRenewLocks(true);          // jobs outlive the lock
    factory.setShareConsumerRecordRecoverer((record, e) -> AcknowledgeType.RELEASE);
    return factory;
}

@KafkaListener(topics = "grading.jobs.v1", groupId = "graders", containerFactory = "gradingJobs")
void on(ConsumerRecord<String, String> record) throws Exception {
    GradingJobRequestedV1 job = read(record);       // unreadable: log it and return, so it never comes back
    publish(grade(job));                            // minutes; waits until Kafka has stored the result
}                                                   // a normal return confirms the job
```

`grade(job)` never throws. A problem of the platform (Docker, S3, a wrong checksum) becomes a `GradingFailed` result, and `submission-service` decides about the next attempt, because it counts them.

| What happens | Acknowledgement | Effect |
|---|---|---|
| the listener returns | `ACCEPT` | the job is done |
| the result could not be sent to Kafka | `RELEASE` | another grader may take the job now |
| the job takes longer than the lock | `RENEW`, sent by the container | the lock starts again |
| the grader dies | none | the lock ends after 30 s, and Kafka delivers the job again |

> **Use `EXPLICIT`, not `MANUAL`.** In Spring Kafka 4.2 the automatic renewal works only in `EXPLICIT` mode. In `MANUAL` mode it is ignored with a warning, and every job longer than 30 seconds would be delivered twice.

### 11.3 Cluster settings and gotchas

- **Enable the feature.** Check with `kafka-features.sh --bootstrap-server <broker> describe`. If `share.version` is not at least 1, run `kafka-features.sh --bootstrap-server <broker> upgrade --feature share.version=1`.
- **Start from the beginning.** A new share group starts at the *latest* offset by default, so jobs produced before the graders' first start would be skipped. Set the group config `share.auto.offset.reset=earliest` once, with `kafka-configs.sh --alter --entity-type groups --entity-name graders --add-config share.auto.offset.reset=earliest`.
- **Delivery limit.** The broker stops redelivering a record after `group.share.delivery.count.limit` attempts (default 5) and archives it. `submission-service` independently marks a submission `FAILED` after 3 infrastructure failures and alerts. The two limits agree: ours is stricter.
- **Lock duration.** `group.share.record.lock.duration.ms` defaults to 30 s. Long jobs survive because the listener renews the lock automatically.
- **Duplicates still happen.** For example, a grader may be partitioned off the network after it publishes the result but before it acknowledges. `submission-service` accepts only the first result per `(submissionId, attempt)` ([02 §10.3](02_architecture.md)).

### 11.4 Fallback without share groups

If the cluster cannot run share groups, the fallback is a classic consumer group. This applies to Amazon MSK Express brokers, which do not support KIP-932 ([ADR-003](10_decisions.md)). Settings:

- 64 partitions (at least the maximum number of slots), `max.poll.records=1`;
- `max.poll.interval.ms` above the longest job (20 min), and the cooperative sticky assignor;
- commit the offset only after the result is published.

It works, with the head-of-line and rebalancing costs described in §11.1. The listener's business logic does not change.

---

## 12. Grader worker internals

- **Host process.** `grader-worker` is a systemd service on grader hosts (Java 25, virtual threads for I/O), like the node agent ([03 §2](03_sandbox_runtime.md)).
- **Slots.** A c7i.2xlarge (8 vCPU, 16 GiB) runs 4 slots of 2 CPUs and 3 GiB each; a laptop runs one with 2 GB ([ADR-029](10_decisions.md)). Each slot is one share-consumer thread handling one job at a time.
- **Working directory per job:** `/srv/grader/jobs/<submissionId>-<attempt>/{cand,work,out}`. It is deleted when the job ends. At startup, the worker removes leftover directories, containers and networks labelled `rj.grader=true`.
- **Caches.**
  - Starters are cached by sha256 on local disk.
  - Hidden tests are cached in a root-only directory on an encrypted volume and evicted after 24 hours.
  - Stack images are pre-pulled. Every grader host also consumes `challenge.events.v1` with its own group id (`grader-prepull-<hostname>`), so every host sees every publish.
- **Credentials.** The grader's IAM role can read the content, hidden and workspaces buckets and write the artifacts bucket. It has no database access at all.
- **Output.** The worker publishes `GradingStarted`, then `GradingCompleted` or `GradingFailed`, to `grading.results.v1`. Full logs go to the artifacts bucket (reviewers only).

Shape of `GradingCompleted`:

```json
{
  "submissionId": "01938a6e-...", "attempt": 1,
  "outcome": "COMPLETED",
  "phases": { "build": 41213, "hidden-build": 9120, "tests": 20110 },
  "tests": [
    { "id": "ConcurrentTransferTest#parallelTransfersKeepBalance", "status": "FAILED", "durationMs": 812, "message": "expected: ..." }
  ],
  "ignoredFiles": ["pom.xml"],
  "canariesPassed": [], "missing": [], "unexpected": [],
  "buildLog": null,
  "logKey": "grading/01938a6e-.../1/log.txt.zst",
  "graderHost": "i-0abc12", "imageDigest": "devassess-stacks/java-spring-maven@sha256:...", "workerVersion": "1.4.0"
}
```

---

## 13. Scaling graders and Spot interruptions

**Scaling signal:** `rj_grading_queued` is the number of submissions in `QUEUED` or `RUNNING`, exported by `submission-service`. It is a business metric, so it means the same thing whatever the queue technology. It is published to CloudWatch and drives an Auto Scaling target-tracking policy with a target of **2 jobs per slot**.

**Scheduled pre-scaling:** 15 minutes before a contest ends, raise the minimum to the number of hosts the contest needs ([08 §8](08_operations.md)). Reactive scaling is too slow for a cliff of 500 submissions in the last 5 minutes.

**Spot instances:** graders are perfect for Spot. They are stateless, a job can be retried, and they are interruptible. Settings:

- capacity-optimized allocation across several types (c7i, c6i, m7i at the 2xlarge size), with capacity rebalancing on;
- one on-demand base instance, so grading never stops entirely.

When AWS sends the **2-minute interruption notice** (seen by polling the instance metadata `spot/instance-action` every 5 s):

1. Pause the listener containers, so no new jobs are taken.
2. Let jobs that are within 60 seconds of their typical duration finish.
3. `release()` all the others, so another host picks them up immediately.
4. Exit cleanly.

---

## 14. Re-grading

- **Triggers:**
  - admin action: `POST /api/v1/admin/submissions/{id}:regrade`, with a reason;
  - bulk: `POST /api/v1/admin/regrades` with a challenge version and a reason. It grades every submission whose result is from an older grader revision.
- **Effect:** a new attempt (`attempt + 1`) with the latest grader revision. The old attempt and its result are kept. The submission's current score is the latest completed attempt. At most two re-grades run at a time, so that new submissions do not wait. If a re-grade fails three times, the old result stays ([ADR-035](10_decisions.md)).
- **Contest impact:** after a re-grade, `leaderboard-service` calculates the ranking again from PostgreSQL, also the final one ([05 §4](05_data_and_apis.md)), and affected users are notified.
- **Audit** ([06 §13](06_security.md)): who, when, why, from which revision to which revision, score before and after.

---

## 15. Flaky tests and determinism

A test is *flaky* if it passes and fails on the same code. Flaky hidden tests make scores random and are the most damaging bug a challenge can have.

| Layer | Action |
|---|---|
| Authoring | the validation gate runs the reference 5× and requires identical results |
| Environment | pinned time zone, locale, CPU, memory, no network, fixed seeds |
| Test design guide for authors | no `Thread.sleep` for synchronization; use latches with generous timeouts; avoid wall-clock assertions; isolate state between tests |
| Production monitoring | weekly job re-grades a random 1% sample and compares; any difference opens an incident for that challenge version |
| Never | re-run failing tests until they pass. That hides flakiness and makes scores depend on luck |

---

## 16. Worked example: one submission, start to finish

1. The candidate fixes `TransferService.transfer()` with optimistic locking. They also change `pom.xml` to add a library, and submit.
2. The snapshot `submissions/0193….tar.zst` (38 KB) lands in S3. The job is queued.
3. A grader takes the job, verifies the sha256 and extracts it safely.
4. Overlay: `src/main/**` files are copied. `pom.xml` matches no editable rule, so it goes on the ignored list. The library is therefore missing in the clean room.
5. Phase 1 build fails: `package org.example.lib does not exist` in `TransferService.java`. That is the candidate's own code, so the full compiler output is shown.
6. Result: `GRADED`, 0 / 100. The ignored list says "`pom.xml` was not graded (locked)", which explains why.
7. The candidate removes the library use, submits again, and gets correctness 60/60 and concurrency 30/30. A regression test fails because the error message changed: 8/10. Total **98 / 100**, with the failing hidden test's display name shown: "error message for insufficient funds stays compatible".
