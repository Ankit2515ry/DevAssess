#!/bin/bash
# Calls the API as the user who is signed in on the web page. See dev/README.md.
#   dev/api.sh login                                  asks for the RJSESSION cookie (F12 > Application > Cookies)
#   dev/api.sh GET  /api/v1/me
#   dev/api.sh POST /api/v1/sessions '{"challengeSlug": "..."}'
#   dev/api.sh PUT  /api/v1/sessions/ID/files/a.txt @local-file -H 'If-Match: "..."'
# The last line of the output is the HTTP status.
set -uo pipefail
cd "$(dirname "$0")/.."
COOKIE=dev/.run/session-cookie      # ignored by Git, readable only for you
GATEWAY=${GATEWAY:-http://localhost:8080}

if [ "${1:-}" = login ]; then
  read -rsp "Paste the value of the cookie RJSESSION and press Enter (it stays hidden): " value; echo
  mkdir -p dev/.run
  (umask 077; printf 'cookie = "RJSESSION=%s; XSRF-TOKEN=dev"\n' "${value//[^A-Za-z0-9._=-]/}" > "$COOKIE")
  exec "$0" GET /api/v1/me
fi
if [ $# -lt 2 ]; then sed -n '2,7s/^# \{0,1\}//p' "$0"; exit 1; fi
[ -f "$COOKIE" ] || { echo "First run: dev/api.sh login"; exit 1; }

method=$1 path=$2; shift 2
args=()
if [ $# -gt 0 ] && [[ $1 != -* ]]; then
  type=application/json; [[ $1 == @* ]] && type=application/octet-stream
  args+=(--data-binary "$1" -H "Content-Type: $type"); shift
fi
out=$(mktemp); trap 'rm -f "$out"' EXIT
status=$(curl -sS --path-as-is -K "$COOKIE" -H 'X-XSRF-TOKEN: dev' -X "$method" "${args[@]}" "$@" \
              -D "$out.h" -o "$out" -w '%{http_code}' "$GATEWAY$path")
if grep -qi '^content-type:.*json' "$out.h" 2> /dev/null; then jq . "$out"; else cat "$out"; [ -s "$out" ] && echo; fi
grep -i '^etag:' "$out.h" 2> /dev/null | tr -d '\r'
rm -f "$out.h"
echo "HTTP $status"
