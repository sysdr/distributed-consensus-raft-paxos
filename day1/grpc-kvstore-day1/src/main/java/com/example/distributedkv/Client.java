package com.example.distributedkv;

import com.example.distributedkv.grpc.GreeterGrpc;
import com.example.distributedkv.grpc.HelloReply;
import com.example.distributedkv.grpc.HelloRequest;
import com.example.distributedkv.metrics.MetricsInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

import java.util.concurrent.TimeUnit;

/** Command-line client:  Client <name>   (env GRPC_HOST / GRPC_PORT). Counted as source "cli". */
public final class Client {

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Usage: Client <name>");
            System.exit(1);
        }
        String host = System.getenv().getOrDefault("GRPC_HOST", "localhost");
        int port = App.envInt("GRPC_PORT", 50051);
        ManagedChannel channel = ManagedChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .intercept(MetricsInterceptor.clientSource("cli"))
                .build();
        try {
            GreeterGrpc.GreeterBlockingStub stub = GreeterGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(5, TimeUnit.SECONDS);
            HelloRequest req = HelloRequest.newBuilder().setName(args[0]).build();
            HelloReply hello = stub.sayHello(req);
            System.out.println("Received from server (Hello): " + hello.getMessage());
            HelloReply bye = GreeterGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(5, TimeUnit.SECONDS).sayGoodbye(req);
            System.out.println("Received from server (Goodbye): " + bye.getMessage());
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
