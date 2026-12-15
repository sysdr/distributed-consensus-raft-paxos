package com.example.distributedkv.metrics;

import com.example.distributedkv.grpc.GetRequest;
import com.example.distributedkv.grpc.PutRequest;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingServerCall;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.grpc.stub.MetadataUtils;

import java.util.concurrent.atomic.AtomicReference;

/** Server interceptor that records every RPC (method, key, caller, status, latency). */
public final class MetricsInterceptor implements ServerInterceptor {

    public static final Metadata.Key<String> SOURCE_KEY =
            Metadata.Key.of("x-source", Metadata.ASCII_STRING_MARSHALLER);

    private final Metrics metrics;

    public MetricsInterceptor(Metrics metrics) {
        this.metrics = metrics;
    }

    /** Client-side helper: tags every outgoing call with who made it (demo, dashboard, cli). */
    public static ClientInterceptor clientSource(String source) {
        Metadata md = new Metadata();
        md.put(SOURCE_KEY, source);
        return MetadataUtils.newAttachHeadersInterceptor(md);
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call, Metadata headers, ServerCallHandler<ReqT, RespT> next) {
        final long start = System.nanoTime();
        final String source = headers.get(SOURCE_KEY) == null ? "external" : headers.get(SOURCE_KEY);
        final String method = call.getMethodDescriptor().getBareMethodName();
        final AtomicReference<String> key = new AtomicReference<>("");

        ServerCall<ReqT, RespT> wrapped = new ForwardingServerCall.SimpleForwardingServerCall<>(call) {
            @Override
            public void close(Status status, Metadata trailers) {
                double ms = (System.nanoTime() - start) / 1_000_000.0;
                metrics.record(method, key.get(), source, status.getCode().name(), ms);
                super.close(status, trailers);
            }
        };

        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(
                next.startCall(wrapped, headers)) {
            @Override
            public void onMessage(ReqT message) {
                if (message instanceof PutRequest r) {
                    key.set(r.getKey());
                } else if (message instanceof GetRequest r) {
                    key.set(r.getKey());
                }
                super.onMessage(message);
            }
        };
    }
}
