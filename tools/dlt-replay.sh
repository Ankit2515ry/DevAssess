#!/bin/bash
# Inspect or replay dead-letter Kafka messages locally (design 08 §6).
#   tools/dlt-replay.sh list
#   tools/dlt-replay.sh inspect <dlt-topic> [max-messages]
#   tools/dlt-replay.sh replay  <dlt-topic> <target-topic>
set -euo pipefail
cd "$(dirname "$0")/.."

KAFKA_EXEC=(docker compose -f dev/compose.yml exec -T kafka)
BIN=/opt/kafka/bin

case "${1:-}" in
  list)
    "${KAFKA_EXEC[@]}" "$BIN/kafka-topics.sh" --bootstrap-server localhost:9092 --list | grep '\.dlt$' || echo "No .dlt topics found."
    ;;
  inspect)
    topic="${2:?Usage: tools/dlt-replay.sh inspect <dlt-topic> [max-messages]}"
    max="${3:-10}"
    "${KAFKA_EXEC[@]}" "$BIN/kafka-console-consumer.sh" \
      --bootstrap-server localhost:9092 \
      --topic "$topic" \
      --from-beginning \
      --max-messages "$max" \
      --timeout-ms 5000 \
      --property print.key=true \
      --property print.headers=true || true
    ;;
  replay)
    dlt="${2:?Usage: tools/dlt-replay.sh replay <dlt-topic> <target-topic>}"
    target="${3:?Usage: tools/dlt-replay.sh replay <dlt-topic> <target-topic>}"
    echo "Replaying messages from $dlt -> $target (consumers are idempotent)..."
    tmp=$(mktemp)
    trap 'rm -f "$tmp"' EXIT
    "${KAFKA_EXEC[@]}" "$BIN/kafka-console-consumer.sh" \
      --bootstrap-server localhost:9092 \
      --topic "$dlt" \
      --from-beginning \
      --timeout-ms 5000 \
      --property print.key=true \
      --property key.separator=$'\t' > "$tmp" 2>/dev/null || true
    count=$(wc -l < "$tmp")
    if [ "$count" -eq 0 ]; then
      echo "No messages to replay."
      exit 0
    fi
    "${KAFKA_EXEC[@]}" "$BIN/kafka-console-producer.sh" \
      --bootstrap-server localhost:9092 \
      --topic "$target" \
      --property parse.key=true \
      --property key.separator=$'\t' < "$tmp"
    echo "Replayed $count message(s) to $target."
    ;;
  *)
    echo "Usage: tools/dlt-replay.sh list | inspect <dlt-topic> [max] | replay <dlt-topic> <target-topic>"
    exit 1
    ;;
esac
