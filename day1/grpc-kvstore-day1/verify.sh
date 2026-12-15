#!/usr/bin/env bash
# Verifies the running app: health, non-zero metrics, and that values grow over time.
set -euo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PORT="${DASHBOARD_PORT:-8080}"
URL="http://localhost:$PORT"

field() { python3 -c 'import json,sys; d=json.load(sys.stdin); print(d[sys.argv[1]])' "$1"; }
fail() { echo "FAIL: $*"; exit 1; }

curl -fs -m 5 "$URL/api/health" >/dev/null || fail "dashboard not reachable at $URL"
curl -fs -m 5 "$URL/" | grep -q "Live Dashboard" || fail "dashboard page missing"

A="$(curl -fs -m 5 "$URL/api/metrics")"
sleep 3
B="$(curl -fs -m 5 "$URL/api/metrics")"
for f in total success errors rps avgLatencyMs p95LatencyMs maxLatencyMs uniqueNames uptimeSeconds; do
  va="$(echo "$A" | field $f)"; vb="$(echo "$B" | field $f)"
  printf '%-16s %12s -> %-12s\n' "$f" "$va" "$vb"
  python3 -c "import sys; sys.exit(0 if float('$vb')>0 else 1)" || fail "$f is zero"
done
python3 -c "import sys; sys.exit(0 if int('$(echo "$B" | field total)')>int('$(echo "$A" | field total)') else 1)" \
  || fail "total did not increase (demo load not running?)"

# a real request through the dashboard API must be counted too
T0="$(echo "$B" | field total)"
curl -fs -m 5 -X POST -d 'name=VerifyScript' "$URL/api/greet" >/dev/null || fail "/api/greet failed"
T1="$(curl -fs -m 5 "$URL/api/metrics" | field total)"
python3 -c "import sys; sys.exit(0 if int('$T1')>=int('$T0')+2 else 1)" || fail "dashboard request not counted"

echo "Distinct server/demo processes:"
echo "  server: $(pgrep -fc "$PROJECT_DIR/target/classes.* com.example.distributedkv.App" || true)  demo: $(pgrep -fc "$PROJECT_DIR/target/classes.* com.example.distributedkv.DemoLoad" || true)"
echo "PASS: dashboard metrics are live and non-zero"
