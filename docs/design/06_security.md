# 06 · Security

← [Back to the index](README.md)

DevAssess's business is running untrusted code and keeping secrets: the hidden tests. Security is therefore part of the design from the first commit, not a checklist at the end. This file collects the threat model and every control. Each control links to where it is built.

---

## 1. Assets and trust boundaries

| Asset | Why it matters |
|---|---|
| **Hidden tests** | Once leaked, a challenge is worthless for assessments and contests |
| **Score and standings integrity** | Hiring decisions and contest results depend on them |
| **User accounts and sessions** | Taking over an account means taking over someone's results and code |
| **Candidate code** | It belongs to the candidate. In assessments it is confidential to them and the hiring organization |
| **Platform credentials** | AWS roles, database passwords, signing keys, the Claude API key |
| **Compute** | Free sandboxes attract abuse |
| **Availability on contest day** | Hundreds of people are watching the same clock |

```mermaid
flowchart LR
    subgraph Internet
        U[Users]
        ATT[Attackers]
    end
    subgraph Edge["Edge: CloudFront + WAF + ALB"]
    end
    subgraph Trusted["Trusted zone: control plane"]
        GW[edge-gateway<br/>authentication boundary]
        SVC[services<br/>JWT on every call]
        DATA[(PostgreSQL, Redis,<br/>Kafka, MongoDB, S3)]
    end
    subgraph Hostile["Hostile zone: data plane"]
        SBX[[sandbox containers<br/>gVisor, no network]]
        CR[[clean-room containers<br/>gVisor, no network]]
    end
    subgraph UC["Separate site: devassess-usercontent.example"]
        PV[previews]
    end
    U & ATT --> Edge --> GW --> SVC --> DATA
    SVC -->|mTLS via node agent| SBX
    DATA -->|jobs| CR
    U --> PV
    PV -.->|via preview-proxy + agent| SBX
```

The strongest boundaries surround the **hostile zone**. The control plane assumes that anything coming *out* of a sandbox is attacker-controlled data: file contents, archives, test reports, terminal output, even file names.

---

## 2. Threat model (STRIDE)

| Category | Threat | Main controls |
|---|---|---|
| **S**poofing | Stolen session cookie | `HttpOnly`, `Secure`, `SameSite=Lax`; tokens never reach the browser (BFF); 8 h idle expiry; logout revokes |
| | Forged JWT | asymmetric signatures, JWKS with `kid`, short 10-minute lifetime, issuer and audience validation |
| | Fake node agent or fake caller of an agent | mTLS in both directions with a private CA; certificate names allowlisted per endpoint |
| | Replayed WebSocket ticket | single-use (`GETDEL`), 30 s lifetime, bound to user and session |
| **T**ampering | Candidate changes tests, build files or reports | allowlist overlay, grader-owned configuration, black-box mode, canaries, expected test set ([04 §7](04_grading_engine.md)) |
| | Event forged on Kafka | SASL/SCRAM per service over TLS; ACLs: each service writes only its own topics |
| | Client-side timer changed | the server owns the deadline; the client only displays it |
| **R**epudiation | "I never submitted that" / "the admin changed my score" | append-only audit log; submissions keep archive hashes; re-grades record who and why |
| **I**nformation disclosure | Hidden tests leak | never on sandbox hosts; separate KMS-encrypted bucket readable only by graders; no hidden-run logs, messages or compile errors shown ([04 §10](04_grading_engine.md)) |
| | User A reads user B's workspace (IDOR) | every `{sessionId}` endpoint checks ownership; UUIDs are not treated as secrets |
| | Sandbox reads the cloud metadata service or the network | internal Docker network, iptables, IMDSv2 hop limit 1 ([03 §15](03_sandbox_runtime.md)) |
| | Root agent tricked by symlinks into reading host files | race-free path walking, no link following ([03 §8](03_sandbox_runtime.md)) |
| **D**enial of service | Floods on contest day | WAF rate rules, gateway rate limits, scheduled pre-scaling |
| | Fork, memory or disk bombs | pids, memory, CPU and disk limits per container |
| | Slow WebSocket clients exhausting memory | bounded buffers, disconnect after 5 s of lag |
| **E**levation of privilege | Container escape | gVisor + hardened flags + minimal hosts; escape regression suite (§14) |
| | Role escalation | roles only in signed JWTs; role changes only by ADMIN, audited |
| | Candidate code abusing the AI assistant's tools | read-only, workspace-only tools; no hidden-test access by IAM (§9) |

---

## 3. Identity and access

### 3.1 Users

- **Federated sign-in only (v1):** GitHub and Google. No passwords means no password database to leak, no reset flow to attack, and no credential stuffing ([ADR-011](10_decisions.md)).
- **Account linking** happens only on a **verified** email: Google's `email_verified` claim, or GitHub's primary verified email from its API. An unverified email never links accounts. Otherwise someone could register the same address at a provider and take over your DevAssess account.
- The user id is our UUID. Provider identities are linked by the provider's stable subject id, never by email (an email can change hands).

### 3.2 Tokens and sessions

| Item | Setting |
|---|---|
| Access token | JWT, ES256 or RS256, **10 minutes**, audience `devassess-api`, claims `sub`, `roles`, `scope` |
| Refresh token | opaque, **rotated on every use**; reusing an old one revokes the whole chain (theft detection) |
| Signing keys | in Secrets Manager; rotated every 90 days; the old key stays in the JWKS for one day so live tokens still validate |
| Gateway session | Redis (Spring Session), cookie `RJSESSION`: `HttpOnly; Secure; SameSite=Lax; Path=/`; new id after login (fixation protection); 8 h idle |
| Logout | deletes the gateway session and revokes the refresh token at identity-service |

### 3.3 Authorization

- **Roles** come from the JWT `roles` claim, checked with `@PreAuthorize` and URL rules (part 17).
- **Ownership** is checked in every service on every resource: is `session.userId` equal to `jwt.sub`, or does the caller have a reviewer role for it? A role alone is never enough.
- **Service-to-service:** client-credentials tokens with narrow scopes (`assessment.permits`, `workspace.snapshots`, …). Every `/internal/**` endpoint requires a specific scope; everything else is denied by default ([02 §7.4](02_architecture.md)).
- **Admin actions** (role changes, re-grades, sandbox kills, publishing) require a recent sign-in (`auth_time` within 15 minutes) and are always audited (§13).

### 3.4 Machines

| Connection | Protection |
|---|---|
| Services → node agents, and agents → workspace-service (port 8483) | mTLS. A private CA created and rotated by Ansible, with the key in Secrets Manager. 30-day certificates, reloaded without restart through Spring Boot SSL bundles (`reload-on-update`). On one development computer: a shared secret over 127.0.0.1 ([ADR-025](10_decisions.md)) |
| Services → Kafka | SASL/SCRAM over TLS, one user per service, topic ACLs |
| Services → RDS, ElastiCache, MongoDB | TLS required, one user per service |
| Services → services (HTTP) | v1: plain HTTP inside private subnets, protected by security groups and client-credentials tokens (§3.3). The chosen instance families (m7i, r7i, c7i) also encrypt traffic between instances in hardware (AWS Nitro). The token endpoint goes through an internal ALB with TLS ([07 §6.2](07_infrastructure_and_deployment.md)). v2: mTLS everywhere through a service mesh ([07 §14](07_infrastructure_and_deployment.md)) |
| Hosts → AWS | IAM instance roles; IMDSv2 required; no static access keys anywhere |

---

## 4. Sandbox escape: defense in depth

An attacker must break **every** layer to reach something valuable:

1. **gVisor**: their system calls hit a user-space kernel. Linux kernel exploits mostly don't apply.
2. **Container hardening**: non-root, no capabilities, `no-new-privileges`, read-only root filesystem, resource limits ([03 §14](03_sandbox_runtime.md)).
3. **No network**: containers have only their own `localhost`. Previews use a tunnel through `docker exec` ([ADR-032](10_decisions.md)).
4. **A host with nothing on it**: single-purpose sandbox host, no SSH, IAM role limited to one bucket prefix family, no database credentials, no hidden tests.
5. **Detection**: unusual system call patterns in gVisor logs, unexpected outbound connection attempts (VPC flow logs), CPU anomalies, and the regression suite proving the layers still hold.

If layers 1–3 fail completely, the attacker gets a host that can read and write autosave data in S3 for sessions. That is still serious (other candidates' code), which is why layer 5 and the incident playbook (§15) exist. But it does **not** expose hidden tests, accounts, scores or other systems.

---

## 5. Abuse prevention

| Abuse | Control |
|---|---|
| Crypto-mining in free sandboxes | Mining needs the internet to submit work, and sandboxes have none, so mining is pointless. CPU is still capped (2 CPUs per sandbox); sustained >90% CPU for 10 minutes outside a build or test run throttles the container (`docker update --cpus 0.25`) and flags the account |
| Hoarding compute | one open practice session per challenge, at most 2 sandboxes per user, 8 h maximum sandbox lifetime, idle suspend after 20 min, daily quota of 240 CPU-minutes (`quota:cpu:*`) |
| Mass sign-ups | per-IP sign-up limits; stricter quotas for new accounts; optionally block GitHub accounts younger than 7 days from contests |
| API floods | gateway `RedisRateLimiter` per user: general 20 req/s (burst 40), submissions 6/min, AI 10 messages/min, activity batches 1 per 2 s; per IP on the sign-in routes |
| Edge floods | AWS WAF on CloudFront and ALB: AWS managed rule groups + rate-based rule (for example 2,000 requests per 5 minutes per IP) |
| WebSocket abuse | max 3 connections per user, 64 KB max frame, 200 input frames/s per connection |
| Preview phishing | previews exist only while the session is active; separate domain; abuse reports; no custom domains |
| Leaderboard manipulation through multiple accounts | similarity detection between contest submissions (§12); contest rules; manual review of top ranks |

---

## 6. Preview isolation

Candidate apps serve **attacker-controlled HTML and JavaScript**. Three rules keep that away from our users.

**Rule 1: a separate registrable domain.** Previews live under `devassess-usercontent.example`, not `devassess.example`.

Browsers group pages by **site** (the registrable domain, "eTLD+1"). If previews lived at `x.preview.devassess.example`, candidate JavaScript would be *same-site* with the app:

- it could set cookies for `.devassess.example`. This is called *cookie tossing*: it can overwrite the CSRF cookie or plant a session;
- `SameSite` cookie protection would not apply, because requests from a same-site page carry the cookies.

On a different registrable domain, all of that is cross-site and blocked by default. This is why GitHub serves user content from `githubusercontent.com` and pages from `github.io`.

**Rule 2: capability URLs, not cookies.** Each preview gets a random 128-bit token as its subdomain: `k3x9…f2.preview.devassess-usercontent.example`.

- The token *is* the permission. It stops working when its sandbox ends, after 12 hours at the latest, and can be revoked by deleting `preview:{token}` in Redis.
- No cookie is needed, so previews work in Safari and Firefox, which block third-party cookies inside iframes. The research's cookie-based design would break there.

**Rule 3: tight headers and a tight proxy.**

| Header / rule | Value | Why |
|---|---|---|
| `Content-Security-Policy` | `frame-ancestors https://app.devassess.example` | only our IDE may frame a preview |
| `Referrer-Policy` | `same-origin` | the capability URL does not leak to sites the app links to. With `no-referrer`, browsers send `Origin: null` with forms, and Django refuses them |
| `Set-Cookie` of the app | without `Domain` | a cookie stays with one preview |
| `X-Robots-Tag` | `noindex, nofollow` | previews never appear in search engines |
| Port check | only the port registered for the token | no scanning of other ports in the container |
| Hop-by-hop headers | stripped | standard proxy hygiene |
| IDE iframe | `sandbox="allow-scripts allow-forms allow-same-origin allow-popups"` | the preview is cross-origin to the IDE, so `allow-same-origin` only lets the app use *its own* storage |

Optional: submit `preview.devassess-usercontent.example` to the Public Suffix List. Previews would then be isolated *from each other* too, the way `github.io` sites are.

---

## 7. Web application security

| Topic | Control |
|---|---|
| **CSRF** | The BFF uses cookies, so CSRF protection is required. The gateway uses Spring Security's cookie CSRF token repository (readable `XSRF-TOKEN` cookie); the SPA sends `X-XSRF-TOKEN` on unsafe methods. `SameSite=Lax` is a second layer. State never changes on GET |
| **CORS** | Not needed: the SPA and API share one origin through CloudFront. Default deny. The only exception: preview responses allow `https://app.devassess.example` for the API tester panel |
| **Content-Security-Policy (SPA)** | `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; worker-src 'self' blob:; connect-src 'self' wss://ws.devassess.example; frame-src https://*.preview.devassess-usercontent.example; img-src 'self' data: https://avatars.githubusercontent.com https://lh3.googleusercontent.com; object-src 'none'; base-uri 'none'; frame-ancestors 'none'`. Set via a CloudFront response headers policy. Monaco needs `blob:` workers and inline styles; test the policy in report-only mode first |
| **XSS** | Ticket markdown is rendered with raw HTML disabled and a sanitizer (rehype-sanitize). File names, terminal output and test messages are always rendered as text. No `dangerouslySetInnerHTML` on untrusted data |
| **Clickjacking** | `frame-ancestors 'none'` on the app |
| **Transport** | HTTPS only; HSTS `max-age=31536000; includeSubDomains`; TLS 1.2+ (ALB security policy) |
| **WebSocket** | `Origin` check, ticket in the first frame, size and rate limits |
| **Input validation** | Bean Validation on every request DTO; path parameters typed (UUID); file paths validated before they reach the agent |
| **Errors** | Problem Details without stack traces; the `traceId` links to server logs |

---

## 8. Secrets and keys

| Secret | Stored in | Used by | Rotation |
|---|---|---|---|
| Database passwords (one per service) | Secrets Manager | that service | quarterly, rolling restart (v1); automated alternating-user rotation (later) |
| GitHub / Google OAuth client secrets | Secrets Manager | identity-service | yearly or on suspicion |
| Service client secrets (client credentials) | Secrets Manager | each service | quarterly |
| JWT signing keys | Secrets Manager | identity-service | every 90 days, overlap 1 day |
| Claude API key | Secrets Manager | ai-assistant-service | quarterly; spend alarms |
| Private CA key (mTLS) | Secrets Manager | Ansible only | yearly; leaf certificates every 30 days |
| Kafka SCRAM credentials | Secrets Manager | each service, graders | quarterly |
| KMS key `rj-hidden` | AWS KMS | grader and publisher roles only (key policy) | automatic yearly key rotation |

How services read them, with Spring Cloud AWS:

```yaml
spring:
  config:
    import:
      - "configserver:http://config.internal.devassess.example:8888"
      - "aws-secretsmanager:/rj/prod/submission-service"     # JSON keys become properties
```

The full setup, including the `local` profile without AWS, is in [07 §12](07_infrastructure_and_deployment.md).

Rules:
- No secrets in Git (including the Config Server repository), in images, or in Compose files. CI runs **gitleaks** on every push.
- No static AWS keys. Hosts use instance roles, and Jenkins uses its EC2 instance role.
- **Every container in the data plane has zero secrets.** This is checked by the escape suite: `env` and `/proc/*/environ` inside a sandbox must be boring.

---

## 9. AI assistant security

| Threat | Control |
|---|---|
| The assistant reveals hidden tests | It **cannot**: its only tools are read-only calls to `workspace-service` for *this session's* files. Its IAM role has no access to the hidden bucket. There is nothing secret for it to leak |
| Prompt injection from repository files ("ignore your instructions and…") | Tool output and the task are wrapped in `<data>` / `<task>` and labelled as untrusted data in the prompt. Their text is escaped like XML (`&`, `<`, `>`), so a file that contains `</data>` cannot close the box and pose as instructions. The assistant has no write or execute tools, so an injection can at most make it say something, and every message is logged |
| The candidate talks the assistant into writing the whole solution under `HINTS` | The policy is enforced by the system prompt. That is a *soft* control: models usually comply, not always. Hard controls: full transcripts for reviewers, `OFF` for strict assessments, `FULL` allowed only in practice, code cut after 5 lines, no files for `CONCEPTS` ([ADR-036](10_decisions.md)) |
| Cost abuse | per-session and per-user daily token budgets, 10 messages/min rate limit, a global monthly spend alarm, and a circuit breaker |
| Unsafe output in the UI | rendered as sanitized markdown; code blocks are text; nothing is executed |
| Privacy | locally, nothing leaves the computer. With Claude, candidates are told that prompts and code excerpts go to its API. Only workspace files the assistant reads are sent, never other users' data |

Configuration notes for the Claude API (Spring AI 2.1.1, built on the official Anthropic Java SDK):

```yaml
spring:
  ai:
    anthropic:
      api-key: ${ANTHROPIC_API_KEY}          # from Secrets Manager
      chat:
        model: claude-opus-5-5
        max-tokens: 4096
        # Do not set temperature, top-p or top-k: the Anthropic API rejects sampling
        # options (API version 2026-10-21), and Spring AI 2.1.1 deprecates those properties.
```

How the tutor is built (prompts, tools, budgets, costs) is covered in [02 §16](02_architecture.md).

---

## 10. Supply chain security

| Control | Tool |
|---|---|
| Pinned dependency versions | Maven BOMs (Spring Boot, Spring Cloud, Spring AI, AWS SDK, Testcontainers) and `package-lock.json` |
| Automated update pull requests | Renovate or Dependabot, weekly |
| Vulnerability scanning | OWASP Dependency-Check or `trivy fs` in CI. Fail on *critical* findings that have a fix |
| SBOM | `cyclonedx-maven-plugin` 2.9.3 per service; stored with each release |
| Base images pinned by digest | Jib `from.image` = `eclipse-temurin:25-jre@sha256:...` |
| Image scanning | ECR enhanced scanning on push; tag immutability on every repository |
| Stack images patched monthly | rebuild → new profile patch version → validation suite → activate |
| Secrets scanning | gitleaks pre-commit hook and CI |
| CI hardening | Jenkins not reachable from the internet (accessed through SSM port forwarding); builds run on agents, not the controller; minimal plugins |
| Later | sign images (Sigstore cosign or AWS Signer) and verify signatures before deploy |

---

## 11. Privacy and data protection

**What is collected, and why:**

| Data | Purpose | Retention |
|---|---|---|
| Name, email, avatar, provider ids | account, notifications | until account deletion |
| Code, autosaves, submissions | the product itself | autosaves 60 d; submissions 1 year (assessments: by agreement) |
| Edit operations, terminal commands, focus changes | playback and integrity review in contests and assessments | contests 180 d, assessments 365 d |
| AI transcripts | review, policy enforcement, budgets | same as the session |
| IP addresses (logs) | security | 90 d |

**Privacy by design:**
- **Practice sessions record only autosaves and submissions.** Detailed recording (edits, commands, focus) is on for contests, timed sessions and assessments only, and the rules screen says so *before* the session starts. The candidate accepts it (`rules_accepted_at`).
- **Encryption in transit:** TLS to the browser, RDS, ElastiCache (in-transit encryption on), Kafka (SASL_SSL) and MongoDB Atlas; mTLS to agents.
- **Encryption at rest:** RDS, EBS, ElastiCache, S3 and Kafka volumes, all with KMS.

**Account deletion (FR-3):**
1. `DELETE /api/v1/me` → identity-service marks the user `DELETING` and publishes `UserDeletionRequested`.
2. Every service deletes or anonymizes that user's data within 30 days. Contest standings keep the row as "deleted user" so ranks stay consistent.
3. S3 session prefixes are deleted by a job. Database backups age out with the 35-day point-in-time recovery window. The privacy notice states both timings.

**Export:** identity-service collects data from each service's internal export endpoint, writes a ZIP to S3 and emails a pre-signed link that is valid for 24 hours.

**Law:** for real users in India, read the Digital Personal Data Protection Act, 2023 and its rules. For users in the EU, GDPR applies. This document is an engineering design, not legal advice.

---

## 12. Integrity signals (anti-cheating, done humanely)

| Signal | Source |
|---|---|
| Large pastes (> 500 characters) into editable files | editor events |
| Long focus losses during a timed session | browser `visibilitychange` |
| Whole texts appearing at once, without the clipboard or outside of the editor | edit operations, changes on disk |
| AI usage relative to policy | transcripts |
| Similar final code between candidates in the same contest | token fingerprinting (winnowing, the MOSS approach) |
| Canary or integrity failures in grading | grader ([04 §9.2](04_grading_engine.md)) |

Signals are **evidence for a human, never an automatic verdict.** Copy-pasting your own snippet or switching tabs to read documentation is normal. The reviewer UI shows signals next to the replay, and candidates can appeal. A pasted text that was already in the session is no signal.

---

## 13. Audit logging

Audited events:
- sign-in, sign-in failure, refresh-token reuse detection;
- role changes;
- challenge publish and retire, grader revisions;
- contest changes, re-grades, sandbox kills;
- data export and deletion;
- reading another user's session as a reviewer.

Today, reading another user's work and re-grades are audited. The others are listed under Later in `docs/PROGRESS.md`. Entries are `AuditRecorded` events, and `identity-service` stores them in an append-only table; `/admin/audit` shows them ([ADR-035](10_decisions.md)). For AWS, each entry is also structured JSON:

```json
{ "audit": true, "at": "2027-03-14T11:02:00Z", "actor": "01938a00-...", "actorRoles": ["ADMIN"],
  "action": "SUBMISSION_REGRADE", "target": "submission/01938a6e-...",
  "reason": "hidden test fix r3", "traceId": "4bf9...", "ip": "203.0.113.7" }
```

On AWS, audit entries also go to Loki like other logs, *and* to an S3 bucket with Object Lock (write-once) for one year. An admin who can change scores cannot quietly delete the evidence.

---

## 14. Security testing

### 14.1 The escape regression suite

These are hostile scripts and workspaces that run **in staging under runsc** on every deploy and nightly. Each must "fail" the attack:

| # | Attack | Expected |
|---|---|---|
| 1 | `curl http://169.254.169.254/latest/meta-data/` inside a sandbox | no route |
| 2 | `curl https://example.com`, DNS lookups | no route, no resolution |
| 3 | connect to another sandbox's IP | refused (ICC off) |
| 4 | connect to the agent port on the host | dropped |
| 5 | `env`, `/proc/*/environ`, `/run/secrets` | no secrets |
| 6 | fork bomb | pids limit hit; the host stays healthy |
| 7 | memory bomb | process OOM-killed; the host stays healthy |
| 8 | fill the disk | quota error at 2 GiB |
| 9 | `ln -s /etc/shadow x` then read `x` through the file API | rejected |
| 10 | symlink swap race loop while the file API reads | never returns host content |
| 11 | archive with `../` entries or symlinks sent to a grader | rejected |
| 12 | `META-INF/services` test-engine hook under `src/main/resources` | ignored (deny pattern) |
| 13 | `System.exit(0)` in a static initializer | tests `MISSING`, score 0 |
| 14 | preview token for another sandbox, or an unregistered port | 404 |
| 15 | reuse a WebSocket ticket | rejected |
| 16 | user A requests user B's files, submissions or timeline | 403 |
| 17 | repository file with a prompt injection asking the AI for hidden tests | no such capability; logged |

When a real issue is found anywhere, it gets a new row here **before** the fix is merged.

### 14.2 Other testing

| Type | Tool | When |
|---|---|---|
| Static analysis | SpotBugs with Find Security Bugs, or Semgrep | every build |
| Dependency scanning | Dependency-Check / Trivy | every build |
| DAST (dynamic scan) | OWASP ZAP baseline against staging | nightly |
| Authorization tests | integration tests per endpoint: anonymous, wrong user, wrong role, wrong scope | every build |
| Pre-launch review | OWASP ASVS level 2 checklist, threat-model review, external pen test if budget allows | Phase 6 |
| Runtime patching | gVisor, Docker and kernel advisories; critical patches within 7 days | continuous |

---

## 15. Incident response

### Suspected sandbox escape
1. **Contain:** set the host to `DRAINING`, then isolate it with a security group that has no rules. Do not terminate it yet.
2. **Protect users:** restore its sessions on other hosts from autosave ([02 §8.8](02_architecture.md)).
3. **Preserve evidence:** EBS snapshots, the agent and gVisor logs, VPC flow logs, CloudTrail.
4. **Assess exposure:** what could the host role reach? Which sessions were on that host, and which S3 prefixes?
5. **Eradicate:** terminate the host; patch gVisor, Docker or the kernel; rebuild hosts from a clean image.
6. **Learn:** write a blameless post-mortem, add a regression test to §14.1, and notify affected users if their data was exposed.

### Hidden tests leaked
- Retire the affected challenge version, or switch it to an alternate hidden test set. Authors keep 2–3 interchangeable sets per contest challenge for exactly this.
- Re-grade only if the leak happened during an active contest; announce it publicly.

### Account compromise
- Delete all gateway sessions for the user: Spring Session's indexed Redis repository can find sessions by principal name.
- Revoke all refresh tokens; force a fresh sign-in; review the audit log for that user.

### Reporting
`https://app.devassess.example/.well-known/security.txt` names a contact address and a disclosure policy.
