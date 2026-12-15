package com.example.distributedkv;

import com.example.distributedkv.grpc.GetRequest;
import com.example.distributedkv.grpc.GetResponse;
import com.example.distributedkv.grpc.KeyValueStoreGrpc;
import com.example.distributedkv.grpc.PutRequest;
import com.example.distributedkv.grpc.PutResponse;
import com.example.distributedkv.metrics.Metrics;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;

import java.util.HashMap;
import java.util.Map;

/**
 * gRPC KeyValueStore implementation: in-memory state machine updated via RPC.
 * Blank keys are rejected with INVALID_ARGUMENT so the error counter moves.
 */
public class KeyValueStoreService extends KeyValueStoreGrpc.KeyValueStoreImplBase {

    private final Map<String, String> store = new HashMap<>();
    private final Metrics metrics;
    private final Object lock = new Object();

    public KeyValueStoreService(Metrics metrics) {
        this.metrics = metrics;
    }

    @Override
    public void put(PutRequest request, StreamObserver<PutResponse> responseObserver) {
        if (request.getKey().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("key must not be empty").asRuntimeException());
            return;
        }
        synchronized (lock) {
            store.put(request.getKey(), request.getValue());
            metrics.setStoreSize(store.size());
        }
        responseObserver.onNext(PutResponse.newBuilder().setSuccess(true).build());
        responseObserver.onCompleted();
    }

    @Override
    public void get(GetRequest request, StreamObserver<GetResponse> responseObserver) {
        if (request.getKey().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("key must not be empty").asRuntimeException());
            return;
        }
        String value;
        synchronized (lock) {
            value = store.get(request.getKey());
            metrics.setStoreSize(store.size());
        }
        GetResponse.Builder b = GetResponse.newBuilder();
        if (value != null) {
            b.setValue(value).setFound(true);
        } else {
            b.setFound(false);
        }
        responseObserver.onNext(b.build());
        responseObserver.onCompleted();
    }

    public synchronized int size() {
        synchronized (lock) {
            return store.size();
        }
    }
}
