# Runbook: Kafka issues

- **Symptoms:** Outbox lag climbs, consumers stop advancing, or `dev/compose.yml` shows `kafka` unhealthy.
- **Impact:** Event delivery pauses across services; HTTP APIs remain available and events queue in PostgreSQL outboxes.
- **Automatic:** Consumers resume from their last committed offset when Kafka returns; `OutboxRelay` keeps retrying.
- **Diagnose:** Check `docker compose -f dev/compose.yml logs --tail 80 kafka` and list topics:
  ```bash
  docker compose -f dev/compose.yml exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
  ```
- **Fix:** Restart Kafka (`docker compose -f dev/compose.yml up -d --wait kafka`). Note: locally Kafka uses `tmpfs`, so restarting/recreating it clears topics — restart services so their `NewTopic` beans recreate them.
- **Afterwards:** Confirm `rj_outbox_pending` drains across all services.
