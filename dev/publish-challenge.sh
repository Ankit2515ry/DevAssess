#!/bin/bash
# Makes the first real challenge startable on this computer. See dev/README.md.
#   1. builds the sandbox image
#   2. packs the starter files and uploads them and the ticket text to the local S3
#   3. writes both and the test command into the challenge database
# You can run it again at any time, for example after changing the starter files.
# The challenge tools of Phase 2 will replace this script.
set -euo pipefail
cd "$(dirname "$0")/.."

SLUG=todo-api-validation
STACK=java-spring-maven@1
IMAGE=devassess-stacks/java-spring-maven:1
BUCKET=http://127.0.0.1:9300/devassess-dev-content
VERSION_ID=01980000-0000-7000-9000-000000000001       # from db/seed of challenge-service
KEY=challenges/$SLUG/v1/java-spring-maven/starter.tar.zst
TEST_COMMAND="mvn -B -ntp test '-Dtest=**/visible/**'"

value() { grep -m1 "^$1=" dev/.env | cut -d= -f2-; }
# The keys go through standard input, so they are not visible in the list of processes
s3() { printf 'user = "%s:%s"\n' "$(value S3_ACCESS_KEY)" "$(value S3_SECRET_KEY)" \
         | curl -sS -K - --aws-sigv4 "aws:amz:us-east-1:s3" "$@"; }

echo "1/3 Building the sandbox image (the first time takes some minutes)"
docker build -q --build-arg RUNNER_UID="$(id -u)" -t "$IMAGE" stacks/java-spring-maven > /dev/null
DIGEST=$(docker image inspect --format '{{.Id}}' "$IMAGE")

echo "2/3 Uploading the starter files and the ticket"
ARCHIVE=$(mktemp); trap 'rm -f "$ARCHIVE"' EXIT
# Always the same order, times and owners, so the same files give the same checksum
tar --sort=name --mtime=@0 --owner=0 --group=0 --numeric-owner --exclude=target \
    -C "dev/challenges/$SLUG/starter" -cf - . \
  | docker run --rm -i --network none "$IMAGE" zstd -q -c > "$ARCHIVE"
SHA256=$(sha256sum "$ARCHIVE" | cut -d' ' -f1)
status=$(s3 -o /dev/null -w '%{http_code}' -X PUT "$BUCKET")
case $status in 200|409) ;; *) echo "Could not create the S3 bucket (HTTP $status)"; exit 1 ;; esac
s3 -f -o /dev/null -T "$ARCHIVE" "$BUCKET/$KEY"
s3 -f -o /dev/null -T "dev/challenges/$SLUG/ticket.md" "$BUCKET/challenges/$SLUG/v1/ticket.md"

echo "3/3 Updating the database"
# A local Java sandbox gets 2 GB, not 3 GB, because everything runs on one computer
docker compose -f dev/compose.yml exec -T postgres psql -q -U postgres -d challenge -v ON_ERROR_STOP=1 \
    -v digest="$DIGEST" -v stack="$STACK" -v key="$KEY" -v sha256="$SHA256" -v version_id="$VERSION_ID" \
    -v test_command="$TEST_COMMAND" <<'SQL'
UPDATE stack_profiles SET image_digest = :'digest', reservation_mb = 1536, limit_mb = 2048,
    visible_test_command = :'test_command' WHERE id = :'stack';
UPDATE challenge_stacks SET starter_key = :'key', starter_sha256 = :'sha256'
WHERE version_id = :'version_id' AND stack_profile = :'stack'
RETURNING 1 / (starter_sha256 = :'sha256')::int AS updated;
SQL
echo "Done: $SLUG can be started with the stack $STACK"
