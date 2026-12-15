package com.example.distributedkv;

import com.example.distributedkv.grpc.GreeterGrpc;
import com.example.distributedkv.grpc.HelloReply;
import com.example.distributedkv.grpc.HelloRequest;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;

/** gRPC service implementation. Rejects blank names with INVALID_ARGUMENT. */
public class GreeterImpl extends GreeterGrpc.GreeterImplBase {

    @Override
    public void sayHello(HelloRequest req, StreamObserver<HelloReply> out) {
        reply("Hello ", req, out);
    }

    @Override
    public void sayGoodbye(HelloRequest req, StreamObserver<HelloReply> out) {
        reply("Goodbye ", req, out);
    }

    private static void reply(String prefix, HelloRequest req, StreamObserver<HelloReply> out) {
        if (req.getName().isBlank()) {
            out.onError(Status.INVALID_ARGUMENT.withDescription("name must not be empty").asRuntimeException());
            return;
        }
        out.onNext(HelloReply.newBuilder().setMessage(prefix + req.getName()).build());
        out.onCompleted();
    }
}
