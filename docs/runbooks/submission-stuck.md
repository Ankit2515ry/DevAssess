# Runbook: Stuck submission (`SagaStuck` / `SubmissionNotGraded`)

- **Symptoms:** A submission stays in `SNAPSHOTTING`, `QUEUED`, or `RUNNING` for over 15–30 minutes.
- **Impact:** Candidate sees grading in progress indefinitely.
- **Automatic:** `submission-service`'s `Reconciler` retries each step and marks a submission `FAILED` after 3 infrastructure failures.
- **Diagnose:**
  ```bash
  docker compose -f dev/compose.yml exec postgres psql -U postgres -d submission -P pager=off \
    -c "SELECT id, status, phase, submitted_at, failure_reason FROM submissions WHERE status IN ('SNAPSHOTTING','QUEUED','RUNNING') ORDER BY submitted_at;"
  ```
  Trace the submission id across `dev/.run/submission-service.log` and `dev/.run/grader-worker.log`.
- **Fix:** Fix the blocking service (S3, Kafka, or `grader-worker`). Once fixed, re-grade with `POST /api/v1/admin/submissions/{id}:regrade`.
- **Afterwards:** Verify `rj_saga_stuck` returns to 0.
