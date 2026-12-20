#!/bin/bash
# Fills a running contest with 30 invented people and their results, to see the ranking live.
# No workspaces are started: the script sends the same events that the real services would send.
#   dev/contest-rehearsal.sh <slug of the contest> [seconds]    default: 120 seconds
#   dev/contest-rehearsal.sh check <slug>                       compares the final ranking with an own calculation
set -euo pipefail
cd "$(dirname "$0")/.."
exec python3 -I dev/contest-rehearsal.py "$@"
