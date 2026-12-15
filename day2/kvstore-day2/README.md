# Day 2: Single-node state machine with a live metrics dashboard

Java 17 + Maven. An in-memory `StateMachine` (PUT / GET / DELETE) exposed over HTTP,
with every operation recorded and shown on a real-time web dashboard.

| Component | Where |
|-----------|-------|
| Dashboard + KV API | http://localhost:8081/ (`DASHBOARD_PORT`) |
| Demo traffic | `DemoLoad` (started by `start.sh`, `DEMO_RPS` ops/sec) |

## Run
```bash
./start.sh     # downloads JDK/Maven into .tools if missing, runs tests, starts everything
./verify.sh    # checks dashboard values are live and non-zero
./stop.sh      # stops server + demo
```
`SKIP_TESTS=1 ./start.sh` skips the unit tests. Run tests only: `mvn test`.

Real requests: use the form on the dashboard, or
`java -cp target/classes com.kvstore.Client put mykey myvalue`.
Traffic is labeled by source: `demo`, `dashboard`, `cli`.
