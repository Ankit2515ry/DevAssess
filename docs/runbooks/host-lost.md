# Runbook: Lost sandbox host (`HighSandboxReservation` / `SandboxHostDown`)

- **Symptoms:** `workspace-service` stops receiving heartbeats for 30 s and marks a node `DOWN`, or memory reservation ratio stays above 85%.
- **Impact:** Active sessions on that host briefly pause while moving to another node.
- **Automatic:** `workspace-service` marks sandboxes `LOST`, restores active sessions from their last autosave (<= 30 s of edits lost), and credits lost time to timed sessions.
- **Diagnose:** Check `dev/services.sh status`, `docker ps --filter label=rj.sandbox`, and `dev/.run/sandbox-node-agent.log` (or `second-node.log`).
- **Fix:** Restart the stopped node agent (`dev/services.sh start sandbox-node-agent`), or free unused sandboxes on **Administration -> Operations**.
- **Afterwards:** Check host memory (`free -h`) and disk space (`df -h`) for OOM kills or full disks.
