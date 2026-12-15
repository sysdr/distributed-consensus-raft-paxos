package com.example.distributedkv;

import com.example.distributedkv.grpc.GreeterGrpc;
import com.example.distributedkv.grpc.HelloRequest;
import com.example.distributedkv.metrics.MetricsInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;

import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * Demo traffic generator. Continuously sends SayHello/SayGoodbye calls (source "demo") so the
 * dashboard always shows live numbers. About 6% of calls use an empty name to produce
 * INVALID_ARGUMENT errors. Env: GRPC_HOST, GRPC_PORT, DEMO_RPS (loops per second, default 4).
 */
public final class DemoLoad {

    private static final List<String> NAMES = List.of(
            "Alice", "Bob", "Carol", "Dave", "Erin", "Frank", "Grace", "Heidi",
            "Ivan", "Judy", "Mallory", "Niaj", "Olivia", "Peggy", "Rupert", "Sybil");

    public static void main(String[] args) throws Exception {
        String host = System.getenv().getOrDefault("GRPC_HOST", "localhost");
        int port = App.envInt("GRPC_PORT", 50051);
        int rps = Math.max(1, App.envInt("DEMO_RPS", 4));

        ManagedChannel channel = ManagedChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .intercept(MetricsInterceptor.clientSource("demo"))
                .build();
        Runtime.getRuntime().addShutdownHook(new Thread(channel::shutdownNow));
        GreeterGrpc.GreeterBlockingStub stub = GreeterGrpc.newBlockingStub(channel);
        Random rnd = new Random();
        long sent = 0;
        long failed = 0;
        long lastReport = System.currentTimeMillis();
        System.out.println("Demo load started -> " + host + ":" + port + " (" + rps + " loops/s)");

        while (!Thread.currentThread().isInterrupted()) {
            String name = rnd.nextInt(100) < 6 ? "" : NAMES.get(rnd.nextInt(NAMES.size()));
            HelloRequest req = HelloRequest.newBuilder().setName(name).build();
            try {
                stub.withDeadlineAfter(3, TimeUnit.SECONDS).sayHello(req);
                sent++;
                if (rnd.nextBoolean()) {
                    stub.withDeadlineAfter(3, TimeUnit.SECONDS).sayGoodbye(req);
                    sent++;
                }
            } catch (StatusRuntimeException e) {
                failed++;
                if (e.getStatus().getCode() != io.grpc.Status.Code.INVALID_ARGUMENT
                        && System.currentTimeMillis() - lastReport > 2000) {
                    System.err.println("demo: " + e.getStatus());
                }
            }
            long now = System.currentTimeMillis();
            if (now - lastReport >= 10_000) {
                System.out.println("demo: ok=" + sent + " rejected/failed=" + failed);
                lastReport = now;
            }
            Thread.sleep(Math.max(1, 1000 / rps + rnd.nextInt(80) - 40));
        }
    }
}
