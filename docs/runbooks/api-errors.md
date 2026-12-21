# Runbook: API errors (`ApiErrorBudgetFastBurn` / `SlowBurn` / `ServiceDown`)

- **Symptoms:** Elevated 5xx responses from `edge-gateway`, open circuit breakers, or a service failing `/actuator/prometheus`.
- **Impact:** Candidates cannot load pages, save files, or submit work.
- **Automatic:** Gateway circuit breakers open after 50% failures (min 5 calls) and return `503` Problem Details for 10 s before probing again.
- **Diagnose:**
  1. Run `dev/services.sh status` and `docker compose -f dev/compose.yml ps`.
  2. Check Prometheus targets (`http://localhost:9090/targets`) and gateway logs (`tail -n 50 dev/.run/edge-gateway.log`).
  3. Match the `traceId` from the error response across service logs in `dev/.run/*.log`.
- **Fix:** Restart the unhealthy service (`dev/services.sh start <service>`), or roll back the last commit/JAR if errors began right after a change.
- **Afterwards:** Check whether any outbox backlog accumulated and confirm `slo:api_errors:ratio_rate5m` returns near 0.
