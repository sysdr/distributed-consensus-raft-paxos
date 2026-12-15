#!/usr/bin/env bash
# Verifies the running app: health, non-zero metrics, and that values grow over time.
set -euo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PORT="${DASHBOARD_PORT:-8081}"
URL="http://localhost:$PORT"

field() { python3 -c 'import json,sys; d=json.load(sys.stdin); print(d[sys.argv[1]])' "$1"; }
fail() { echo "FAIL: $*"; exit 1; }

curl -fs -m 5 "$URL/api/health" >/dev/null || fail "dashboard not reachable at $URL"
curl -fs -m 5 "$URL/" | grep -q "Live Dashboard" || fail "dashboard page missing"

A="$(curl -fs -m 5 "$URL/api/metrics")"
sleep 3
B="$(curl -fs -m 5 "$URL/api/metrics")"
for f in total success errors rps avgLatencyMs p95LatencyMs maxLatencyMs uniqueKeys storeSize uptimeSeconds; do
  va="$(echo "$A" | field $f)"; vb="$(echo "$B" | field $f)"
  printf '%-16s %12s -> %-12s\n' "$f" "$va" "$vb"
  # storeSize may briefly be 0 if deletes win the race; allow it only if total is growing
  if [ "$f" = "storeSize" ]; then
    python3 -c "import sys; sys.exit(0 if float('$vb')>=0 else 1)" || fail "$f invalid"
    continue
  fi
  python3 -c "import sys; sys.exit(0 if float('$vb')>0 else 1)" || fail "$f is zero"
done
python3 -c "import sys; sys.exit(0 if int('$(echo "$B" | field total)')>int('$(echo "$A" | field total)') else 1)" \
  || fail "total did not increase (demo load not running?)"
python3 -c "import sys; sys.exit(0 if int('$(echo "$B" | field storeSize)')>0 else 1)" \
  || fail "storeSize is zero (demo PUTs not sticking?)"

T0="$(echo "$B" | field total)"
curl -fs -m 5 -X POST -d 'op=put&key=VerifyScript&value=ok&source=dashboard' "$URL/api/kv" >/dev/null \
  || fail "/api/kv put failed"
T1="$(curl -fs -m 5 "$URL/api/metrics" | field total)"
python3 -c "import sys; sys.exit(0 if int('$T1')>=int('$T0')+1 else 1)" || fail "dashboard request not counted"

echo "Distinct server/demo processes:"
echo "  server: $(pgrep -fc "$PROJECT_DIR/target/classes.* com.kvstore.App" || true)  demo: $(pgrep -fc "$PROJECT_DIR/target/classes.* com.kvstore.DemoLoad" || true)"
echo "PASS: dashboard metrics are live and non-zero"
