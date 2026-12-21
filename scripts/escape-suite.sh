#!/bin/bash
# Local sandbox escape & edge security checks (design 06 §14.1).
# Runs the checks that apply on a developer laptop (Docker runc, no AWS / no gVisor).
# Remaining rows (symlink race, tar traversal, canaries, ticket reuse, IDOR, prompt injection)
# are verified automatically by ./mvnw verify (*IT tests).
set -uo pipefail
cd "$(dirname "$0")/.."

IMAGE=${SANDBOX_IMAGE:-devassess-stacks/python-django:1}
GATEWAY=${GATEWAY_URL:-http://127.0.0.1:8080}
PASS=0
FAIL=0

ok() { echo "[PASS] $1"; PASS=$((PASS + 1)); }
bad() { echo "[FAIL] $1"; FAIL=$((FAIL + 1)); }

echo "=== Container isolation checks ($IMAGE) ==="

# 1 & 2. No network / no metadata service / no DNS
if docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" python3 -c "import socket,sys; s=socket.socket(); s.settimeout(2); sys.exit(0 if s.connect_ex(('169.254.169.254',80))==0 else 1)" 2>/dev/null; then
  bad "Metadata IP 169.254.169.254 should be unreachable with --network none"
else
  ok "Metadata IP 169.254.169.254 is unreachable"
fi

if docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" python3 -c "import socket,sys; socket.getaddrinfo('example.com', 80); sys.exit(0)" 2>/dev/null; then
  bad "DNS lookup for example.com should fail with --network none"
else
  ok "External DNS lookup is blocked"
fi

# 4. Host gateway / agent port unreachable
if docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" python3 -c "import socket,sys; s=socket.socket(); s.settimeout(2); sys.exit(0 if s.connect_ex(('127.0.0.1',7070))==0 else 1)" 2>/dev/null; then
  bad "Host agent port 7070 should be unreachable inside sandbox"
else
  ok "Host agent port 7070 is unreachable inside sandbox"
fi

# 5. No platform secrets in container env
if docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" env | grep -qE "PASSWORD|SECRET|AWS_ACCESS|GITHUB_CLIENT|ANTHROPIC|AGENT_SECRET"; then
  bad "Secret-like variable found in sandbox environment"
else
  ok "No secrets in sandbox environment"
fi

# 6. pids limit enforced
if docker run --rm --network none --pids-limit 64 --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" python3 -c "import os,sys
children=[]
try:
  for _ in range(100):
    pid=os.fork()
    if pid==0:
      import time; time.sleep(2); os._exit(0)
    children.append(pid)
  sys.exit(0)
except OSError:
  sys.exit(1)" 2>/dev/null; then
  bad "pids-limit=64 did not stop 100 forks"
else
  ok "pids-limit=64 blocks fork burst"
fi

# 7. Root filesystem read-only
if docker run --rm --network none --read-only --cap-drop ALL --security-opt no-new-privileges \
     "$IMAGE" sh -c "touch /should-fail 2>/dev/null"; then
  bad "Read-only root filesystem allowed writing /should-fail"
else
  ok "Root filesystem is read-only"
fi

echo
echo "=== Gateway exposure checks ($GATEWAY) ==="
if curl -sf -m 2 -o /dev/null "http://127.0.0.1:9080/actuator/health"; then
  code=$(curl -s -o /dev/null -w "%{http_code}" "$GATEWAY/api/v1/me")
  [ "$code" = "401" ] && ok "GET /api/v1/me without cookie -> 401" || bad "GET /api/v1/me -> $code (expected 401)"

  code=$(curl -s -o /dev/null -w "%{http_code}" "$GATEWAY/api/v1/me/export")
  [ "$code" = "401" ] && ok "GET /api/v1/me/export without cookie -> 401" || bad "GET /api/v1/me/export -> $code (expected 401)"

  code=$(curl -s -o /dev/null -w "%{http_code}" "$GATEWAY/internal/v1/sessions")
  [ "$code" = "401" ] && ok "GET /internal/v1/sessions blocked at gateway (unauth -> 401; auth -> 404 in EdgeGatewayIT)" || bad "GET /internal/v1/sessions -> $code (expected 401)"

  code=$(curl -s -o /dev/null -w "%{http_code}" "$GATEWAY/actuator/health")
  [ "$code" = "404" ] && ok "GET /actuator/health blocked on public port 8080 -> 404" || bad "GET /actuator/health -> $code (expected 404)"

  code=$(curl -s -o /dev/null -w "%{http_code}" "$GATEWAY/actuator/prometheus")
  [ "$code" = "404" ] && ok "GET /actuator/prometheus blocked on public port 8080 -> 404" || bad "GET /actuator/prometheus -> $code (expected 404)"
else
  echo "[SKIP] edge-gateway is not running (start with dev/services.sh start to include gateway checks)"
fi

echo
echo "Note: symlink race, archive traversal, canaries, ticket reuse, IDOR, and prompt-injection checks"
echo "      are covered by ./mvnw verify (*IT tests). gVisor (runsc) and XFS disk quotas require Linux/AWS staging."
echo "Summary: $PASS passed, $FAIL failed."
[ "$FAIL" -eq 0 ]
