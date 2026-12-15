# Day 3: Simulate RPC Calls and State Updates

Java 17 + Maven + gRPC. A `KeyValueStore` service (`Put`, `Get`) whose every RPC
updates an in-memory state machine and is recorded by a server interceptor on a
real-time web dashboard.

| Component | Where |
|-----------|-------|
| gRPC server | `localhost:50052` (`GRPC_PORT`) |
| Dashboard   | http://localhost:8082/ (`DASHBOARD_PORT`) |
| Demo traffic | `DemoLoad` (started by `start.sh`, `DEMO_RPS` loops/sec) |

## Run
```bash
./start.sh     # downloads JDK/Maven into .tools if missing, runs tests, starts everything
./verify.sh    # checks dashboard values are live and non-zero
./stop.sh      # stops server + demo
```
`SKIP_TESTS=1 ./start.sh` skips the unit tests. Run tests only: `mvn test`.

Real requests: use the Put/Get form on the dashboard, or
`java -cp "target/classes:target/lib/*" com.example.distributedkv.Client put mykey myvalue`.
The dashboard separates traffic by source: `demo`, `dashboard`, `cli`.
About 6% of demo calls use an empty key to produce `INVALID_ARGUMENT` errors, so the error
counter moves too.
