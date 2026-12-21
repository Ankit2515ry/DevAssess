# Runbook: Grading backlog (`GradingBacklog` / `GradingIntegrity`)

- **Symptoms:** `rj_grading_queued` grows above 8 for 10+ minutes, or `rj_grading_integrity_failures_total` increases.
- **Impact:** Candidates wait longer for scores, or a submission needs manual integrity review.
- **Automatic:** `grader-worker` processes jobs from the Kafka share group and redelivers unconfirmed jobs if killed.
- **Diagnose:**
  1. Check `dev/services.sh status` (is `grader-worker` healthy?) and `docker ps --filter label=rj.grader=true`.
  2. Read `tail -n 50 dev/.run/grader-worker.log` for repeated timeouts or broken stack images.
  3. For integrity flags, inspect the submission under **Administration -> Reviews**.
- **Fix:** Restart `grader-worker` if stuck (`dev/services.sh stop grader-worker && dev/services.sh start grader-worker`). Roll back a broken stack image or challenge grader revision.
- **Afterwards:** Confirm `rj_grading_queued` drains back to 0.
