# Runbook: Outbox lag (`OutboxLag`)

- **Symptoms:** `rj_outbox_oldest_age_seconds` stays above 60 s in a service.
- **Impact:** Downstream services do not receive events until Kafka catches up. No events are lost because they stay in PostgreSQL.
- **Automatic:** `OutboxRelay` retries every 2 s under ShedLock until Kafka accepts the rows in order.
- **Diagnose:**
  1. Check Kafka health: `docker compose -f dev/compose.yml ps kafka`.
  2. Check the service's log (`dev/.run/<service>.log`) for serialization errors or missing topic errors (`allow.auto.create.topics=false`).
  3. Inspect unpublished rows (never delete them by hand):
     `SELECT id, topic, event_type, created_at FROM outbox WHERE published_at IS NULL ORDER BY seq LIMIT 10;`
- **Fix:** Restart Kafka or add the missing `NewTopic` bean / fix the broken event payload. `OutboxRelay` drains automatically once fixed.
- **Afterwards:** Confirm `rj_outbox_pending` returns to 0.
