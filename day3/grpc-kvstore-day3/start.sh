#!/usr/bin/env bash
# Builds, tests and starts the gRPC KeyValueStore + dashboard + demo load generator.
# Always resolves paths relative to this file, so it can be run from any directory.
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"
mkdir -p run logs .tools

GRPC_PORT="${GRPC_PORT:-50052}"
DASHBOARD_PORT="${DASHBOARD_PORT:-8082}"
DEMO_RPS="${DEMO_RPS:-4}"
SKIP_TESTS="${SKIP_TESTS:-0}"
MVN_REPO="$PROJECT_DIR/.m2/repository"
export GRPC_PORT DASHBOARD_PORT DEMO_RPS

SERVER_PID_FILE="$PROJECT_DIR/run/server.pid"
DEMO_PID_FILE="$PROJECT_DIR/run/demo.pid"
SERVER_PATTERN="$PROJECT_DIR/target/classes.* com.example.distributedkv.App"
DEMO_PATTERN="$PROJECT_DIR/target/classes.* com.example.distributedkv.DemoLoad"

is_alive() { [ -n "${1:-}" ] && kill -0 "$1" 2>/dev/null; }
# NOTE: never probe by connecting - on some WSL/Docker setups a connect to a closed port hangs.
port_in_use() {
  if command -v ss >/dev/null 2>&1; then
    ss -H -ltn 2>/dev/null | awk '{print $4}' | grep -Eq "[:.]$1\$"
  else
    grep -qiE "^ *[0-9]+: [0-9A-F]+:$(printf '%04X' "$1") [0-9A-F:]+ 0A " /proc/net/tcp /proc/net/tcp6 2>/dev/null
  fi
}
pid_from() { [ -f "$1" ] && cat "$1" || true; }

echo "=== 1. Duplicate-service check ==="
SERVER_RUNNING=0; DEMO_RUNNING=0
if is_alive "$(pid_from "$SERVER_PID_FILE")"; then SERVER_RUNNING=1; fi
if is_alive "$(pid_from "$DEMO_PID_FILE")"; then DEMO_RUNNING=1; fi
# Stray instances of THIS project not tracked by a pid file -> refuse to create duplicates
if [ "$SERVER_RUNNING" = 0 ] && pgrep -f "$SERVER_PATTERN" >/dev/null 2>&1; then
  echo "FAIL: untracked server process for this project is running. Run: $PROJECT_DIR/stop.sh"; exit 1
fi
if [ "$DEMO_RUNNING" = 0 ] && pgrep -f "$DEMO_PATTERN" >/dev/null 2>&1; then
  echo "FAIL: untracked demo process for this project is running. Run: $PROJECT_DIR/stop.sh"; exit 1
fi
if [ "$SERVER_RUNNING" = 0 ]; then
  for p in "$GRPC_PORT" "$DASHBOARD_PORT"; do
    if port_in_use "$p"; then
      echo "FAIL: port $p is already in use by another program. Free it or set GRPC_PORT / DASHBOARD_PORT."; exit 1
    fi
  done
fi
if [ "$SERVER_RUNNING" = 1 ] && [ "$DEMO_RUNNING" = 1 ]; then
  echo "Already running (server PID $(cat "$SERVER_PID_FILE"), demo PID $(cat "$DEMO_PID_FILE"))."
  echo "Dashboard: http://localhost:$DASHBOARD_PORT/"
  exit 0
fi
echo "No duplicates found (server running=$SERVER_RUNNING, demo running=$DEMO_RUNNING)"

echo "=== 2. Toolchain (JDK 17+, Maven) ==="
java_ok() {
  [ -x "$1/bin/javac" ] && [ -x "$1/bin/java" ] &&
    "$1/bin/java" -version 2>&1 | head -1 | grep -Eq '"(1[7-9]|[2-9][0-9])[.0-9_]*"'
}
find_system_jdk() {
  if command -v javac >/dev/null 2>&1; then
    local j; j="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
    java_ok "$j" && { echo "$j"; return 0; }
  fi
  return 1
}
if JAVA_HOME_FOUND="$(find_system_jdk)"; then
  export JAVA_HOME="$JAVA_HOME_FOUND"
elif java_ok "$PROJECT_DIR/.tools/jdk"; then
  export JAVA_HOME="$PROJECT_DIR/.tools/jdk"
else
  echo "JDK 17+ not found - downloading Temurin 17 into $PROJECT_DIR/.tools/jdk ..."
  case "$(uname -m)" in x86_64) ARCH=x64 ;; aarch64|arm64) ARCH=aarch64 ;; *) echo "FAIL: unsupported CPU $(uname -m)"; exit 1 ;; esac
  rm -rf .tools/jdk .tools/jdk.tar.gz; mkdir -p .tools/jdk
  curl -fsSL --retry 3 -o .tools/jdk.tar.gz \
    "https://api.adoptium.net/v3/binary/latest/17/ga/linux/$ARCH/jdk/hotspot/normal/eclipse"
  tar -xzf .tools/jdk.tar.gz -C .tools/jdk --strip-components=1
  rm -f .tools/jdk.tar.gz
  java_ok "$PROJECT_DIR/.tools/jdk" || { echo "FAIL: downloaded JDK is unusable"; exit 1; }
  export JAVA_HOME="$PROJECT_DIR/.tools/jdk"
fi
export PATH="$JAVA_HOME/bin:$PATH"
echo "JAVA_HOME=$JAVA_HOME"

if command -v mvn >/dev/null 2>&1; then
  MVN="$(command -v mvn)"
else
  MVN_VERSION=3.9.9
  if [ ! -x "$PROJECT_DIR/.tools/maven/bin/mvn" ]; then
    echo "Maven not found - downloading $MVN_VERSION into $PROJECT_DIR/.tools/maven ..."
    rm -rf .tools/maven; mkdir -p .tools/maven
    curl -fsSL --retry 3 -o .tools/maven.tar.gz \
      "https://archive.apache.org/dist/maven/maven-3/$MVN_VERSION/binaries/apache-maven-$MVN_VERSION-bin.tar.gz"
    tar -xzf .tools/maven.tar.gz -C .tools/maven --strip-components=1
    rm -f .tools/maven.tar.gz
  fi
  MVN="$PROJECT_DIR/.tools/maven/bin/mvn"
fi
echo "Maven: $MVN"
MVN_ARGS=(-B -q -Dmaven.repo.local="$MVN_REPO" -f "$PROJECT_DIR/pom.xml")

echo "=== 3. Build ==="
if [ "$SKIP_TESTS" = 1 ]; then
  "$MVN" "${MVN_ARGS[@]}" -DskipTests compile
else
  echo "(running unit tests; set SKIP_TESTS=1 to skip)"
  "$MVN" "${MVN_ARGS[@]}" test
fi
"$MVN" "${MVN_ARGS[@]}" dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory="$PROJECT_DIR/target/lib"
CP="$PROJECT_DIR/target/classes:$PROJECT_DIR/target/lib/*"

echo "=== 4. Start services ==="
if [ "$SERVER_RUNNING" = 0 ]; then
  : > "$PROJECT_DIR/logs/server.log"
  nohup "$JAVA_HOME/bin/java" -cp "$CP" com.example.distributedkv.App \
    >> "$PROJECT_DIR/logs/server.log" 2>&1 < /dev/null &
  echo $! > "$SERVER_PID_FILE"
  echo "Server started, PID $(cat "$SERVER_PID_FILE")"
fi

echo -n "Waiting for dashboard "
for _ in $(seq 1 40); do
  if curl -fs -m 2 "http://localhost:$DASHBOARD_PORT/api/health" >/dev/null 2>&1; then echo " up"; break; fi
  if ! is_alive "$(pid_from "$SERVER_PID_FILE")"; then echo; echo "FAIL: server exited. See logs/server.log"; tail -20 logs/server.log; exit 1; fi
  echo -n "."; sleep 0.5
done
curl -fs -m 2 "http://localhost:$DASHBOARD_PORT/api/health" >/dev/null || { echo; echo "FAIL: dashboard did not come up"; exit 1; }

if [ "$DEMO_RUNNING" = 0 ]; then
  : > "$PROJECT_DIR/logs/demo.log"
  nohup "$JAVA_HOME/bin/java" -cp "$CP" com.example.distributedkv.DemoLoad \
    >> "$PROJECT_DIR/logs/demo.log" 2>&1 < /dev/null &
  echo $! > "$DEMO_PID_FILE"
  echo "Demo load generator started, PID $(cat "$DEMO_PID_FILE")"
fi

echo "=== 5. Sample real request via CLI client ==="
"$JAVA_HOME/bin/java" -cp "$CP" com.example.distributedkv.Client put StartupCheck ok || echo "WARN: CLI client call failed"

echo
echo "gRPC server : localhost:$GRPC_PORT"
echo "Dashboard   : http://localhost:$DASHBOARD_PORT/"
echo "Logs        : $PROJECT_DIR/logs/   Stop with: $PROJECT_DIR/stop.sh"
