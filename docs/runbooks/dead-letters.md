# Runbook: Dead letters (`DeadLetters`)

- **Symptoms:** Records appear in a `*.dlt` Kafka topic.
- **Impact:** One or more events failed deserialization or repeated processing.
- **Automatic:** Nothing — DLTs wait for human inspection.
- **Diagnose:** Inspect messages without modifying anything:
  ```bash
  tools/dlt-replay.sh inspect <topic.dlt>
  ```
- **Fix:** Fix the bug in the consumer, restart the service, then replay:
  ```bash
  tools/dlt-replay.sh replay <topic.dlt> <original-topic>
  ```
  Consumers are idempotent (`ProcessedEvents`), so replaying safely skips already-handled event ids.
- **Afterwards:** Verify consumer logs show clean processing with no new DLT entries.
