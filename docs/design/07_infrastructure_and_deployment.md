# 07 · Infrastructure and Deployment

← [Back to the index](README.md)

How DevAssess runs on AWS (region **ap-south-1**, Mumbai) and on your laptop, how it is built and shipped, and how it changes without downtime. Version 1 uses the tools from your notes: EC2, Docker Compose, Terraform, Ansible and Jenkins. Version 2 moves to Kubernetes (§14) once the basics are solid ([ADR-013](10_decisions.md)).

---

## 1. Environments

| Environment | Purpose | Where | Size | Lifetime |
|---|---|---|---|---|
| **local** | development | your laptop: WSL2 + Docker (§13) | infrastructure in Compose, 3–6 services at a time | always |
| **staging** | integration tests, E2E, escape suite, load tests, rehearsals | AWS | one host per group | created with Terraform when needed, destroyed when idle |
| **prod** | real users | AWS, separate account (from Phase 6) | §4 | always |

Use **AWS Organizations** with one account per environment from Phase 6 (it costs nothing). Separate accounts give a separate blast radius, separate bills and separate permissions. Sign in with IAM Identity Center, never with long-lived access keys.

---

## 2. AWS architecture

```mermaid
flowchart TB
    U[Users] --> CF[CloudFront + WAF<br/>app.devassess.example]
    U --> R53[Route 53]
    CF -->|static| S3F[(S3 frontend)]
    CF -->|/api /oauth2 /login| ALB
    U -->|auth. ws. *.preview.| ALB[Public ALB + WAF<br/>ap-south-1]

    subgraph VPC["VPC 10.20.0.0/16, three AZs"]
        subgraph PUB[Public subnets]
            ALB
            NAT[NAT gateways a, b]
        end
        subgraph APP[App subnets]
            AH["App hosts x3<br/>m7i.xlarge, Docker Compose<br/>all Spring services"]
            IALB[Internal ALB<br/>identity.internal...]
            OBS[Observability host]
            JEN[Jenkins]
        end
        subgraph SBX[Sandbox subnets]
            SH["Sandbox hosts 2..24<br/>r7i.2xlarge, Docker + gVisor"]
        end
        subgraph GRD[Grader subnets]
            GH["Grader hosts 1..16<br/>c7i.2xlarge, mostly Spot"]
        end
        subgraph DATA[Data subnets]
            RDS[(RDS PostgreSQL 18<br/>Multi-AZ)]
            VK[(ElastiCache Valkey<br/>primary + replica)]
            KF[[Kafka 4.4 x3<br/>KRaft]]
        end
    end
    ALB --> AH
    AH --> IALB
    AH --> RDS & VK & KF
    AH -->|mTLS 7070| SH
    GH --> KF
    SH & GH --> S3[(S3 buckets<br/>gateway endpoint)]
    AH --> ATLAS[(MongoDB Atlas<br/>PrivateLink)]
    AH --> SES[Amazon SES]
    AH --> CLAUDE[Claude API]
    SH & GH & AH --> ECR[ECR]
```

---

## 3. Network design

### 3.1 Address plan

| Tier | AZ a | AZ b | AZ c | Contents |
|---|---|---|---|---|
| public | 10.20.0.0/24 | 10.20.1.0/24 | 10.20.2.0/24 | ALB, NAT gateways |
| app | 10.20.10.0/24 | 10.20.11.0/24 | 10.20.12.0/24 | app hosts, internal ALB, observability, Jenkins |
| sandbox | 10.20.20.0/22 | 10.20.24.0/22 | — | sandbox hosts (two AZs are enough) |
| grader | 10.20.30.0/23 | 10.20.32.0/23 | 10.20.34.0/23 | grader hosts (three AZs = more Spot capacity pools) |
| data | 10.20.40.0/24 | 10.20.41.0/24 | 10.20.42.0/24 | RDS, ElastiCache, Kafka brokers |

Docker's default bridge range on hosts must not overlap the VPC. Set `default-address-pools` in `daemon.json` to `172.30.0.0/16`.

### 3.2 Security groups (who may talk to whom)

| Group | Inbound | Notes |
|---|---|---|
| `sg-alb` | 0.0.0.0/0 → 443 | public ALB; the API path additionally requires CloudFront's secret header (§6.3) |
| `sg-ialb` | `sg-app` → 443 | internal ALB in front of identity-service (§6.2) |
| `sg-app` | `sg-alb` → 8080, 9000, 8090, 8091 and their management ports 9080, 9001, 9190, 9191 (health checks); `sg-ialb` → 9000, 9001; `sg-app` → service ports; `sg-sandbox` → 8483 (agent heartbeats, mTLS); `sg-obs` → metrics ports | services talk to each other inside this group |
| `sg-sandbox` | `sg-app` → 7070; `sg-obs` → 7071 (agent metrics), 9100 (node exporter) | only control-plane hosts reach agents |
| `sg-grader` | `sg-obs` → 8092, 9100 | nothing else; graders only connect outward |
| `sg-rds` | `sg-app` → 5432 | |
| `sg-valkey` | `sg-app` → 6379 | |
| `sg-kafka` | `sg-app`, `sg-grader` → 9093 (SASL_SSL); `sg-kafka` → 9094 (controller); `sg-obs` → 9404 (JMX exporter), 9100 | |
| `sg-obs` | `sg-app`, `sg-sandbox`, `sg-grader`, `sg-kafka` → 3100 (Loki push), 4317 (OTLP to the central Alloy); otherwise SSM port forwarding only | Grafana is never public |

### 3.3 Egress and endpoints

- **S3 gateway endpoint** (free): snapshot and archive traffic stays off the NAT gateway. NAT gateways charge per GB processed.
- **Two NAT gateways** (AZ a and b). AZ c routes through AZ b; only one Kafka broker and some graders live there.
- Interface endpoints (ECR, SSM, Secrets Manager) cost about $7 per month each per AZ. At this size NAT is cheaper; add endpoints only if NAT traffic grows.
- **VPC flow logs** on the sandbox and grader subnets, to S3. Unexpected outbound connections from these subnets are an alarm ([06 §4](06_security.md)).

---

## 4. Compute layout (v1)

| Host group | Instance | Prod baseline → peak | Runs | Purchase |
|---|---|---|---|---|
| **app** | m7i.xlarge (4 vCPU, 16 GiB) | 3 (one per AZ) | every Spring service as a container (Docker Compose, host networking) | on-demand → Savings Plan once stable |
| **sandbox** | r7i.2xlarge (8 vCPU, 64 GiB) | 2 → 24 | `sandbox-node-agent` (systemd), Docker + gVisor | on-demand (interrupting a live session is unacceptable) |
| **grader** | c7i / c6i / m7i .2xlarge | 1 on-demand + 0–15 Spot | `grader-worker` (systemd), Docker + gVisor | Spot, capacity-optimized |
| **kafka** | m7i.large (2 vCPU, 8 GiB) + 100 GiB gp3 | 3 | Kafka 4.4, KRaft combined mode | on-demand |
| **observability** | m7i.large + 200 GiB gp3 | 1 | Prometheus, Alertmanager, Grafana, Loki, Tempo, central Alloy ([08 §1](08_operations.md)) | on-demand |
| **jenkins** | t3.large controller + Spot agents | 1 + 0–2 | Jenkins LTS | stop when idle (learning) |

### 4.1 App hosts

Every app host runs the same Compose file with one container per service. Host networking means each service uses its fixed port ([02 §4](02_architecture.md)), and Eureka registers the host's IP.

```yaml
# /opt/rj/compose.yml, templated by Ansible (one block per service)
services:
  submission-service:
    image: ${ECR}/devassess/submission-service:${SUBMISSION_SERVICE_TAG}
    network_mode: host
    restart: unless-stopped
    mem_limit: 768m
    environment:
      SPRING_PROFILES_ACTIVE: prod
      JAVA_TOOL_OPTIONS: "-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
    logging:
      driver: json-file
      options: { max-size: "10m", max-file: "3" }
```

Memory budget per app host (16 GiB): 14 services × about 600 MB ≈ 8.5 GiB, plus the OS, Docker and Alloy ≈ 10 GiB. That leaves headroom for spikes and for a fourth instance during deploys.

### 4.2 Sandbox and grader hosts

- Amazon Linux 2023, an XFS data volume (`/srv/rj` and `/var/lib/docker`, mounted with `prjquota`), Docker, gVisor, JDK 25 for the host daemon. Configured by the Ansible roles in §8.
- **Scale-out:** user data downloads the Ansible bundle from the artifacts bucket and runs it locally (`ansible-playbook -c local`). The host configures itself in about 3–5 minutes. Phase 6 bakes AMIs (EC2 Image Builder running the same roles), so scale-out takes about 2 minutes.
- **Scale-in:** a lifecycle hook marks the node `DRAINING` in `workspace-service`. A sandbox host waits until its sessions end, or until idle practice sessions have been suspended and can resume elsewhere. A grader host drains its job slots first.

### 4.3 Kafka

- 3 brokers, one per AZ, **KRaft combined mode** (each node is broker *and* controller) to save money. Apache recommends dedicated controllers for critical deployments; move to 3 controllers + 3 brokers when traffic grows.
- `default.replication.factor=3`, `min.insync.replicas=2`, `unclean.leader.election.enable=false`, `auto.create.topics.enable=false`. Topics are created by Ansible with explicit settings ([05 §6](05_data_and_apis.md)).
- Listeners: `SASL_SSL` for clients on 9093, `CONTROLLER` on 9094. SCRAM users and ACLs per service.
- Share groups: verify that `share.version` is enabled and set `share.auto.offset.reset=earliest` for the `graders` group ([04 §11.3](04_grading_engine.md)).
- Kafka is **not the source of truth** for anything. If the cluster were lost, the outbox tables and the saga and reconciliation loops rebuild every in-flight process from PostgreSQL state.

---

## 5. Managed data services

| Service | Prod | Staging / learning | Notes |
|---|---|---|---|
| **RDS PostgreSQL 18** | db.m7g.large, Multi-AZ, gp3 100 GiB, automated backups 35 days (point-in-time recovery, the RDS maximum; matches the privacy notice in [06 §11](06_security.md)), Performance Insights | db.t4g.small, single-AZ | parameter group: `rds.force_ssl=1`, `log_min_duration_statement=500`; Hikari pool 10 per instance (8 services × 3 instances × 10 = 240 connections, [08 §8.4](08_operations.md)) |
| **ElastiCache for Valkey** | cache.t4g.medium primary + replica, automatic failover, encryption in transit and at rest, user auth | Valkey container on an app host | cluster mode **disabled**: Spring Session, rate limiting and pub/sub stay simple |
| **MongoDB Atlas** | M10 in AWS ap-south-1, PrivateLink | M0 free tier over TLS with an IP access list | or self-host a 3-node replica set with Ansible (more work, more learning) |
| **S3** | buckets in [05 §5](05_data_and_apis.md) | same, with `staging` in the names | Block Public Access, TLS-only policies |
| **ECR** | `devassess/<service>`, `devassess-stacks/<profile>` | shared or separate | tag immutability; lifecycle: keep the last 30 images per repository |
| **SES** | domain verified with DKIM, SPF and DMARC; production access requested | sandbox mode (verified addresses only) | bounces and complaints → SNS → notification-service suppresses the address |

---

## 6. DNS, TLS and CDN

### 6.1 Public names

| Name | Points to | Certificate |
|---|---|---|
| `app.devassess.example` | CloudFront | ACM in **us-east-1**. CloudFront only accepts certificates from that region |
| `auth.devassess.example` | public ALB | ACM `*.devassess.example` in ap-south-1 |
| `ws.devassess.example` | public ALB | same |
| `origin-app.devassess.example` | public ALB (used only by CloudFront) | same |
| `*.preview.devassess-usercontent.example` | public ALB | ACM `*.preview.devassess-usercontent.example` (a wildcard covers exactly one label, which is the token) |

### 6.2 Internal names

A Route 53 **private** hosted zone `internal.devassess.example`, attached to the VPC:

| Name | Points to | Why |
|---|---|---|
| `identity.internal.devassess.example` | internal ALB → identity-service | token and JWKS endpoints for services ([02 §7.2](02_architecture.md)) |
| `eureka-a.internal…`, `eureka-b.internal…` | the two app hosts that run discovery-server | Eureka peers and clients |
| `config.internal…` | the two app hosts that run config-server | config import at startup |
| `kafka-1..3.internal…` | brokers | bootstrap servers |
| `obs.internal…` | observability host | Loki push, OTLP traces, Prometheus and Grafana through SSM ([08 §1](08_operations.md)) |

The names are under the real domain, so ACM can issue a normal certificate (`*.internal.devassess.example`), validated through the public zone. Ansible updates host records when hosts change. Tokens keep the public issuer (`https://auth.devassess.example`): resource servers fetch keys from the internal JWKS URL and still validate the `iss` claim.

### 6.3 CloudFront and ALB rules

**CloudFront behaviors**

| Path | Origin | Cache | Notes |
|---|---|---|---|
| `/assets/*` | S3 (origin access control) | 1 year, immutable | file names contain content hashes |
| `/api/*`, `/oauth2/*`, `/login/*`, `/logout` | `origin-app.devassess.example` | disabled | forward all cookies, headers and query strings; add a secret header `X-RJ-Origin: <random>` |
| `/*` (default) | S3 | `index.html` no-cache | unknown paths return `index.html` (client-side routing) |

The response headers policy sets CSP, HSTS, `X-Content-Type-Options` and `Referrer-Policy` ([06 §7](06_security.md)). SSE through CloudFront needs keep-alive comments, because the origin read timeout is 30 s by default ([05 §12](05_data_and_apis.md)).

**ALB listener rules (443)**

| Host | Extra condition | Target |
|---|---|---|
| `origin-app.devassess.example` | header `X-RJ-Origin` matches | gateway :8080 |
| `origin-app.devassess.example` | header missing or wrong | fixed 403 (forces API traffic through CloudFront and its WAF) |
| `auth.devassess.example` | | identity-service :9000 |
| `ws.devassess.example` | | stream-gateway :8090 |
| `*.preview.devassess-usercontent.example` | | preview-proxy :8091 |

The ALB idle timeout is set to 120 s, and WebSocket clients ping every 20 s. The idle timeout is per load balancer, not per target group. Port 80 redirects to 443.

---

## 7. Terraform

```
infra/terraform/
├── modules/
│   ├── network/        VPC, subnets, route tables, NAT, S3 endpoint, flow logs
│   ├── edge/           public + internal ALB, listeners and rules, WAF, CloudFront, ACM, DNS records
│   ├── data/           RDS, ElastiCache, KMS keys, S3 buckets and policies
│   ├── kafka/          broker instances, volumes, private DNS
│   ├── hostgroup/      launch template + Auto Scaling group + IAM role (app, sandbox, grader)
│   ├── registry/       ECR repositories and lifecycle policies
│   ├── secrets/        Secrets Manager entries (values are set outside Terraform)
│   └── observability/  observability host, SNS topics, CloudWatch alarms, AWS Budgets
├── envs/
│   ├── staging/        backend.tf, main.tf, terraform.tfvars
│   └── prod/
└── global/             Route 53 public zones, us-east-1 certificate, IAM Identity Center
```

```hcl
# envs/prod/backend.tf: S3 state with native locking (Terraform 1.10+, no DynamoDB table)
terraform {
  required_version = "~> 1.17"
  required_providers {
    aws = { source = "hashicorp/aws", version = "~> 6.75" }
  }
  backend "s3" {
    bucket       = "devassess-tfstate-prod"
    key          = "prod/terraform.tfstate"
    region       = "ap-south-1"
    encrypt      = true
    use_lockfile = true
  }
}
```

```hcl
# envs/prod/main.tf (excerpt)
module "sandbox_hosts" {
  source             = "../../modules/hostgroup"
  name               = "sandbox"
  instance_types     = ["r7i.2xlarge"]
  subnet_ids         = module.network.sandbox_subnet_ids
  security_group_ids = [module.network.sg_sandbox]
  min_size           = 2
  max_size           = 24
  use_spot           = false
  data_volume_gb     = 300                      # XFS: /srv/rj and /var/lib/docker
  metadata_hop_limit = 1                        # IMDSv2 only, one hop
  policy_json        = data.aws_iam_policy_document.sandbox_host.json
}

data "aws_iam_policy_document" "sandbox_host" {
  statement {
    actions   = ["s3:GetObject", "s3:PutObject"]
    resources = ["${module.data.workspaces_bucket_arn}/*"]
  }
  statement {
    actions   = ["s3:GetObject"]
    resources = ["${module.data.content_bucket_arn}/challenges/*"]   # starters only
  }
}
```

Rules:
- One state file per environment.
- `terraform plan` runs on every pull request; `apply` needs approval (§10).
- AWS Budgets alarms at 50%, 80% and 100% of the monthly budget, plus Cost Anomaly Detection.

---

## 8. Ansible

```
infra/ansible/
├── inventories/{staging,prod}/aws_ec2.yml     dynamic inventory: hosts grouped by the "role" tag
├── group_vars/{all,app,sandbox,grader,kafka,observability}.yml
├── roles/
│   ├── common/          sysctls, time sync, automatic security updates, Alloy agent
│   ├── docker/          Docker Engine, daemon.json (live-restore, icc false, address pools, log rotation)
│   ├── gvisor/          runsc install + runtime registration + "hello-world under runsc" check
│   ├── xfs_data/        format and mount the data volume with prjquota
│   ├── pki/             private CA; 30-day leaf certificates for agents and their clients
│   ├── node_agent/      JDK 25, agent JAR, systemd unit, sandbox network, iptables rules
│   ├── grader_worker/   JDK 25, worker JAR, systemd unit, Spot interruption watcher
│   ├── app_stack/       Compose file, image tags, rolling deploy steps (§11)
│   ├── kafka/           Kafka 4.4 KRaft, SASL_SSL, topics, ACLs, JMX exporter
│   └── observability/   Prometheus, Alertmanager, Grafana, Loki, Tempo, central Alloy
└── playbooks/
    ├── site.yml          converge everything (bootstrap)
    ├── deploy-app.yml    rolling deploy of app services (serial: 1)
    ├── deploy-daemons.yml
    └── rotate-certs.yml
```

- **No SSH.** Ansible connects through AWS Systems Manager (the `amazon.aws.aws_ssm` connection plugin) with an S3 bucket for file transfer. Port 22 is closed everywhere. Hosts are found by the `amazon.aws.aws_ec2` inventory plugin.
- **Idempotent roles:** running `site.yml` twice changes nothing the second time (part 29).
- Secrets come from Secrets Manager at run time (the `amazon.aws.secretsmanager_secret` lookup), never from the repository. Ansible Vault is only for local test values.

Example: the gVisor role installs the binaries, and the Docker role's `daemon.json` template registers the runtime. That is exactly what `runsc install` would write, but a template keeps the file declarative and idempotent.

```yaml
# roles/gvisor/tasks/main.yml
- name: Install runsc and its containerd shim (checksums verified)
  ansible.builtin.get_url:
    url: "https://storage.googleapis.com/gvisor/releases/release/{{ gvisor_release }}/x86_64/{{ item }}"
    dest: "/usr/local/bin/{{ item }}"
    mode: "0755"
    checksum: "sha512:https://storage.googleapis.com/gvisor/releases/release/{{ gvisor_release }}/x86_64/{{ item }}.sha512"
  loop: [runsc, containerd-shim-runsc-v1]
  notify: restart docker

- name: Restart Docker now if anything changed
  ansible.builtin.meta: flush_handlers

- name: Verify that a container runs under gVisor
  ansible.builtin.command: docker run --rm --runtime=runsc hello-world
  changed_when: false
```

```json
{
  "live-restore": true,
  "icc": false,
  "default-address-pools": [{ "base": "172.30.0.0/16", "size": 24 }],
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" },
  "runtimes": { "runsc": { "path": "/usr/local/bin/runsc" } }
}
```

The JSON above is the rendered `roles/docker/templates/daemon.json.j2` on sandbox and grader hosts. Pin `gvisor_release` to a dated release in `group_vars`, and test new releases in staging first. Installation steps: [gVisor install guide](https://gvisor.dev/docs/user_guide/install).

---

## 9. Building artifacts

| Artifact | Built by | Stored in | Identity |
|---|---|---|---|
| Spring service images | **Jib** (`jib-maven-plugin` 3.5.4); no Dockerfile (part 22 §13) | ECR `devassess/<service>` | tag `git-<sha>` |
| Host daemons (node agent, grader worker) | Spring Boot executable JAR | S3 `artifacts/releases/<service>/<sha>.jar` + `.sha256` | git SHA |
| Stack images | Dockerfile in `stacks/<profile>/` | ECR `devassess-stacks/<profile>` | version + digest |
| Frontend | `npm ci && npm run build` | S3 frontend bucket | git SHA |
| Ansible bundle | `tar` of `infra/ansible` | S3 `artifacts/ansible/<sha>.tgz` | git SHA |

Jib configuration in the services' parent POM:

```xml
<plugin>
  <groupId>com.google.cloud.tools</groupId>
  <artifactId>jib-maven-plugin</artifactId>
  <version>3.5.4</version>
  <configuration>
    <from>
      <image>eclipse-temurin:25-jre@sha256:REPLACE_WITH_PINNED_DIGEST</image>
    </from>
    <to>
      <image>${ecr.registry}/devassess/${project.artifactId}:${image.tag}</image>
      <credHelper>ecr-login</credHelper>
    </to>
    <container>
      <user>65532:65532</user>                 <!-- never run as root -->
      <jvmFlags>
        <jvmFlag>-XX:MaxRAMPercentage=75</jvmFlag>
      </jvmFlags>
    </container>
  </configuration>
</plugin>
```

A **release manifest** in Git (`deploy/releases/prod.yml`) lists which SHA of each service is live. Deploying means changing that file through a pull request. Ansible deploys exactly what it says. Rolling back means reverting the commit. This is "GitOps" without Kubernetes.

---

## 10. CI/CD with Jenkins

### 10.1 Pipelines

| Pipeline | Trigger | Stages |
|---|---|---|
| **devassess** (monorepo, multibranch) | every push and pull request | build + unit + integration tests (Testcontainers) → contract tests → security scans → *(main)* publish images, JARs, frontend → deploy staging → E2E + escape suite → **approval** → deploy prod → smoke test |
| **challenges** | push to the challenges repository | validation gate ([04 §4](04_grading_engine.md)) → register the version (VALIDATED) |
| **stack-images** | change in `stacks/`, and monthly | build → scan → run validation for every challenge using the profile → activate the profile version |
| **infra** | change in `infra/` | `terraform fmt -check`, `validate`, `plan` (pull request) → `apply` with approval (main) → `ansible-playbook --check --diff` |

**Until Phase 3, Jenkins runs locally** (`dev/jenkins/`, port 8180, how to use it: `dev/README.md`). It polls the commits of the local project folder and runs only the first stage: backend tests, frontend tests and build.

### 10.2 The main Jenkinsfile (sketch)

```groovy
pipeline {
  agent none                                   // each stage picks its own agent; nothing idles during approval
  options { timestamps(); disableConcurrentBuilds(); buildDiscarder(logRotator(numToKeepStr: '30')) }
  stages {
    stage('Build, test, scan') {
      agent { label 'docker' }                 // Docker for Testcontainers and Jib
      steps {
        script { env.TAG = "git-${env.GIT_COMMIT.take(12)}" }
        sh './mvnw -B -ntp verify'             // unit + Testcontainers integration + contract tests
        sh 'npm --prefix frontend ci && npm --prefix frontend test && npm --prefix frontend run build'
        sh 'gitleaks git --no-banner --redact'
        sh 'trivy fs --exit-code 1 --severity CRITICAL --ignore-unfixed .'
      }
      post { always { junit '**/target/*-reports/*.xml' } }
    }
    stage('Publish') {
      when { branch 'main' }
      agent { label 'docker' }
      steps {
        sh './mvnw -B -ntp -DskipTests package jib:build -Dimage.tag=$TAG'
        sh './scripts/publish-daemons.sh $TAG && ./scripts/publish-frontend.sh $TAG'
      }
    }
    stage('Deploy staging') {
      when { branch 'main' }
      agent { label 'docker' }
      steps { sh './scripts/deploy.sh staging $TAG' }           // Ansible over SSM
    }
    stage('E2E and escape suite') {
      when { branch 'main' }
      agent { label 'docker' }
      steps { sh 'npm --prefix e2e ci && npx --prefix e2e playwright test && ./scripts/escape-suite.sh staging' }
    }
    stage('Approve production') {
      when { branch 'main' }
      steps { timeout(time: 1, unit: 'DAYS') { input message: "Deploy ${env.TAG} to production?" } }
    }
    stage('Deploy production') {
      when { branch 'main' }
      agent { label 'docker' }
      steps { sh './scripts/deploy.sh prod $TAG && ./scripts/smoke.sh prod' }
    }
  }
}
```

The top-level `agent none` matters: with a pipeline-wide agent, the approval stage would hold an executor, and its workspace, for up to a day.

- **Change detection:** build only the modules affected by a change (`git diff --name-only origin/main...HEAD`), plus the shared `platform/` modules' dependents (`-pl <modules> -amd`).
- **Credentials:** none in Jenkins for AWS. Agents use their instance role (ECR push, S3 artifacts, SSM). The ECR credential helper handles `jib:build`.
- **Jenkins itself** is reached only through SSM port forwarding, never exposed to the internet.

---

## 11. Zero-downtime deployment and rollback

### 11.1 Rolling deploy of one Spring service (Ansible `serial: 1`)

```mermaid
sequenceDiagram
    participant A as Ansible
    participant H as app host N
    participant E as Eureka
    participant LB as ALB (only for gateway, identity, stream, preview)
    A->>H: POST /actuator/serviceregistry {status: OUT_OF_SERVICE}
    A->>LB: deregister target (deregistration delay 30 s)
    A->>A: wait 35 s (client caches expire, in-flight requests finish)
    A->>H: docker compose pull + up -d service (SIGTERM, graceful shutdown up to 30 s)
    A->>H: poll /actuator/health/readiness until UP
    H->>E: registers again on startup
    A->>LB: register target
    A->>A: next host
```

Why the extra steps? Eureka clients cache the registry for up to about 30 seconds. If you only stop the container, callers keep sending requests to a dead instance for that long. Marking it `OUT_OF_SERVICE` first lets every caller notice and move away before it stops.

Common settings for every service:

```yaml
server:
  shutdown: graceful
spring:
  lifecycle:
    timeout-per-shutdown-phase: 30s
  threads:
    virtual:
      enabled: true
management:
  endpoints:
    web:
      exposure:
        include: health,info,prometheus,serviceregistry
  endpoint:
    health:
      probes:
        enabled: true
```

### 11.2 Special cases

| Component | How it deploys without downtime |
|---|---|
| Database schema | Flyway runs on the first new instance. Every migration is backward compatible (expand and contract, [05 §14](05_data_and_apis.md)). Long data migrations run as separate jobs |
| `stream-gateway` | sends a `server.restarting` frame, waits 10 s, closes. Browsers reconnect to another instance; tmux keeps terminals alive |
| Node agents | restart one host at a time; containers survive (`live-restore`, labels); terminals reconnect in seconds |
| Grader workers | stop taking jobs, finish the current ones (or `release()` them), restart |
| Kafka consumers | graceful close leaves the group; the cooperative rebalance moves partitions |
| Frontend | upload new hashed assets first (keep old ones), then `index.html`. The SPA notices a new `/version.json` and offers a reload, never during a timed session |
| Risky features | behind configuration flags (for example `rj.features.ai-assistant=false`), changed through Config Server |

### 11.3 Rollback

Revert the release manifest commit and redeploy the previous SHA; it takes about 10 minutes for all services. This is safe because migrations never break the previous version. If a migration *must* be destructive, it ships alone, after the code that no longer needs the old shape has been live for a while.

---

## 12. Configuration and secrets in practice

| Kind | Where | Example |
|---|---|---|
| Defaults | inside the JAR: `application.yml` | timeouts, pool sizes |
| Environment config (no secrets) | Config Server, backed by the Git repository `devassess-config`: `application.yml`, `<service>.yml`, `<service>-prod.yml` | feature flags, URLs, limits |
| Secrets | AWS Secrets Manager under `/rj/<env>/<service>` | database password, client secret |
| Per-host values | environment variables from Ansible | image tags, host IP |

```yaml
# application.yml inside each service
spring:
  application:
    name: submission-service
---
# only on AWS: Config Server, secrets and Eureka
spring:
  config:
    activate:
      on-profile: staging | prod
    import:
      - "configserver:http://config.internal.devassess.example:8888"
      - "aws-secretsmanager:/rj/${RJ_ENV}/submission-service"
eureka:
  client:
    service-url:
      defaultZone: http://eureka-a.internal.devassess.example:8761/eureka/,http://eureka-b.internal.devassess.example:8761/eureka/
```

Both imports are mandatory on purpose: a service that cannot read its configuration or secrets should fail at startup, not run with defaults. Traffic between services inside the VPC is plain HTTP in v1, protected by security groups and tokens ([06 §3.4](06_security.md)). The `aws-secretsmanager:` import comes from Spring Cloud AWS (`spring-cloud-aws-starter-secrets-manager`); use its latest stable release that supports Spring Boot 4.2, not a milestone.

---

## 13. Local development on Windows

Your laptop (15 GB RAM, 8 cores, Windows 11) has **no WSL and no Docker yet**. Steps:

### 13.1 Install WSL2 and Docker

In PowerShell (as administrator):

```powershell
wsl --install -d Ubuntu-24.04
# reboot when asked, then create your Linux user
wsl --status
wsl -l -v
```

Limit WSL's memory so Windows stays responsive. Create `C:\Users\<you>\.wslconfig`:

```ini
[wsl2]
memory=10GB
processors=8
swap=4GB
```

Then run `wsl --shutdown` and open Ubuntu again.

Inside Ubuntu, install Docker Engine from Docker's own apt repository:

```bash
sudo apt-get update && sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker "$USER"      # then close and reopen the terminal
docker run --rm hello-world
```

Docker Desktop also works and is free for personal use; check its license terms if that changes. Docker Engine inside WSL keeps everything Linux-native and lets you try gVisor.

**Optional, gVisor in WSL2:** follow the [gVisor install guide](https://gvisor.dev/docs/user_guide/install), then run `sudo runsc install`, `sudo systemctl restart docker` and `docker run --rm --runtime=runsc hello-world`. If it does not work under WSL2, use `devassess.agent.runtime=runc` locally ([03 §18](03_sandbox_runtime.md)).

### 13.2 Tools and repository location

- JDK 25 and Node 26 LTS **inside Ubuntu**. Maven comes through the wrapper (`./mvnw`).
- Clone into the Linux file system (`~/code/DevAssess`), **not** `/mnt/c/...`. Builds and Docker bind mounts on `/mnt/c` are several times slower.
- Editor: VS Code with the WSL extension (`code .` from Ubuntu), or IntelliJ IDEA with WSL support.

### 13.3 Local infrastructure (`dev/compose.yml`)

The file in the repository is the source of truth; it also has health checks. This is the outline. Passwords come from `dev/.env` (ignored by Git, template in `dev/.env.example`), and ports are open only on `127.0.0.1`. PostgreSQL, MongoDB and RustFS keep their data in named volumes. How to use it: `dev/README.md`.

```yaml
name: devassess-dev
services:
  postgres:
    image: postgres:18.7
    environment:
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}            # from dev/.env
      SERVICE_DB_PASSWORD: ${SERVICE_DB_PASSWORD}        # used by postgres-init
    ports: ["127.0.0.1:5432:5432"]
    volumes:
      - pg:/var/lib/postgresql                       # PostgreSQL 18 images use this mount point
      - ./postgres-init:/docker-entrypoint-initdb.d   # creates one database + user per service
  valkey:
    image: valkey/valkey:9.2.2
    ports: ["127.0.0.1:6379:6379"]
  kafka:
    image: apache/kafka:4.4.0
    ports: ["127.0.0.1:9092:9092"]
    environment:
      KAFKA_NODE_ID: 1
      KAFKA_PROCESS_ROLES: broker,controller
      KAFKA_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://localhost:9092
      KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
      KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
      KAFKA_CONTROLLER_QUORUM_VOTERS: 1@localhost:9093
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
      KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
      KAFKA_SHARE_COORDINATOR_STATE_TOPIC_REPLICATION_FACTOR: 1   # share groups on a single broker
      KAFKA_SHARE_COORDINATOR_STATE_TOPIC_MIN_ISR: 1
  mongo:
    image: mongo:8.2.12
    ports: ["127.0.0.1:27017:27017"]
    volumes: ["mongo:/data/db"]
  s3:
    image: rustfs/rustfs:1.0.7           # S3-compatible
    environment:
      RUSTFS_ACCESS_KEY: ${S3_ACCESS_KEY}
      RUSTFS_SECRET_KEY: ${S3_SECRET_KEY}
    volumes: ["s3:/data"]
    ports: ["127.0.0.1:9300:9000", "127.0.0.1:9301:9001"]    # moved off 9000/9001, which identity-service uses
  mailpit:
    image: axllent/mailpit:v1.35.1        # catches all email; web UI on :8025
    ports: ["127.0.0.1:1025:1025", "127.0.0.1:8025:8025"]
volumes:
  pg: {}
  mongo: {}
  s3: {}
```

**Why RustFS and not MinIO or LocalStack?** MinIO stopped publishing free community Docker images in October 2025. LocalStack's image has required an auth token since March 2026. The code talks to S3 only through the AWS SDK with an endpoint override and path-style access, so any S3-compatible server works. Integration tests use **S3Mock** (`com.adobe.testing:s3mock-testcontainers` 5.2) instead ([ADR-022](10_decisions.md)).

### 13.4 Running services locally without Eureka and Config Server

`dev/services.sh` starts the services. The default `dev` profile uses Eureka and the Config Server on localhost; the Config Server reads the folder `dev/config-repo/`. `PROFILE=local` uses the lighter setup below. `dev/services.sh start second-node` adds a second node agent, to try the loss of a host on one computer.

A `local` profile replaces discovery with static instances, so `lb://` URIs and HTTP service groups still work:

```yaml
# application-local.yml
spring:
  cloud:
    config:
      enabled: false                           # no Config Server locally
      import-check:
        enabled: false                         # otherwise startup fails: "no spring.config.import defined"
    discovery:
      client:
        simple:
          instances:
            assessment-service:
              - uri: http://localhost:8082
            workspace-service:
              - uri: http://localhost:8083
eureka:
  client:
    enabled: false
```

**Memory budget** (WSL limited to 10 GB):

| Item | RAM |
|---|---|
| Infrastructure containers (PostgreSQL, Valkey, Kafka, MongoDB, S3, Mailpit) | ≈ 2.5 GB |
| 12 Java programs with `-Xmx256m` (10 with `PROFILE=local`) | ≈ 3.3 GB |
| 1 Java sandbox, at most | 2 GB |
| 1 grading job, at most ([ADR-029](10_decisions.md)) | 2 GB |
| **Total** | ≈ 9.8 GB, if everything is busy at the same time |

Run only the services you are working on; the rest can stay off.

---

## 14. Version 2: moving to Kubernetes (EKS)

Move when you manage more than about 10 app hosts, when you need faster autoscaling, or when you want to learn Kubernetes. The service code barely changes.

| v1 (EC2 + Compose) | v2 (EKS) |
|---|---|
| Eureka | Kubernetes Services and DNS |
| Config Server | ConfigMaps + External Secrets Operator (reads Secrets Manager) |
| Ansible deploys, release manifest | Helm charts + Argo CD (GitOps) |
| Auto Scaling groups | Karpenter node pools: `app`, `sandbox`, `grader-spot` |
| gVisor through Docker | gVisor through containerd and a `RuntimeClass` (`runtimeClassName: gvisor`) |
| node agent creates containers | a Kubernetes `SandboxProvider` creates pods; the agent becomes a DaemonSet for file I/O and autosave |
| ALBs from Terraform | AWS Load Balancer Controller (Ingress or Gateway API) |
| Prometheus on EC2 | kube-prometheus-stack, or Amazon Managed Service for Prometheus |
| plain HTTP between services inside the VPC | mTLS between all pods through a service mesh (for example Linkerd or Istio ambient mode) |

What stays the same: service code, APIs, events, Kafka, RDS, S3, the `SandboxProvider` interface and every security rule. The EKS control plane costs about US$73 per month.
