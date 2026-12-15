# Day 1: gRPC service with a live metrics dashboard

Java 17 + Maven + gRPC. A `Greeter` service (`SayHello`, `SayGoodbye`) with every RPC
recorded by a server interceptor and shown on a real-time web dashboard.

| Component | Where |
|-----------|-------|
| gRPC server | `localhost:50051` (`GRPC_PORT`) |
| Dashboard   | http://localhost:8080/ (`DASHBOARD_PORT`) |
| Demo traffic | `DemoLoad` (started by `start.sh`, `DEMO_RPS` loops/sec) |

## Run
```bash
./start.sh     # downloads JDK/Maven into .tools if missing, runs tests, starts everything
./verify.sh    # checks dashboard values are live and non-zero
./stop.sh      # stops server + demo
```
`SKIP_TESTS=1 ./start.sh` skips the unit tests. Run tests only: `mvn test`.

Real requests: use the "Send a real request" form on the dashboard, or
`java -cp "target/classes:target/lib/*" com.example.distributedkv.Client Alice`.
The dashboard separates traffic by source: `demo`, `dashboard`, `cli`.
About 6% of demo calls use an empty name to produce `INVALID_ARGUMENT` errors, so the error
counter moves too.
