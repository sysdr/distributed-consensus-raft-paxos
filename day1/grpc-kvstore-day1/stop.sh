#!/usr/bin/env bash
# Stops the demo load generator and the server started by start.sh (any working directory).
set -uo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

stop_pid() { # name pidfile pattern
  local name="$1" pidfile="$2" pattern="$3" pid
  if [ -f "$pidfile" ]; then
    pid="$(cat "$pidfile")"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
      echo "Stopping $name (PID $pid)"
      kill "$pid" 2>/dev/null
      for _ in $(seq 1 20); do kill -0 "$pid" 2>/dev/null || break; sleep 0.25; done
      kill -0 "$pid" 2>/dev/null && kill -9 "$pid" 2>/dev/null
    fi
    rm -f "$pidfile"
  fi
  # catch any untracked leftovers of this project (prevents duplicates)
  local stray
  for stray in $(pgrep -f "$pattern" 2>/dev/null || true); do
    echo "Stopping stray $name (PID $stray)"; kill "$stray" 2>/dev/null; sleep 0.5; kill -9 "$stray" 2>/dev/null || true
  done
}

stop_pid "demo load" "$PROJECT_DIR/run/demo.pid" "$PROJECT_DIR/target/classes.* com.example.distributedkv.DemoLoad"
stop_pid "server"    "$PROJECT_DIR/run/server.pid" "$PROJECT_DIR/target/classes.* com.example.distributedkv.App"
echo "All services stopped."
