# 03 · Sandbox Runtime

← [Back to the index](README.md)

The sandbox runtime is the riskiest part of DevAssess. We run code written by strangers, on our machines, for hours, with a terminal. This file explains how a sandbox is created, used, saved, restored and destroyed, and how each step stays safe.

---

## 1. Goals and threat assumptions

**Goals**
1. A candidate gets a realistic Linux environment: shell, build tools, their app on a port.
2. Start in under 3 seconds when warm, about 25 seconds when cold.
3. Losing a host costs at most 30 seconds of edits.
4. No candidate can reach another candidate's files, the platform's credentials, the internet or our network.

**Assume the worst about the candidate.** Inside the container they have:
- full control of every process running as their user (uid 10001);
- the ability to write any file under `/workspace`, `/tmp` and their home directory;
- the ability to run any binary they can build, including exploits against the Linux kernel.

Every layer below exists because one of these assumptions can turn into an attack.

| Attack | Defense (layer) |
|---|---|
| Kernel exploit to escape the container | **gVisor** (`runsc`): candidate syscalls hit a user-space kernel, not the host kernel |
| Read the cloud metadata service (169.254.169.254) to steal the host's IAM role | No network in the container ([ADR-032](10_decisions.md)), IMDSv2 with hop limit 1 |
| Attack the VPC or download tools | network mode `none`: only the container's own `localhost` |
| Attack other sandboxes on the same host | no shared network; separate host directories; no shared volumes |
| Attack the node agent's API | the agent listens with mTLS; a container has no way to send packets to the host |
| Trick the root-owned agent with symbolic links | race-free path walking with `SecureDirectoryStream`, no symlink following (§8) |
| Fork bomb, memory bomb, disk filling | pids, memory and CPU limits; XFS project quota; tmpfs sizes |
| Crypto-mining | CPU limits, compute quotas, detection of sustained high CPU ([06 §5](06_security.md)) |
| Keep a container alive forever | session-bound lifetime, reconciliation, idle suspend |
| Read hidden tests | they are never on a sandbox host at all; they exist only on grader hosts during grading |

---

## 2. Where the node agent runs: on the host, not in the container

The research put a "runtime agent" *inside* each container. That is unsafe: the candidate has a shell in that container, so they can kill the agent, replace its binary, or read anything it holds.

```mermaid
flowchart TB
    subgraph Host["Sandbox host (EC2, Amazon Linux 2023)"]
        AG["sandbox-node-agent<br/>systemd service, Java 25<br/>mTLS :7070"]
        DK[Docker Engine + runsc]
        FS[("/srv/rj/workspaces<br/>XFS with project quotas")]
        subgraph C1["container sbx-a (gVisor)"]
            P1[bash, tmux, mvn, java app]
        end
        subgraph C2["container sbx-b (gVisor)"]
            P2[...]
        end
        AG -->|docker-java over /var/run/docker.sock| DK
        DK --> C1 & C2
        AG -->|safe file I/O, inotify| FS
        FS -.->|bind mount /workspace| C1
        FS -.->|bind mount /workspace| C2
    end
    WSV[workspace-service] -->|mTLS| AG
    SGW[stream-gateway] -->|mTLS WebSocket| AG
    PPX[preview-proxy] -->|mTLS| AG
    AG -->|IAM role: sandbox-node| S3[(S3: workspaces bucket only)]
```

| Decision | Reason |
|---|---|
| The agent is a **systemd service on the host** | It needs host privileges anyway (Docker socket, `xfs_quota`, `chown`). Hiding it in a container with the Docker socket mounted would be root-equivalent too, so it would add complexity without adding safety |
| Workspaces are **host directories bind-mounted** into containers | The agent reads and writes files without entering the container. Snapshots and autosave are plain file reads. Files survive container restarts |
| Only the agent holds credentials | The host's IAM role can write only to the workspaces bucket. Containers get nothing: no environment secrets, no tokens, no metadata access |
| Commands arrive over mTLS | Only `workspace-service`, `stream-gateway` and `preview-proxy` hold client certificates signed by the platform CA |

Grader hosts follow the same rule: `grader-worker` is a host systemd service ([04 §12](04_grading_engine.md)).

### systemd hardening for the agent

```ini
# /etc/systemd/system/rj-node-agent.service (installed by Ansible)
[Service]
ExecStart=/usr/bin/java -XX:MaxRAMPercentage=5 -jar /opt/rj/node-agent.jar
User=root
NoNewPrivileges=yes
ProtectSystem=strict
ReadWritePaths=/srv/rj /var/lib/rj-agent
ProtectHome=yes
PrivateTmp=yes
Restart=always
RestartSec=2
```

Restarting the agent does **not** kill sandboxes. Containers are owned by Docker, and the agent rebuilds its in-memory view from Docker labels (`rj.sandbox=<id>`) at startup.

---

## 3. The `SandboxProvider` interface

`workspace-service` talks to the runtime through one interface. v1 implements it with Docker + gVisor over the node agent. Later implementations (Kubernetes `RuntimeClass`, Firecracker microVMs, a managed sandbox API) plug in without touching the rest of the system ([ADR-006](10_decisions.md)).

```java
public interface SandboxProvider {

    /** Create (or claim from a warm pool) and hydrate a sandbox. Idempotent by spec.sandboxId(). */
    SandboxHandle create(SandboxSpec spec);

    /** Run a command; output streams to the sink. */
    ExecHandle exec(SandboxHandle sandbox, ExecSpec exec, ExecSink sink);

    /** Freeze, archive /workspace (minus excludes), upload to S3, unfreeze. Idempotent by request id. */
    SnapshotRef snapshot(SandboxHandle sandbox, SnapshotRequest request);

    /** Restore files from a manifest (autosave) or an archive into a fresh sandbox. */
    void restore(SandboxHandle sandbox, RestoreSource source);

    void suspend(SandboxHandle sandbox);
    void destroy(SandboxHandle sandbox);      // idempotent: destroying a missing sandbox succeeds
}

public record SandboxSpec(
        UUID sandboxId, UUID sessionId, String stackProfile,   // e.g. "java-spring-maven@2"
        String imageDigest,                                     // repo@sha256:...
        Resources resources,                                    // cpu, memory, pids, disk
        StarterRef starter) {}                                  // S3 key + sha256 of starter.tar.zst
```

Every method is **idempotent**, because the reconciler (§5) and retries will call them again. "Create sandbox X" when X already exists returns the existing X.

---

## 4. Placement: choosing a host

```mermaid
flowchart LR
    R[create request] --> F{filter nodes}
    F -->|state ACTIVE| F2
    F2{image cached?} -->|prefer yes| F3
    F3{free reservation >= request?} --> S[score: highest reserved ratio below 85%]
    S --> RES["UPDATE nodes SET reserved_mb = reserved_mb + :mb<br/>WHERE id = :id AND reserved_mb + :mb <= capacity_mb"]
    RES -->|1 row| OK[place]
    RES -->|0 rows: someone else won| F
```

- **Bin-packing**: fill hosts up to 85% before using the next. Empty hosts can then be removed, which saves money. Load-spreading would leave every host half-full forever.
- **The reservation is one guarded `UPDATE`**, so two concurrent placements can never overbook a host.
- Reservations come from the stack profile: Java 2.5 GiB, Python/Node 0.75 GiB. The memory **limit** is higher (3 GiB / 1 GiB), a small, deliberate overcommit: not every sandbox peaks at once.
- Heartbeats (every 5 s) also carry the *actual* memory use. If a host's real usage passes 90%, it is marked `FULL` for new placements regardless of its reservations.

---

## 5. Reconciliation: desired state versus reality

Crashes happen between any two steps: the agent created a container, but the response never arrived. The reconciler repairs these gaps. It runs every 30 seconds in `workspace-service`, as a single leader (ShedLock).

| Desired (database) | Actual (agent heartbeat) | Action |
|---|---|---|
| sandbox `READY` on node N | container missing on N | mark `LOST` → continue in a new sandbox (§12) |
| sandbox `DESTROYED` / unknown | container running on N, older than 2 min | destroy (orphan) |
| sandbox `CREATING` for > 3 min | anything | destroy, then retry or mark `FAILED` |
| sandbox `SUSPENDED` | container running | stop and remove |
| node `ACTIVE` | no heartbeat for 30 s | node `DOWN`; all its sandboxes `LOST` |
| node `DOWN` | heartbeats resume | node `ACTIVE`; every container it reports is an orphan → destroyed |
| session ended (event) | sandbox still `READY` | destroy |
| warm pool target 8 | 5 `WARM` sandboxes | create 3 |
| warm sandbox older than 6 h | | destroy and replace (picks up image updates) |

The **2-minute grace** for orphans prevents a race. Without it, the reconciler could destroy a container that a create request is still finishing.

This "compare the database with reality, then converge" loop is the same idea Kubernetes controllers use. Building it yourself is one of the most valuable lessons in this project.

---

## 6. Images and stack profiles

### 6.1 Stack profiles

A **stack profile** is a versioned, curated environment. Challenges choose a profile; they do **not** bring their own image. This is what makes warm pools possible: any warm Java sandbox can serve any Java challenge.

| Profile | Base | Toolchain | Baked dependencies (examples) | Test command (visible) | Reports |
|---|---|---|---|---|---|
| `java-spring-maven@2` | `eclipse-temurin:25-jdk` | Maven 3.9+, tmux, git | Spring Boot 4.2.1 starters (webmvc, data-jpa, validation, test), H2, PostgreSQL driver, Lombok | `mvn -o -q test -Dtest='**/visible/**'` | `target/surefire-reports/TEST-*.xml` |
| `python-django@1` | `python:3.14-slim` | pip, tmux, git | Django 6.1, pytest 9, pytest-django | `pytest -p no:cacheprovider tests/visible --junitxml=.rj/reports/visible.xml` | `.rj/reports/*.xml` |
| `node-express@1` | `node:26-slim` | npm, tmux, git | Express 5.3 | `node --test` with the reporters `spec` (terminal) and `junit` (`.rj/reports/visible.xml`) for `test/visible/**/*.test.js` | `.rj/reports/*.xml` |
| `blackbox-junit@1` | `eclipse-temurin:25-jdk` | JUnit Platform console | Java `HttpClient`, JSON library | used by graders only ([04 §5](04_grading_engine.md)) | `out/junit/*.xml` |

Dependencies are baked in because **sandboxes have no internet**. Per stack:

- **Java:** the Maven repository lives at `/opt/m2/repository`, read-only in the image. Maven uses it as a read-only *tail* repository (Maven 3.9+) and writes only to a small head repository in the tmpfs home directory:

  ```dockerfile
  ENV MAVEN_ARGS="-o -Dmaven.repo.local=/home/runner/.m2/repository -Dmaven.repo.local.tail=/opt/m2/repository"
  ```

- **Node:** packages are installed in `/node_modules` at the image root. Node's module resolution walks up the parent directories from `/workspace` and finds them without symlinks. `/node_modules/.bin` is on `PATH`.
- **Python:** packages are installed into the image's `site-packages`.

The exact commands are in `stacks/<profile>/stack.json`. Node's reports name the class `test` for every test outside a group, so both report readers use the **file name** for Node: `rate-limit.test.js` gives the test id `rate-limit#refuses the sixth request`.

If a challenge needs a library that the profile lacks, either add it to the next profile version (preferred) or, rarely, give the challenge its own image. A challenge-specific image has no warm pool, so it always cold-starts.

### 6.2 Image build and pinning

1. Stack images are built by Jenkins from `stacks/<profile>/Dockerfile` in the monorepo ([09 §2](09_roadmap.md)) and pushed to ECR as `devassess-stacks/<profile>:<version>`.
2. Each challenge version records the image **digest** (`repo@sha256:...`), never a tag. A tag can move; a digest cannot. A session started on Monday runs the same bits on Friday.
3. Images are scanned on push: ECR enhanced scanning (Amazon Inspector) or Trivy in the pipeline. CycloneDX SBOMs are stored with the build.

### 6.3 Pre-pulling

Pulling a 1 GB image takes 30–90 seconds. Nobody should wait for that.

| When | What |
|---|---|
| Host bootstrap (Ansible) | pull every *active* profile image |
| `StackProfilePublished` event | every agent pulls the new digest in the background |
| Contest scheduled | pre-scale hosts 30 min before the start; they pull during bootstrap |
| Later (Phase 6) | bake images into the sandbox host AMI with EC2 Image Builder or Packer, so new hosts are ready in about 2 minutes |

---

## 7. Warm pools

A warm sandbox is a **started, empty container** of a stack profile with an empty workspace directory and a quota. Claiming one only needs the starter files unpacked (100–500 ms).

```mermaid
sequenceDiagram
    participant PM as pool manager (reconciler)
    participant DB as workspace DB
    participant WS as workspace-service
    participant NA as node agent
    PM->>NA: create WARM sandbox (profile java-spring-maven@2)
    NA-->>PM: ready
    PM->>DB: state WARM
    Note over WS: later, a session starts
    WS->>DB: claim the oldest (FOR UPDATE SKIP LOCKED)
    DB-->>WS: sandboxId (no two sessions get the same one)
    WS->>NA: hydrate {starter key, sha256}
    NA-->>WS: READY
```

**Pool size.** For each profile:

```
target = clamp(min, max, ceil(starts_per_minute × refill_minutes × 1.5))
```

Example: 10 Java starts per minute and a 0.5-minute cold start give 10 × 0.5 × 1.5 = 7.5, so 8 warm sandboxes. For contests, a scheduled override sets the target to `registrations × 1.1` from 15 minutes before the start, limited by host capacity.

**Rules:**
- A warm sandbox is used by **one** session and then destroyed. Sandboxes are never reused across users.
- Warm sandboxes count against host capacity. Too large a pool wastes money; the formula above keeps it proportional to demand.
- Pools are per **stack profile**, never per challenge. Per-challenge pools would multiply (challenges × stacks) and mostly sit idle.
- If no warm sandbox is free, the request falls back to a cold start. Slower, but it still works.
- If a session waits for memory, warm sandboxes of other profiles give way.
- The pool lives in PostgreSQL, not in Redis ([ADR-033](10_decisions.md)). Until Phase 5, an administrator sets the target by hand on the operations page. The default is 0, because the laptop has room for only one sandbox.

---

## 8. Workspace files and path safety

### 8.1 Layout on the host

```
/srv/rj/                         XFS volume, mounted with prjquota
└── workspaces/
    └── <sandboxId>/            project quota: 2 GiB hard; owner 10001:10001
        ├── src/...
        ├── pom.xml
        └── .rj/
            └── reports/        visible-test reports (excluded from snapshots)
```

Each workspace directory gets its own XFS *project* id and quota. This is the only reliable way to cap disk usage of a bind-mounted directory:

```bash
xfs_quota -x -c "project -s -p /srv/rj/workspaces/$ID $PROJID" /srv/rj
xfs_quota -x -c "limit -p bhard=2g $PROJID" /srv/rj
```

### 8.2 The symbolic-link trap (important)

The agent runs as **root on the host**, and the candidate controls the workspace contents. Suppose the candidate runs:

```bash
ln -s /etc/shadow /workspace/notes.txt
```

Then they open `notes.txt` in the editor. If the agent naively opens `/srv/rj/workspaces/<id>/notes.txt`, the kernel follows the link **on the host**, and the agent returns the host's `/etc/shadow`. The same trick works for writes, and for directories: `ln -s /root /workspace/src`.

A `startsWith(root)` check does not help, because the check and the open are two separate steps. The candidate can swap a directory for a symlink in between (a TOCTOU race: time-of-check to time-of-use).

**Fix:** walk the path one component at a time, relative to directories that are *already open*, and never follow links. Java has the right tool built in: `SecureDirectoryStream`, which uses `openat`-style calls on Linux.

```java
/** Opens a workspace file without ever following a symbolic link, race-free. */
static SeekableByteChannel openInside(Path workspaceRoot, String relativePath,
                                      Set<? extends OpenOption> options) throws IOException {
    List<String> parts = validatedParts(relativePath);       // rejects "", ".", "..", NUL, absolute paths
    var dir = (SecureDirectoryStream<Path>) Files.newDirectoryStream(workspaceRoot);
    try {
        for (String name : parts.subList(0, parts.size() - 1)) {
            var next = dir.newDirectoryStream(Path.of(name), LinkOption.NOFOLLOW_LINKS);
            dir.close();
            dir = next;                                       // descend through an open directory
        }
        var opts = new HashSet<OpenOption>(options);
        opts.add(LinkOption.NOFOLLOW_LINKS);                  // O_NOFOLLOW on the final component
        return dir.newByteChannel(Path.of(parts.getLast()), opts);
    } finally {
        dir.close();
    }
}
```

More rules:
- `SecureDirectoryStream` cannot create directories. So the agent prepares a new folder or file in a private `incoming/` directory that no container can see, then moves it into the open parent directory in one atomic step.
- New files are created by root, so the agent immediately sets their owner to `10001:10001` through the same secure stream (`getFileAttributeView(..., NOFOLLOW_LINKS)`).
- Directory listings use `Files.walk` without `FOLLOW_LINKS`. Symlinks are shown as links and never followed.
- Archives (snapshots) contain **only regular files and directories**. Symlinks, devices, FIFOs and sockets are skipped and listed in the manifest.
- The escape regression suite ([06 §14](06_security.md)) tries each of these tricks on every build.

### 8.3 File limits

| Limit | Value | Why |
|---|---|---|
| Disk per workspace | 2 GiB (includes `target/`, `node_modules` caches) | XFS quota; protects the host |
| Saved source size | 50 MB (excluding build outputs) | snapshot and grading speed |
| Number of saved files | 5,000 | same |
| Largest single file through the editor | 5 MB | the browser editor's comfort zone |

Excluded from autosave and submissions: `target/`, `build/`, `node_modules/`, `__pycache__/`, `.venv/`, `.rj/`, `*.class`, `*.log`.

### 8.4 Change notifications

The agent registers a Java `WatchService` (inotify on Linux) for each directory of an active workspace, except excluded ones. Changes are debounced for 200 ms and sent as `files.changed` frames. That is how the file tree updates when the candidate runs `git checkout` in the terminal. The host sysctl `fs.inotify.max_user_watches` is raised to 1,048,576 by Ansible.

The inotify events are only a signal. After each one the agent compares a fresh file tree with the last one and reports the difference, so a lost event cannot hide a change. The same comparison with the starter files gives the badges: the agent keeps the hashes of the unpacked starter next to the workspace.

---

## 9. Terminals

```mermaid
sequenceDiagram
    participant B as Browser (xterm.js)
    participant SG as stream-gateway
    participant NA as node agent
    participant C as container (tmux)
    B->>SG: term.open {termId 1, cols, rows}
    SG->>NA: term.open
    NA->>C: exec as 10001: tmux new-session -A -s t1 (TTY)
    loop interactive
        B->>SG: term.in (binary)
        SG->>NA: term.in
        NA->>C: stdin
        C-->>NA: stdout bytes
        NA-->>SG: term.out (coalesced every 16 ms)
        SG-->>B: term.out
    end
    B->>SG: term.resize {cols, rows}
    SG->>NA: resize
    NA->>C: resizeExecCmd(execId).withSize(rows, cols)
```

```java
ExecCreateCmdResponse exec = docker.execCreateCmd(containerId)
        .withUser("10001:10001")
        .withTty(true).withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
        .withEnv(List.of("TERM=xterm-256color", "HOME=/home/runner"))
        .withCmd("tmux", "new-session", "-A", "-s", "t" + termId)
        .exec();

docker.execStartCmd(exec.getId())
        .withTty(true)
        .withStdIn(fromBrowser)                               // PipedInputStream fed by the WebSocket
        .exec(new ResultCallback.Adapter<Frame>() {
            @Override public void onNext(Frame frame) {
                outputBuffer.offer(frame.getPayload());       // coalesced and sent every 16 ms
            }
        });
```

- **tmux** gives persistence: closing the browser leaves processes running, and reconnecting attaches to the same session with scrollback. Each terminal tab is its own tmux session (`t1`, `t2`, …), with at most 4 per sandbox.
- **Flow control:** the agent caps output at about 1 MB/s per terminal. A slow client that falls more than 5 seconds behind is disconnected. It reconnects, and tmux redraws the screen, so nothing is corrupted. Dropping random bytes instead would break terminal escape sequences.
- **Recording** (Phase 5, with `activity-service`): for the timeline, `stream-gateway` records *input lines* (commands), not every keystroke or output byte. Candidates are told what is recorded before they start ([06 §11](06_security.md)).

---

## 10. Visible tests in the sandbox

- The agent runs the profile's visible-test command in a **separate exec**, not in the candidate's terminal. Output streams as `test.output` frames.
- Reports are written to `/workspace/.rj/reports/` (Python, Node) or `target/surefire-reports/` (Java). The agent parses the JUnit XML into a structured result.
- Limits: 5 minutes wall clock and one run at a time per sandbox. A new run cancels the old one.
- A connection that opens during or after a run gets the output and the result so far, so a page reload loses nothing.
- The command comes from the stack profile (`visible_test_command`), never from the browser.
- These results are informational. A candidate can tamper with them; it only affects their own feedback. Scores come from the clean room only ([04](04_grading_engine.md)).

---

## 11. Live preview forwarding

The candidate's app listens inside the container (for example `localhost:8080`). The container has no network at all ([ADR-032](10_decisions.md)), so nothing can reach that address from outside. The path is:

```
browser ──HTTPS──► ALB ──► preview-proxy ──mTLS──► node agent ──docker exec──► localhost:8080
      https://k3x9…f2.preview.devassess-usercontent.example/api/accounts
```

1. The IDE asks `workspace-service` for a preview on port 8080, which returns a URL with a 128-bit random token as the subdomain. Redis key: `preview:{token} → {sandboxId, port, userId}`; the TTL is 12 hours, and the token is useless as soon as the sandbox is gone, because its route is deleted.
2. `preview-proxy` resolves the token, finds the sandbox route, and forwards the request (including WebSocket upgrades for hot reload) to the agent.
3. The agent starts a small helper program in the container with `docker exec`. The helper connects to the port on `127.0.0.1` (then `::1`), and the agent speaks HTTP through its standard input and output, like `ssh -W`. Each request has its own helper, at most 20 at a time per sandbox.

The caller sends the original request line in headers, so that no proxy on the way changes the path: `Rj-Target` (path and query), `Rj-Host`, and `Rj-Authorization` (the `Authorization` header of the app; the normal one carries our own secret). If the agent itself has a problem, the answer has the header `Rj-Error`, for example `NOTHING_LISTENS`. So an error of our own is never confused with a 502 that the app sends.

Addresses on one computer: `http://<token>.preview.localhost:8091`. Browsers send every `*.localhost` name to the own computer, and treat it as another website than `localhost:5173`.

The separate registrable domain and the response headers are explained in [06 §6](06_security.md).

---

## 12. Autosave, snapshots and restore

### 12.1 Three kinds of snapshot

| Kind | When | Format | Purpose |
|---|---|---|---|
| **Autosave** | every 30 s if anything changed | content-addressed blobs + a manifest | survive host failure; resume suspended sessions; playback |
| **Submission archive** | on submit | one `tar.zst` + sha256 | input to grading; immutable evidence |
| **Suspend** | idle suspend | a final autosave | resume later on any host |

### 12.2 Autosave: content-addressed and incremental

```mermaid
flowchart LR
    W[compare the files<br/>with the last autosave] --> H[sha256 changed files]
    H --> Q{hash already uploaded<br/>for this session?}
    Q -->|no| UP[PUT sessions/sid/blobs/sha256]
    Q -->|yes| SKIP[skip]
    H --> ST{same hash as the starter file?}
    ST -->|yes| REF["manifest entry src: starter"]
    UP --> MAN[PUT sessions/sid/manifests/time.json]
    SKIP --> MAN
    REF --> MAN
    MAN --> REP[report key + time in the heartbeat]
```

A manifest looks like this:

```json
{
  "sessionId": "01938a6e-...",
  "seq": 1805020935000,
  "createdAt": "2027-03-14T10:42:15Z",
  "complete": true,
  "files": [
    { "path": "pom.xml", "src": "starter", "sha256": "9f2c...", "mode": 420 },
    { "path": "src/main/java/com/acme/wallet/TransferService.java", "src": "blob", "sha256": "1ab4...", "size": 4211, "mode": 420 }
  ],
  "skipped": [ { "path": "link-to-etc", "reason": "symlink" } ]
}
```

- `seq` is the time in milliseconds. A workspace can continue on another host, which does not know a counter of the first one.
- `complete: false` means that the list of files was cut off (§8.3). A restore then keeps starter files that are missing in the list, instead of deleting them.
- Folders that are excluded in §8.3, such as `target/` and `node_modules/`, hidden folders such as `.git/`, and files over 5 MB are not saved. After a resume or a move they are gone.
- Unchanged starter files are never uploaded; the manifest points at the starter archive. A typical autosave therefore uploads one or two small files.
- Blobs live under the session's own prefix (`sessions/{sid}/blobs/`). A lifecycle rule deletes the whole prefix 60 days after the session ends. No global garbage collection is needed.
- The latest manifest key is recorded in `sandboxes.last_manifest_key`. This is what host-failure recovery and auto-submit fall back to.

### 12.3 Submission archive

```java
try (var out = new TarArchiveOutputStream(new ZstdCompressorOutputStream(s3UploadStream))) {
    out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
    for (Entry e : walkRegularFilesNoFollow(root, EXCLUDES)) {   // uses SecureDirectoryStream (§8.2)
        var te = new TarArchiveEntry(e.relativePath());
        te.setSize(e.size());
        te.setMode(e.mode() & 0755);                              // keep rwx bits, drop setuid/setgid/sticky
        out.putArchiveEntry(te);
        try (var in = Channels.newInputStream(openInside(root, e.relativePath(), Set.of(READ)))) {
            in.transferTo(out);
        }
        out.closeArchiveEntry();
    }
}
```

1. Freeze the container (`docker pause`) for a consistent point-in-time copy. It usually takes under a second for typical workspaces.
2. Stream the archive straight into an S3 multipart upload, computing sha256 on the way.
3. Unfreeze for practice submissions. For FINAL submissions, the container stays frozen and is then destroyed.

### 12.4 Restore

Restore creates a new sandbox (warm if possible) and then rebuilds the files:
- `src: starter` entries come from the starter archive, which is cached on the host;
- `src: blob` entries are downloaded from S3.

Every file is written with the safe writer (§8.2) and owned by 10001. A typical workspace restores in 1–3 seconds.

---

## 13. Idle suspend and cleanup

| Situation | Rule |
|---|---|
| Practice sandbox, no activity and no connection for 20 min | suspend (autosave → remove container and directory) |
| Practice session untouched for 7 days | session `ABANDONED`; autosave data expires 60 days later |
| Timed or contest session | never suspended; destroyed after the final submission is stored |
| Sandbox of a `COMPLETED` session | destroyed by the reconciler within 1 minute |
| Grader clean-room container | destroyed when the job ends, even on crash: the worker removes leftovers by label at startup |

"Activity" means file requests, test runs, preview requests or an open stream connection. An open editor is always an open stream connection, so a running page is never suspended; a closed laptop is.

**Reset** ([FR-13](01_requirements.md)) uses the same path: a new sandbox with the starter files replaces the old one. Files, terminals and autosaves of the old one no longer count.

---

## 14. Container hardening flags

```java
HostConfig host = HostConfig.newHostConfig()
        .withRuntime("runsc")                                   // gVisor
        .withNetworkMode("rj-sandbox")                          // now "none" (ADR-032)
        .withNanoCPUs(2_000_000_000L)                           // at most 2 CPUs
        .withCpuShares(512)                                     // fair share when the host is busy
        .withMemory(3L << 30)                                   // 3 GiB limit
        .withMemorySwap(3L << 30)                               // equal to memory = no swap
        .withPidsLimit(512L)                                    // fork-bomb cap
        .withUlimits(List.of(new Ulimit("nofile", 4096L, 4096L)))
        .withCapDrop(Capability.ALL)                            // no Linux capabilities
        .withSecurityOpts(List.of("no-new-privileges"))         // setuid binaries cannot gain root
        .withReadonlyRootfs(true)                               // the image cannot be modified
        .withTmpFs(Map.of(
                "/tmp", "rw,nosuid,mode=1777,size=512m",
                "/home/runner", "rw,nosuid,mode=1777,size=256m"))   // tmpfs counts against memory
        .withBinds(new Bind(hostDir, new Volume("/workspace")))
        .withInit(true);                                        // tini as PID 1 reaps zombies

docker.createContainerCmd(imageDigest)
        .withHostConfig(host)
        .withUser("10001:10001")
        .withWorkingDir("/workspace")
        .withHostName("sandbox")
        .withLabels(Map.of("rj.sandbox", sandboxId.toString(), "rj.profile", profile))
        .withCmd("sleep", "infinity")
        .exec();
```

| Flag | Why |
|---|---|
| `--runtime=runsc` | gVisor intercepts system calls in a user-space kernel. A kernel exploit attacks gVisor, not Linux |
| `--memory-swap` = `--memory` | this is how Docker disables swap for a container. A memory bomb is killed by the OOM killer instead of slowing down the whole host |
| `--read-only` + tmpfs | the candidate cannot alter tools in the image; scratch space is bounded |
| `--cap-drop ALL`, `no-new-privileges` | even if a setuid binary exists in the image, it cannot raise privileges |
| non-root uid 10001 | defense in depth, even inside gVisor |
| `--init` | long-running shells create zombie processes; tini reaps them |
| labels | how the agent and reconciler find containers after a restart |

> **gVisor performance note.** File-heavy work such as Maven builds is slower under gVisor than under the default runtime. Measure the build and test time of the reference solution under `runsc` and `runc` in Phase 3. Then set realistic time limits ([04 §8](04_grading_engine.md)). If it is too slow, profile it before relaxing any isolation.

---

## 15. Host hardening

| Control | How |
|---|---|
| gVisor installed and default for sandboxes | `runsc install` registers the runtime with Docker; `docker run --runtime=runsc --rm hello-world` must pass in the Ansible role's verification step ([gVisor install guide](https://gvisor.dev/docs/user_guide/install)) |
| Sandbox network | none: containers start with `--network none` ([ADR-032](10_decisions.md)) |
| Containers cannot reach the host | they have no network; the agent listens only on the VPC interface |
| No metadata access | IMDSv2 required, hop limit 1; sandboxes have no network anyway |
| Docker daemon | `live-restore: true` (containers survive daemon restarts), `no-new-privileges: true` default, `icc: false`, log rotation (`max-size 10m`, `max-file 3`) |
| No SSH | port 22 closed; administration through AWS Systems Manager Session Manager |
| Separate data volume | `/srv/rj` and `/var/lib/docker` on an XFS EBS volume with `prjquota` |
| Minimal host | Amazon Linux 2023, automatic security updates in a maintenance window, nothing else installed |
| Host IAM role | `s3:PutObject` / `GetObject` on the workspaces bucket, ECR pull, CloudWatch agent. **No** access to the hidden-tests bucket or any database |
| Kernel sysctls | `fs.inotify.max_user_watches=1048576`, `kernel.dmesg_restrict=1`, `net.ipv4.ip_forward=1` (Docker needs it), `vm.overcommit_memory=0` |

---

## 16. Node agent API

All endpoints on port 7070 require mTLS. The client certificate's common name is checked against an allowlist: `workspace-service`, `stream-gateway` or `preview-proxy`, each limited to the endpoints it needs.

| Method | Path | Caller | Purpose |
|---|---|---|---|
| POST | `/v1/sandboxes` | workspace | create a container (idempotent by `sandboxId`) |
| POST | `/v1/sandboxes/{id}/hydrate` | workspace | unpack starter or restore from a manifest |
| POST | `/v1/sandboxes/{id}/autosaves` | workspace | freeze and save now, before a suspend |
| GET | `/v1/sandboxes/{id}/changes` | workspace | files that differ from the starter |
| GET | `/v1/sandboxes/{id}/starter/{path}` | workspace | the original of one file |
| DELETE | `/v1/sandboxes/{id}` | workspace | destroy (idempotent) |
| POST | `/v1/sandboxes/{id}/pause` · `/unpause` | workspace | freeze / unfreeze |
| POST | `/v1/sandboxes/{id}/snapshots` | workspace | submission archive → S3 (idempotent by `requestId`) |
| GET | `/v1/sandboxes/{id}/tree` | workspace | file tree with hashes |
| GET / PUT / DELETE | `/v1/sandboxes/{id}/files/{path}` | workspace | file I/O (safe walk) |
| POST | `/v1/sandboxes/{id}/files:move` | workspace | rename / move |
| POST | `/v1/sandboxes/{id}/visible-tests:run` | workspace | start a visible test run |
| GET (WebSocket) | `/v1/sandboxes/{id}/stream` | stream-gateway | terminals, test output, file events |
| ANY | `/v1/sandboxes/{id}/ports/{port}` | preview-proxy | HTTP and WebSocket forwarding to the app; path and host in headers (§11) |
| POST | `/v1/images/pull` | workspace | pre-pull an image digest |
| GET | `/actuator/health`, `/actuator/prometheus` on management port **7071** (plain HTTP, reachable only from the observability host) | Prometheus | health and metrics |

In the other direction, the agent calls `workspace-service` every 5 s with `POST /internal/v1/nodes/{nodeId}/heartbeats`, on a separate port, **8483**, that requires mTLS. The certificate's common name must equal the `nodeId` in the path, so one host cannot report for another. In Spring Boot this is a second Tomcat connector with its own SSL bundle (`client-auth: need`); the `/internal/v1/nodes/**` paths are accepted only on that connector. The body carries capacity, real usage, sandboxes with their last activity, completed autosaves and the cached images. The answer can contain `{"destroy": [sandboxId, …]}`: containers that workspace-service no longer knows, which the agent then removes.

Locally there are no certificates: both directions use plain HTTP on 127.0.0.1 with a shared secret ([ADR-025](10_decisions.md)).

---

## 17. Capacity per host

Sandbox host: **r7i.2xlarge** (8 vCPU, 64 GiB), about 60 GiB usable after the OS, Docker and the agent.

| Profile | Reservation | Limit | Sandboxes per host (memory) | Notes |
|---|---|---|---|---|
| Java | 2.5 GiB | 3 GiB | 24 | CPU is shared about 6:1; fine for typing, slower if many build at once |
| Python / Node | 0.75 GiB | 1 GiB | 80 by memory, **capped at 40** | the CPU cap matters more here |

CPU is overcommitted on purpose. Most of a session is reading and typing, and builds are short bursts. Grading does **not** run on these hosts, so slow interactive builds during a contest rush never affect scores. Full capacity planning: [08 §8](08_operations.md).

---

## 18. Local development

On your Windows laptop, the runtime runs inside WSL2 with Docker Engine ([07 §13](07_infrastructure_and_deployment.md)):

- Try `runsc` inside WSL2. If it does not start there, set `devassess.agent.runtime=runc` for local development only. The code path is identical, but **runc is not a security boundary for hostile code**. Never expose a runc-based sandbox to other people.
- The agent and the containers run as your own user, and there are no disk quotas, because XFS project quotas are usually unavailable in WSL2 ([ADR-024](10_decisions.md)).
- Staging and production always run `runsc` with quotas, and the escape regression suite runs there on every deploy ([06 §14](06_security.md)).
