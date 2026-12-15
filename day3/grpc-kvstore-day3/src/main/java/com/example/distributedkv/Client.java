package com.example.distributedkv;

import com.example.distributedkv.grpc.GetRequest;
import com.example.distributedkv.grpc.GetResponse;
import com.example.distributedkv.grpc.KeyValueStoreGrpc;
import com.example.distributedkv.grpc.PutRequest;
import com.example.distributedkv.grpc.PutResponse;
import com.example.distributedkv.metrics.MetricsInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;

import java.util.concurrent.TimeUnit;

/**
 * CLI client counted as source "cli".
 * Usage: Client put <key> <value> | Client get <key>
 * Env: GRPC_HOST / GRPC_PORT.
 */
public final class Client {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: Client put <key> <value> | Client get <key>");
            System.exit(1);
        }
        String host = System.getenv().getOrDefault("GRPC_HOST", "localhost");
        int port = App.envInt("GRPC_PORT", 50052);
        ManagedChannel channel = ManagedChannelBuilder.forAddress(host, port)
                .usePlaintext()
                .intercept(MetricsInterceptor.clientSource("cli"))
                .build();
        try {
            KeyValueStoreGrpc.KeyValueStoreBlockingStub stub = KeyValueStoreGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(5, TimeUnit.SECONDS);
            String op = args[0].toLowerCase();
            if ("put".equals(op)) {
                if (args.length < 3) {
                    System.err.println("Usage: Client put <key> <value>");
                    System.exit(1);
                }
                PutResponse r = stub.put(PutRequest.newBuilder().setKey(args[1]).setValue(args[2]).build());
                System.out.println("PUT success=" + r.getSuccess() + " key=" + args[1] + " value=" + args[2]);
            } else if ("get".equals(op)) {
                GetResponse r = stub.get(GetRequest.newBuilder().setKey(args[1]).build());
                if (r.getFound()) {
                    System.out.println("GET key=" + args[1] + " value=" + r.getValue());
                } else {
                    System.out.println("GET key=" + args[1] + " not found");
                }
            } else {
                // Convenience: single arg treated as put key=arg value=arg (startup check)
                PutResponse r = stub.put(PutRequest.newBuilder().setKey(args[0]).setValue(args[1]).build());
                System.out.println("PUT success=" + r.getSuccess());
                GetResponse g = stub.get(GetRequest.newBuilder().setKey(args[0]).build());
                System.out.println("GET found=" + g.getFound() + " value=" + g.getValue());
            }
        } finally {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
