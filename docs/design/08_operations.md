# 08 · Operations

← [Back to the index](README.md)

Running DevAssess after it is deployed: seeing what it does, knowing when it is unhealthy, fixing it quickly, planning capacity and cost, and surviving disasters. This is the part most tutorials skip, and the part that makes a project "production".

---

## 1. Observability stack

Three signals, one place to look at them (Grafana):

| Signal | Collected by | Stored in | Kept for |
|---|---|---|---|
| **Metrics** | Prometheus scrapes `/actuator/prometheus` (services found through Eureka, host daemons and hosts through EC2 discovery) | Prometheus on the observability host | 15 days |
| **Logs** | services write one JSON object per line to stdout. **Grafana Alloy** on each host reads the Docker logs (app hosts) or the systemd journal (sandbox and grader hosts) and pushes them to Loki | Loki (local disk in v1) | 14 days; audit entries also go to S3 with Object Lock for 1 year ([06 §13](06_security.md)) |
| **Traces** | services export OTLP to the Alloy agent on the same host. The agent forwards to a **central Alloy**, which samples (tail sampling) and writes to Tempo | Tempo (local disk in v1) | 7 days |

```mermaid
flowchart LR
    subgraph HOST["Every host"]
        SVC[Spring services<br/>stdout JSON, OTLP] --> AG[Alloy agent]
        NE[node exporter :9100]
    end
    AG -->|logs :3100| LOKI[(Loki)]
    AG -->|traces OTLP :4317| CA[Central Alloy<br/>tail sampling]
    CA --> TEMPO[(Tempo)]
    PROM[(Prometheus)] -->|scrape| SVC & NE
    PROM -. Eureka + EC2 discovery .-> HOST
    PROM --> AM[Alertmanager] --> PAGE[phone / email / issue]
    GRAF[Grafana] --> PROM & LOKI & TEMPO
```

**Why tail sampling at a central collector?** Keeping every trace is expensive. Keeping a random 10% loses the interesting ones. Tail sampling decides *after* a trace is complete: keep every trace with an error, every slow trace, and 10% of the rest. The decision needs all spans of a trace in one place, which is why per-host agents forward to a single central Alloy instead of sampling locally.

### 1.1 Service configuration (shared through Config Server)

```yaml
logging:
  structured:
    format:
      console: logstash              # JSON per line; MDC values (traceId, spanId) become fields
management:
  tracing:
    sampling:
      probability: 1.0               # send every span to the local agent; the central Alloy decides what to keep
  opentelemetry:
    tracing:
      export:
        otlp:
          endpoint: http://localhost:4318/v1/traces
  metrics:
    distribution:
      slo:
        http.server.requests: 100ms,200ms,400ms,1s,2s    # exact buckets for the SLOs in §3
spring:
  kafka:
    template:
      observation-enabled: true      # trace context travels in Kafka headers
    listener:
      observation-enabled: true
```

Until Phase 3 nothing collects telemetry, so `web-starter` and `edge-gateway` set `management.tracing.export.otlp.enabled: false` and the matching settings for metrics and logs. Do not use `management.tracing.export.enabled: false` for this: it also stops trace ids from travelling between services.

The outbox stores `traceparent` with each event, so one trace follows a request across HTTP, the outbox gap and Kafka ([02 §10.2](02_architecture.md)). Every error response carries the `traceId` ([05 §8](05_data_and_apis.md)): a user can report it, and you can jump straight to the trace.

### 1.2 Collecting logs with Alloy (app hosts)

```alloy
// /etc/alloy/config.alloy on app hosts (installed by the Ansible "common" role)
discovery.docker "containers" {
  host = "unix:///var/run/docker.sock"
}

discovery.relabel "services" {
  targets = []                                  // only its rules are used, below
  rule {
    source_labels = ["__meta_docker_container_label_com_docker_compose_service"]
    target_label  = "application"
  }
}

loki.source.docker "services" {
  host          = "unix:///var/run/docker.sock"
  targets       = discovery.docker.containers.targets
  relabel_rules = discovery.relabel.services.rules
  forward_to    = [loki.process.levels.receiver]
}

loki.process "levels" {
  stage.json {
    expressions = { level = "level" }
  }
  stage.labels {
    values = { level = "" }
  }
  forward_to = [loki.write.central.receiver]
}

loki.write "central" {
  endpoint {
    url = "http://obs.internal.devassess.example:3100/loki/api/v1/push"
  }
}

otelcol.receiver.otlp "local" {
  http {
    endpoint = "127.0.0.1:4318"
  }
  output {
    traces = [otelcol.exporter.otlp.central.input]
  }
}

otelcol.exporter.otlp "central" {
  client {
    endpoint = "obs.internal.devassess.example:4317"
    tls {
      insecure = true                // inside the VPC, see 06 §3.4
    }
  }
}
```

Rules for logs:

- **Labels stay few and bounded:** `application`, `level`, `host`. Never use a user id, session id or trace id as a label. Those stay inside the JSON line and are searched with LogQL filters (`| json | sessionId="..."`).
- **Sandbox and grader hosts ship only the agent and worker journals** (`loki.source.journal`, with the systemd unit as the `unit` label), never container output. Candidate programs print whatever they like: shipping that would leak code, flood Loki and let candidates inject fake log lines.
- **Never log** tokens, cookies, `Authorization` headers, file contents, hidden test names or AI prompts. Masking filters help, but they are not enough on their own: review log statements in code review.

### 1.3 Central Alloy: tail sampling

```alloy
// observability host
otelcol.receiver.otlp "in" {
  grpc {
    endpoint = "0.0.0.0:4317"
  }
  output {
    traces = [otelcol.processor.tail_sampling.keep.input]
  }
}

otelcol.processor.tail_sampling "keep" {
  decision_wait = "10s"
  policy {
    name = "errors"
    type = "status_code"
    status_code {
      status_codes = ["ERROR"]
    }
  }
  policy {
    name = "slow"
    type = "latency"
    latency {
      threshold_ms = 2000
    }
  }
  policy {
    name = "some-of-the-rest"
    type = "probabilistic"
    probabilistic {
      sampling_percentage = 10
    }
  }
  output {
    traces = [otelcol.exporter.otlp.tempo.input]
  }
}

otelcol.exporter.otlp "tempo" {
  client {
    endpoint = "127.0.0.1:4417"      // Tempo's OTLP receiver, moved off 4317
    tls {
      insecure = true
    }
  }
}
```

### 1.4 Prometheus scraping

```yaml
# prometheus.yml (excerpt)
scrape_configs:
  - job_name: spring-services
    metrics_path: /actuator/prometheus
    eureka_sd_configs:
      - server: http://eureka-a.internal.devassess.example:8761/eureka
    relabel_configs:
      - source_labels: [__meta_eureka_app_name]          # Eureka upper-cases names
        action: lowercase
        target_label: application
      # services with a separate management port publish it as "management.port" metadata
      - source_labels: [__address__, __meta_eureka_app_instance_metadata_management_port]
        regex: '([^:]+):\d+;(\d+)'
        replacement: '${1}:${2}'
        target_label: __address__

  - job_name: grader-workers
    metrics_path: /actuator/prometheus
    ec2_sd_configs:
      - region: ap-south-1
        port: 8092
        filters:
          - { name: "tag:role", values: ["grader"] }

  - job_name: node-agents
    metrics_path: /actuator/prometheus
    ec2_sd_configs:
      - region: ap-south-1
        port: 7071
        filters:
          - { name: "tag:role", values: ["sandbox"] }

  - job_name: hosts
    ec2_sd_configs:
      - region: ap-south-1
        port: 9100
    relabel_configs:
      - source_labels: [__meta_ec2_tag_role]
        target_label: role
```

Spring Cloud Netflix adds the `management.port` metadata automatically when a service's management port differs from its server port. That is how Prometheus finds 9080, 9001, 9190 and 9191 ([02 §4](02_architecture.md)). EC2 discovery needs `ec2:DescribeInstances` in the observability host's IAM role. Managed services (RDS, ElastiCache, ALB, NAT) are watched through CloudWatch, added to Grafana as a second data source, with alarms defined in Terraform.

---

## 2. Metrics that matter

**For every HTTP service: RED.** Rate, Errors, Duration, all from `http.server.requests`, which Spring Boot records automatically.
**For every host: USE.** Utilization, Saturation, Errors, from node exporter.
**For the product: domain metrics.** These are the ones you write yourself, and the ones that tell you whether users are happy:

| Metric (Prometheus name) | Type | Labels | From | Why |
|---|---|---|---|---|
| `rj_sessions_active` | gauge | `mode`, `stack` | assessment | current load |
| `rj_session_start_seconds` | histogram | `warm` (true/false) | assessment | Start → SandboxReady; SLO |
| `rj_warm_pool_available` | gauge | `profile` | workspace | empty pool = slow starts |
| `rj_node_reserved_ratio` | gauge | `node` (bounded, ≤ 24) | workspace | placement headroom |
| `rj_sandbox_oom_kills_total` | counter | `profile` | node agent | limits too tight? |
| `rj_autosave_age_seconds` | gauge (max per host) | | node agent | RPO risk (target 30 s) |
| `rj_terminal_rtt_seconds` | histogram | | stream-gateway | ping/pong round trip; SLO |
| `rj_grading_queued` | gauge | | submission | QUEUED + RUNNING; **scaling signal** ([04 §13](04_grading_engine.md)) |
| `rj_grading_duration_seconds` | histogram | `profile`, `phase` | grader | build vs test time |
| `rj_submission_e2e_seconds` | histogram | `contest` (true/false) | submission | Submit → GRADED; SLO |
| `rj_grading_integrity_failures_total` | counter | `reason` | submission | a canary passed, expected tests missing, unexpected tests ([04 §9.2](04_grading_engine.md)) |
| `rj_outbox_pending` / `rj_outbox_oldest_age_seconds` | gauge | `service` | every service with an outbox | events stuck? |
| `rj_dlt_records_total` | counter | `topic` | consumers | poison messages |
| `rj_saga_stuck` | gauge | `state` | submission reconciler | saga steps not progressing |
| `rj_ai_requests_total` | counter | `policy`, `outcome` | ai-assistant | refusals, budget blocks |
| `rj_ai_cost_usd_total` | counter | `model` | ai-assistant | spend (computed from token usage) |

**Cardinality rule:** a label may only take a small, fixed set of values. Never label by user, session, sandbox, submission, IP or URL path with ids in it. One careless `sessionId` label creates a new time series for every session, and Prometheus runs out of memory.

Writing one in code (Micrometer through Actuator, part 32 §12):

```java
@Component
class GradingQueueMetrics {
    private final SubmissionRepository submissions;
    private final AtomicLong queued = new AtomicLong();

    GradingQueueMetrics(MeterRegistry registry, SubmissionRepository submissions) {
        this.submissions = submissions;
        Gauge.builder("rj.grading.queued", queued, AtomicLong::get)
             .description("Submissions waiting for or in grading")
             .register(registry);
    }

    @Scheduled(fixedDelay = 10_000)
    void refresh() {                                   // one cheap COUNT, served by the submissions_stuck index
        queued.set(submissions.countByStatusIn(List.of(QUEUED, RUNNING)));
    }
}
```

Micrometer's `rj.grading.queued` becomes `rj_grading_queued` in Prometheus. All three instances report the same number, so dashboards use `max`, not `sum`. For autoscaling, a ShedLock-guarded job publishes this single value to CloudWatch every 30 s with `PutMetricData`. Publishing only one metric matters, because CloudWatch charges per metric. The grader Auto Scaling group uses target tracking with metric math: `queued ÷ (in-service graders × 4 slots)`, target 2.

---

## 3. Service level objectives (SLOs)

An **SLI** is a measurement: good events divided by valid events. An **SLO** is the target for it over a window, here a rolling 30 days. The **error budget** is what remains, such as 0.5% of requests. While budget remains, ship features. When it is spent, reliability work comes first. The targets come from [01 §5](01_requirements.md).

| SLO | SLI: good / valid | Target | Measured at |
|---|---|---|---|
| API availability | responses that are not 5xx / all responses except 429 | 99.5% | edge-gateway |
| API latency | GET under 200 ms, writes under 400 ms / all | 95% | edge-gateway (`le` buckets from §1.1) |
| Warm start | sessions usable within 3 s / warm starts | 95% | `rj_session_start_seconds{warm="true"}` |
| Cold start | usable within 25 s / cold starts | 95% | `rj_session_start_seconds{warm="false"}` |
| Terminal | round trips under 100 ms / all | 95% | `rj_terminal_rtt_seconds` |
| Grading, normal | graded within 2 min / submissions | 95% | `rj_submission_e2e_seconds{contest="false"}` |
| Grading, contest end | graded within 10 min / submissions | 95% | `rj_submission_e2e_seconds{contest="true"}` |
| Autosave freshness | samples with autosave age ≤ 30 s / samples of active sandboxes | 99% | `rj_autosave_age_seconds` |
| Durability | accepted submissions that get a result within 30 min | 100%: any miss is an incident | reconciler |

### 3.1 Alerting on burn rate, not on raw errors

"Error rate > 1%" alerts either too late or too often. Alert instead on how fast the budget is being used, over two windows at once: the long window proves it is significant, and the short one proves it is still happening. These numbers come from the Google SRE Workbook, for a 30-day budget:

| Severity | Long window | Short window | Burn rate | Meaning |
|---|---|---|---|---|
| page | 1 h | 5 min | 14.4 | 2% of the monthly budget gone in 1 hour |
| page | 6 h | 30 min | 6 | 5% gone in 6 hours |
| ticket | 3 days | 6 h | 1 | 10% gone in 3 days |

```yaml
# rules/slo-api.yml
groups:
  - name: slo-api-availability
    rules:
      - record: slo:api_errors:ratio_rate5m
        expr: |
          sum(rate(http_server_requests_seconds_count{application="edge-gateway", outcome="SERVER_ERROR"}[5m]))
          /
          sum(rate(http_server_requests_seconds_count{application="edge-gateway", status!="429"}[5m]))
      - record: slo:api_errors:ratio_rate1h
        expr: |
          sum(rate(http_server_requests_seconds_count{application="edge-gateway", outcome="SERVER_ERROR"}[1h]))
          /
          sum(rate(http_server_requests_seconds_count{application="edge-gateway", status!="429"}[1h]))
      # ... the same for 30m, 6h and 3d

      - alert: ApiErrorBudgetFastBurn
        expr: slo:api_errors:ratio_rate1h > (14.4 * 0.005) and slo:api_errors:ratio_rate5m > (14.4 * 0.005)
        for: 2m
        labels:
          severity: page
        annotations:
          summary: "The API is using its monthly error budget 14x faster than allowed"
          runbook: "docs/runbooks/api-errors.md"
```

---

## 4. Alerts

Every alert must be **actionable**, must link to a runbook, and must have been tested by triggering it once in staging. If an alert fires and nobody needs to do anything, delete it or turn it into a dashboard panel.

| Alert | Condition (summary) | Severity | Runbook |
|---|---|---|---|
| ApiErrorBudgetFastBurn / SlowBurn | §3.1 | page | api-errors |
| WarmStartSloBurn | warm-start SLO burning > 6× for 30 min | page | warm-pool |
| WarmPoolEmpty | `rj_warm_pool_available == 0` for 2 min during a contest | page | warm-pool |
| SandboxCapacityHigh | reserved ratio > 85% on all hosts for 10 min **and** the group is at its maximum | page | sandbox-capacity |
| GradingBacklog | `rj_grading_queued` > 2 × slots for 10 min **and** graders at maximum | page | grading-backlog |
| SubmissionNotGraded | a submission still `SNAPSHOTTING`, `QUEUED` or `RUNNING` 30 min after `submitted_at` | page | submission-stuck |
| SagaStuck | `rj_saga_stuck > 0` for 15 min | ticket | submission-stuck |
| OutboxLag | `rj_outbox_oldest_age_seconds > 60` for 5 min | page | outbox-lag |
| DeadLetters | any increase of `rj_dlt_records_total` in 15 min | ticket | dead-letters |
| KafkaUnderReplicated | under-replicated partitions > 0 for 10 min | page | kafka |
| KafkaOfflinePartitions | offline partitions > 0 | page | kafka |
| AutosaveStale | `max(rj_autosave_age_seconds) > 120` for 5 min | page | autosave |
| SandboxHostDown | agent heartbeats missing for 30 s (workspace-service marks the node `DOWN`) | ticket (recovery is automatic) | host-lost |
| UnexpectedEgress | flow logs show a connection from sandbox or grader subnets to a destination outside the allowlist | page (security) | [06 §15](06_security.md) |
| GradingIntegrity | `rj_grading_integrity_failures_total` increases | ticket | grading-integrity |
| AiSpend | AI cost today > US$5, or the month > 80% of the US$100 budget | ticket | ai |
| CertificateExpiry | an mTLS leaf certificate expires in < 7 days | ticket | certs |
| DiskFilling | a host volume > 85% | ticket | disk |
| RdsPressure (CloudWatch) | CPU > 80% for 15 min, free storage < 15%, connections > 80% of max | ticket | rds |
| ValkeyMemory (CloudWatch) | memory > 80% | ticket | valkey |
| ProbeFailing (CloudWatch) | the synthetic probe failed twice in a row (§4.1) | page | probe |
| AwsBudget | 50% / 80% / 100% of the monthly budget | ticket | cost |

**Routing (Alertmanager):** `page` goes to a phone push notification, for example a Slack or Telegram webhook with sound. `ticket` goes to email and opens a GitHub issue. A team of one cannot be on call 24/7. Outside contests, only data-loss and security alerts page at night; everything else waits until morning. During a contest, everything pages.

### 4.1 The synthetic probe

Metrics tell you that things *look* fine. A probe tells you that the product *works*. Every 5 minutes, a scheduled AWS Lambda function (outside the VPC, so it enters exactly like a user) runs the golden path in production:

1. Get a token from identity-service for the `probe` client (client-credentials grant). identity-service issues this client's tokens with `sub` set to a dedicated **probe user** and only the `CANDIDATE` role, so every service downstream treats it like an ordinary candidate. No special code paths are needed.
2. Through CloudFront and the gateway, start a practice session on the challenge `hello-probe`. The gateway accepts a bearer token instead of a session cookie for this client only.
3. Wait for SandboxReady, write a file, run the visible tests, submit, and wait for GRADED.
4. End the session. Publish success and the step timings as CloudWatch metrics. A CloudWatch alarm pages through SNS after two failures in a row.

A second check, from an uptime service outside AWS, requests the SPA and the sign-in redirect. The probe cannot cover the browser login, because real users sign in through GitHub or Google.

---

## 5. Dashboards

Dashboards are JSON files in Git (`infra/ansible/roles/observability/files/dashboards/`), provisioned by Ansible. Nobody edits production dashboards by hand.

| Dashboard | Panels |
|---|---|
| **Overview** | SLO status and error budget left, request rate, error rate and p95 per service, open alerts, deploy markers |
| **Sessions and sandboxes** | active sessions by mode and stack, warm pool per profile, warm vs cold starts, start latency heatmap, host reservation, OOM kills, autosave age |
| **Grading** | queued and running, busy slots, duration by phase and profile, outcomes, retries, dead letters, Spot interruptions, grader hosts in service |
| **Contest live** | registered vs active, submissions per minute, grading lag, leaderboard update lag, time left. This is the screen to keep open on contest day |
| **Kafka** | broker health, under-replicated partitions, request latency, bytes in and out per topic, consumer and share-group activity |
| **Data stores** | RDS (CloudWatch): CPU, connections, IOPS, replica lag; Valkey memory and evictions; Atlas metrics |
| **JVM** | heap, GC pauses, threads, Hikari pool usage and wait time, per service |
| **AI tutor** | requests by policy, refusals, budget blocks, tokens, cost per day |
| **Business** | sign-ups, sessions per day, completion rate, submissions per challenge |

Each panel's title is a question, such as "Are candidates waiting for sandboxes?", not a metric name.

---

## 6. Runbooks

Runbooks live in `docs/runbooks/<name>.md`. Each one has the same shape: **Symptoms → Impact → What already happens automatically → Diagnose → Fix → Afterwards**. Write them while building each feature, not during the first incident.

### host-lost: a sandbox host died

- **Automatic:** workspace-service marks the node `DOWN` after 30 s without heartbeats, and its sandboxes `LOST`. Each lost sandbox with an active session is restored on another host from its latest autosave (≤ 30 s of edits lost), and the candidate receives a time credit ([02 §8.8](02_architecture.md)). The Auto Scaling group replaces the instance.
- **Diagnose:** EC2 status checks; whether it was a Spot interruption (sandbox hosts should never be Spot); the agent's journal in Loki (`{unit="rj-node-agent.service", host="..."}`).
- **Fix:** usually nothing. Restores that still wait are new sandboxes in `CREATING` or `HYDRATING` on the operations page. Fix the cause (often no free capacity, or S3 access), and they are tried again.
- **Afterwards:** if hosts die repeatedly, look for kernel OOMs or disk-full events (§4 DiskFilling).

### grading-backlog: submissions are waiting

1. Are graders scaling? Check desired vs in-service capacity in the Auto Scaling group. If Spot capacity is short, the mixed-instances policy should fall back to other types. If not, temporarily raise the on-demand base.
2. Are jobs failing and being redelivered? Check `rj_grading_duration_seconds` and delivery counts. A broken stack image makes every job time out. Roll back the stack profile version ([04 §3](04_grading_engine.md)).
3. Is one challenge slow? Group durations by challenge in the logs and compare with its validation timings.

### submission-stuck: a submission has no result

1. Find it: `SELECT id, status, submitted_at FROM submissions WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING') AND submitted_at < now() - interval '30 minutes';` (served by the `submissions_stuck` index).
2. Look at its trace (the `traceId` is in the submission's logs) to see where it stopped: snapshot, job publish, grading or result.
3. The reconciler retries each step by itself. After 3 infrastructure failures the submission becomes `FAILED` and you are alerted. Fix the cause, then start a new attempt with `POST /api/v1/admin/submissions/{id}:regrade` ([04 §14](04_grading_engine.md)).

### outbox-lag: events are not flowing

The relay holds the ShedLock lock. Check: is the relay instance alive (`shedlock` table: `locked_by`, `lock_until`)? Is Kafka reachable (authentication, ACLs, broker health)? Is one poisoned row failing to serialize again and again (relay logs)? Never delete outbox rows by hand. Fix the cause, and the relay catches up in order.

### kafka: a broker is down or partitions are under-replicated

- With 3 brokers and `min.insync.replicas=2`, one broker down means everything still works. Two down means producers block; the outbox simply waits, and nothing is lost.
- Restart the broker (`systemctl status kafka`, then check disk space first: a full disk is the most common cause). Watch under-replicated partitions return to 0 before touching another broker.

### dead-letters: messages in a DLT

1. Read the record and its exception headers: `kafka-console-consumer.sh --topic grading.results.v1.submission-service.dlt --property print.headers=true --from-beginning --max-messages 5`.
2. Fix the bug (usually a consumer that cannot handle a new event shape: see [05 §14](05_data_and_apis.md)) and deploy it.
3. Replay with the admin replay tool (a small Spring Boot command that reads the DLT and re-publishes to the original topic). Consumers are idempotent, so replaying twice is harmless.

### ai: tutor errors or spend

The provider is down or rate limited: the tutor shows "unavailable" and nothing else is affected. If it persists, set `rj.features.ai-assistant=false` through Config Server. Spend is rising: look at `rj_ai_cost_usd_total` by policy, find the users at their daily limits, and check for abuse ([06 §9](06_security.md)).

### bad-deploy: errors started after a deployment

Deploy markers on the Overview dashboard show it. **Roll back first, investigate second** ([07 §11.3](07_infrastructure_and_deployment.md)).

---

## 7. Contest-day checklist

| When | Do |
|---|---|
| **2 weeks before** | Check EC2 **vCPU quotas** for on-demand and Spot. A contest of 500 needs about 21 × 8 + 16 × 8 ≈ 300 vCPUs. New accounts start far lower, and increases can take days. Request them early |
| **1 week before** | Challenges validated against the current stack image and grader revision. Load test in staging at 1.2 × expected registrations (§8.5). Capacity plan computed (§8). Status page ready |
| **1 day before** | Deployment freeze until the contest is over. Schedule the scaling: warm-pool override `registrations × 1.1` ([03 §7](03_sandbox_runtime.md)); sandbox hosts up 1 hour before; grader minimum raised 15 minutes before the end ([04 §13](04_grading_engine.md)). Confirm who watches, and where |
| **2 hours before** | Sandbox hosts scaled out, stack images pre-pulled, warm pools filling. Synthetic probe green. Contest dashboard open |
| **15 minutes before** | Warm pools full. Registration count final. Test one real start yourself |
| **During** | Watch, do not deploy. Platform failures that cost a candidate time are compensated with `time_credit_seconds`. Write down everything unusual, with times |
| **End** | The expiry job auto-submits open sessions ([02 §8.6](02_architecture.md)). Watch `rj_grading_queued` drain in under 10 minutes. Freeze, then finalize the leaderboard |
| **After** | Scale back down. Check SLOs. Write a short review: what went well, what did not, actions |

---

## 8. Capacity planning

### 8.1 Sandbox hosts

```
memory needed  = Σ (sessions per profile × reservation) × (1 + warm pool share)
usable per host = 60 GiB × 0.85 (bin-packing target, 03 §4)          = 51 GiB
hosts          = ceil(memory needed / 51 GiB) + 1 (one spare host for a host failure)
```

Worked example for the Phase 6 target of **500 concurrent sessions**, assuming 60% Java and 40% Python or Node:

| Part | Calculation | Result |
|---|---|---|
| Java | 300 × 2.5 GiB | 750 GiB |
| Python / Node | 200 × 0.75 GiB | 150 GiB |
| Warm pool (10%) | 900 GiB × 0.10 | 90 GiB |
| Total | | 990 GiB |
| Hosts | ceil(990 / 51) + 1 | **21 r7i.2xlarge** (the group's maximum is 24) |

Also check the CPU cap: at most 40 sandboxes per host ([03 §17](03_sandbox_runtime.md)), so 21 hosts hold up to 840 sandboxes. Memory is the limit, not the cap.

### 8.2 Grader hosts

```
slots needed = submissions × average job time / (drain target − host start-up time)
```

For 500 submissions at 75 s each, drained in 10 minutes, with hosts started in advance: 500 × 75 s / 600 s = 62.5 slots → **16 c7i.2xlarge hosts** with 4 slots each (64 slots). Submissions do not all arrive at once: most come in the last 5 minutes, and the auto-submit at the deadline adds the rest. The load test (§8.5) checks this assumption.

### 8.3 Control plane

The control plane is light. 500 sessions create roughly 50–150 requests per second: polling every 10 s, saves, test runs, heartbeats. Three m7i.xlarge hosts exist for availability (one per AZ), not for load. Add a fourth host when CPU stays above 60% or latency SLOs start burning.

### 8.4 Data stores

| Store | Sizing rule | At 500 sessions |
|---|---|---|
| PostgreSQL connections | services using PostgreSQL × instances × pool size | 8 × 3 × 10 = 240 of about 900 allowed on db.m7g.large |
| Valkey | HTTP sessions + leaderboards + rate-limit counters | < 1 GiB |
| MongoDB (activity) | about 1 bucket per session-minute | 500 × 90 min = 45,000 documents per contest, about 1–2 GiB |
| Kafka | events are small; disks are sized for 7 days of retention | a few GiB |
| S3 | content-addressed autosaves only store changed files | tens of GiB per month |

With virtual threads, the **connection pool is the back-pressure**: thousands of virtual threads can wait for 10 connections without harm. Do not raise pool sizes to "fix" waiting; find the slow query. Since JDK 24 (JEP 491), `synchronized` blocks no longer pin virtual threads to carrier threads, a classic trap with older JDKs.

### 8.5 Load tests (Gatling 3.17 with gatling-maven-plugin 4.23, Java DSL)

Three scenarios, run in staging before every contest-sized change:

1. **Start storm:** 500 session starts in 2 minutes. Checks placement, warm pools and start latency.
2. **Terminal soak:** 500 open WebSockets sending a keystroke every second for 30 minutes. Checks the terminal SLO and stream-gateway memory.
3. **Submission cliff:** 500 submissions in 5 minutes. Checks the snapshot path, Kafka, grader scaling and the drain time.

```java
public class SubmissionCliffSimulation extends Simulation {

    HttpProtocolBuilder protocol = http.baseUrl("https://app.staging.devassess.example");

    ScenarioBuilder submit = scenario("submit at the end")
        .feed(csv("sessions.csv").circular())              // sessionId, cookie, xsrf of pre-created test users
        .exec(http("submit")
            .post("/api/v1/sessions/#{sessionId}/submissions")
            .header("Cookie", "#{cookie}")
            .header("X-XSRF-TOKEN", "#{xsrf}")                // the BFF checks CSRF on every write
            .header("Idempotency-Key", "#{randomUuid()}")
            .check(status().is(202)));

    {
        setUp(submit.injectOpen(rampUsers(500).during(Duration.ofMinutes(5))))
            .protocols(protocol)
            .assertions(global().failedRequests().percent().lt(1.0));
    }
}
```

Test users sign in through a **mock OIDC provider that exists only in staging**. The same provider serves the Playwright end-to-end tests. identity-service refuses to start with the `prod` profile if a mock provider is configured, so a configuration mistake cannot open a back door.

---

## 9. Cost model

Approximate on-demand prices for ap-south-1 at the time of writing. Check the AWS Pricing Calculator before you spend money, because prices change.

### 9.1 Learning environment (pay per hour of use)

A "staging-lite" stack: one host per role, Kafka and Valkey as containers on the app host, MongoDB Atlas free tier.

| Item | Size | ≈ US$ per hour |
|---|---|---|
| App host (all services, Kafka, Valkey, Prometheus and Grafana as containers) | 1 × m7i.xlarge | 0.20 |
| Sandbox host (about 9 Java sandboxes) | 1 × r7i.xlarge | 0.27 |
| Grader host | 1 × c7i.xlarge Spot | 0.07 |
| PostgreSQL | RDS db.t4g.small, single-AZ | 0.04 |
| ALB + one NAT gateway | | 0.08 |
| **Per hour of use** | | **≈ 0.66** |

| Monthly | ≈ US$ |
|---|---|
| 100 hours of use | 66 |
| Always on: Route 53 zones, S3, ECR, Secrets Manager, domain (yearly fee spread out) | 10–15 |
| Claude API while testing the tutor (or US$0 with Ollama locally) | 5–20 |
| **Total** | **≈ 80–100** (about 50 at 50 hours of use) |

How to keep it there:

- Run `terraform destroy` at the end of each session, plus a scheduled job that destroys staging at night in case you forget.
- Set AWS Budgets alerts at US$50, US$80 and US$100.
- Stop RDS between sessions. AWS starts a stopped instance again after 7 days, so destroy it if you will be away longer (keep a final snapshot).
- New AWS accounts receive sign-up credits under the free tier. Check the current offer and use them for this.

### 9.2 Production baseline (no contest running)

| Item | Size | ≈ US$ per month |
|---|---|---|
| App hosts | 3 × m7i.xlarge | 440 |
| Sandbox hosts, minimum | 2 × r7i.2xlarge | 770 |
| Grader base | 1 × c7i.2xlarge on-demand | 260 |
| Kafka | 3 × m7i.large + 3 × 100 GiB gp3 | 245 |
| Observability | m7i.large + 200 GiB gp3 | 90 |
| Jenkins | t3.large (stopped at night) + Spot agents | 50 |
| RDS PostgreSQL | db.m7g.large Multi-AZ + 100 GiB | 270 |
| ElastiCache for Valkey | 2 × cache.t4g.medium | 80 |
| MongoDB Atlas | M10 + PrivateLink | 75 |
| NAT gateways | 2 + data processing | 90 |
| Load balancers | public + internal ALB | 55 |
| CloudFront + WAF | 2 web ACLs with managed rules | 40 |
| S3 | storage + requests (autosave PUTs dominate) | 40 |
| Data transfer to the internet | 150–300 GB | 25 |
| CloudWatch, Secrets Manager, KMS, Route 53, ECR, SES | | 50 |
| **AWS total, on-demand** | | **≈ 2,580** |
| With a 1-year Compute Savings Plan on the steady EC2 (≈ 25% off ≈ 1,760) | | **≈ 2,150** |
| Claude API for the tutor, held by budgets ([02 §16.4](02_architecture.md)) | | ≈ 100 |

So the baseline is roughly **US$2.1–2.6k per month**, before contests.

### 9.3 Peaks and unit costs

- **One 3-hour contest with 500 candidates:** 19 extra sandbox hosts × 4 h (including the hour before) × US$0.53 ≈ US$40, plus about 15 Spot graders for an hour ≈ US$3, plus image pulls through NAT. In total **≈ US$50 per contest**.
- **One Java session-hour:** a host costs US$0.53 per hour and holds about 20 sandboxes, so ≈ US$0.03. Grading a submission (75 s on a quarter of a Spot host) costs less than US$0.001. **The compute cost of a session is about US$0.03–0.05 per hour.**
- **The AI tutor dominates when used:** a 30-message session on Claude Opus 5.5 costs about US$1.70 ([02 §16.4](02_architecture.md)), 30–50 times the compute cost of the session. Budgets and per-policy limits exist for this reason. Which model to use is your product decision; the cost table in 02 §16.4 shows the alternatives.

### 9.4 Cost levers, biggest first

1. Lower the sandbox minimum from 2 to 1 at night with a scheduled action, if practice traffic allows: about −US$190 per month.
2. Use a Savings Plan for the steady part (above).
3. Use Graviton (arm64) for app hosts and Kafka: about 20% cheaper. The stack images must also be built for arm64 before sandbox and grader hosts can move.
4. Bake AMIs with the stack images, so new hosts stop pulling gigabytes through NAT.
5. Use VPC interface endpoints for ECR only if NAT data charges grow larger than their fixed cost.

---

## 10. Backup and disaster recovery

### 10.1 What is protected, and how

| Data | Protection | RPO (data loss) | RTO (time to recover) |
|---|---|---|---|
| PostgreSQL (all services) | Multi-AZ synchronous standby; automated backups with point-in-time recovery for 35 days; automated backups replicated to a second Region (for example ap-south-2, Hyderabad, if cross-Region backup replication supports the pair; otherwise ap-southeast-1) | 0 for an AZ failure; about 5 min for corruption; minutes for a Region failure | 1–2 min automatic failover; about 1 h for point-in-time recovery |
| S3: submissions, challenge content, audit | versioning; Object Lock for audit; Cross-Region Replication with a multi-Region KMS key for `rj-hidden` | about 15 min (replication) | minutes (point the services at the replica bucket) |
| S3: workspaces (autosaves) | versioning; no cross-Region copy (short-lived data) | 30 s (autosave interval) | restore on another host, automatic |
| MongoDB (activity) | Atlas cloud backups (daily snapshots) | 24 h, acceptable for integrity signals | about 1 h |
| Valkey | none needed: sessions can be lost (users sign in again); leaderboards rebuild from PostgreSQL ([ADR-017](10_decisions.md)) | n/a | minutes |
| Kafka | none: not a source of truth. The outbox and the reconcilers re-drive in-flight work ([07 §4.3](07_infrastructure_and_deployment.md)) | n/a | rebuild from Ansible |
| Configuration, infrastructure, dashboards | Git | 0 | minutes |
| Terraform state | S3 versioning | 0 | minutes |
| Images | ECR replication to the second Region | 0 | n/a |

**Backups live in a separate AWS account** too (AWS Backup cross-account copy with a vault lock). If an attacker gets admin rights in production, they still cannot delete the backups.

### 10.2 Scenarios

| Scenario | What happens |
|---|---|
| A host dies | Automatic ([02 §8.8](02_architecture.md), runbook host-lost) |
| An AZ fails | App hosts in the other two AZs carry on; RDS and Valkey fail over; Kafka keeps a majority (2 of 3) and `min.insync.replicas=2` is still met. Sandboxes in the lost AZ restore in the other sandbox AZ, which scales out. Candidates lose at most 30 s of edits and get time credits |
| Bad migration or deleted data | Point-in-time restore to a *new* instance, compare, copy the correct rows back. Never restore over the live database |
| The whole Region fails | Run Terraform for the DR Region (the environments take the Region as a variable), restore RDS from the replicated backups, switch to the replicated buckets, change DNS. Target RTO **8 hours**, RPO **≤ 15 minutes**. Active-active across Regions is out of scope ([01 §6](01_requirements.md)) |
| Credentials leaked or account compromised | Rotate secrets ([06 §8](06_security.md)), revoke sessions, restore from the backup account if anything was destroyed |

### 10.3 Drills

An untested backup is a hope, not a backup. Every quarter, restore the production RDS backup into staging, run the smoke tests against it, and write down how long it took. Once a year, rehearse the Region scenario in staging.

---

## 11. Chaos and resilience testing

Break things on purpose, in staging, with a hypothesis written down first. Grow the blast radius slowly. **AWS Fault Injection Service (FIS)** runs most of these experiments safely, with stop conditions tied to CloudWatch alarms.

| Experiment | How | Expected result |
|---|---|---|
| Kill a sandbox host during sessions | FIS `aws:ec2:terminate-instances` | sessions resume elsewhere; ≤ 30 s of edits lost; time credit given |
| Spot interruption on a grader mid-job | FIS `aws:ec2:send-spot-instance-interruptions` | running jobs released and graded once elsewhere; no duplicate results |
| Stop one Kafka broker | `systemctl stop kafka` | no errors visible to users; no lost submissions |
| RDS failover | FIS `aws:rds:reboot-db-instances` with forced failover | 1–2 min of retries; the outbox catches up; no lost events |
| Valkey failover | `aws elasticache test-failover` | a few users may need to sign in again; leaderboards rebuild |
| Claude API unreachable | block it with a security group change in staging | the tutor says "unavailable"; everything else works |
| Slow downstream service | Toxiproxy (Testcontainers module) in integration tests | timeouts fire, circuit breakers open, fallbacks answer ([02 §7.3](02_architecture.md)) |
| Workspace disk full | write until the XFS quota stops it | the candidate sees a clear error; the host and other sandboxes are unaffected |
| Lost network between AZs | FIS `aws:network:disrupt-connectivity` | the service degrades as designed in §10.2 |

---

## 12. Production readiness checklist

Use this before Phase 6 ends ([09](09_roadmap.md)), and again for every new service.

**Every service**

- [ ] Liveness and readiness probes; graceful shutdown; deploy tested without errors under load
- [ ] Timeouts on every outgoing call; retries only for idempotent operations; circuit breakers where a dependency can be slow
- [ ] RED metrics, a dashboard, alerts with runbooks; JSON logs with `traceId`; traces through Kafka
- [ ] No secrets in configuration or images; least-privilege database user; scopes checked on `/internal/**`
- [ ] Flyway migrations backward compatible (expand and contract)
- [ ] Events through the outbox; idempotent consumers; a DLT with an alert and a replay tool
- [ ] Contract tests for its APIs and events; load tested at the target
- [ ] OpenAPI published; an owner named; resource limits set

**The platform**

- [ ] SLOs defined, burn-rate alerts tested, alert routing tested end to end (including the phone)
- [ ] Backups restored successfully in a drill; DR runbook rehearsed in staging
- [ ] Escape regression suite green on the current images ([06 §14](06_security.md)); an external penetration test done
- [ ] vCPU and other service quotas raised for the peak
- [ ] Cost alarms and AWS Budgets active
- [ ] Privacy notice, data retention jobs and account deletion tested ([06 §11](06_security.md))
- [ ] Status page and incident process ready ([06 §15](06_security.md))
- [ ] A full contest rehearsal in staging at 1.2 × the expected size
