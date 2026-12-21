#!/bin/bash
# Local supply-chain and secrets scan (design 06 §10).
# Uses tools already installed on the laptop; never downloads large scanners silently.
set -uo pipefail
cd "$(dirname "$0")/.."

echo "=== 1. Frontend dependency audit (production deps) ==="
if [ -d frontend/node_modules ]; then
  npm --prefix frontend audit --omit=dev || echo "(Review any reported vulnerabilities above)"
else
  echo "[SKIP] frontend/node_modules missing"
fi

echo
echo "=== 2. Secrets scan (gitleaks) ==="
if command -v gitleaks >/dev/null 2>&1; then
  gitleaks detect --config .gitleaks.toml --no-banner --source .
else
  echo "[SKIP] gitleaks not installed (optional). Quick regex check on tracked files:"
  if git grep -nE "BEGIN (RSA|EC|OPENSSH) PRIVATE KEY|ghp_[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}" -- ':!*.md' ':!*.test.*' ':!*IT.java' ':!dev/.env.example' 2>/dev/null; then
    echo "[WARN] Potential secret pattern matched above!"
    exit 1
  else
    echo "[PASS] No obvious private-key or token patterns found in tracked files."
  fi
fi

echo
echo "=== 3. Filesystem vulnerability scan (trivy) ==="
if command -v trivy >/dev/null 2>&1; then
  trivy fs --severity HIGH,CRITICAL --exit-code 1 .
else
  echo "[SKIP] trivy not installed (optional; install only if you want CVE scanning)."
fi
