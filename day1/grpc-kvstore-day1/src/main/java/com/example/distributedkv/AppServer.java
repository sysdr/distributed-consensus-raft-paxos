package com.example.distributedkv;

import com.example.distributedkv.metrics.Metrics;
import com.example.distributedkv.metrics.MetricsInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;
import io.grpc.ManagedChannelBuilder;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Runs the gRPC server and the HTTP dashboard together. Use port 0 for an ephemeral port. */
public final class AppServer implements AutoCloseable {

    private final Metrics metrics = new Metrics();
    private Server grpcServer;
    private DashboardServer dashboard;
    private ManagedChannel selfChannel;

    public AppServer start(int grpcPort, int dashboardPort) throws IOException {
        grpcServer = ServerBuilder.forPort(grpcPort)
                .addService(ServerInterceptors.intercept(new GreeterImpl(), new MetricsInterceptor(metrics)))
                .build()
                .start();
        metrics.putInfo("grpcPort", grpcServer.getPort());
        selfChannel = ManagedChannelBuilder.forAddress("localhost", grpcServer.getPort())
                .usePlaintext()
                .intercept(MetricsInterceptor.clientSource("dashboard"))
                .build();
        dashboard = new DashboardServer(metrics, selfChannel).start(dashboardPort);
        metrics.putInfo("dashboardPort", dashboard.port());
        return this;
    }

    public Metrics metrics() { return metrics; }
    public int grpcPort() { return grpcServer.getPort(); }
    public int dashboardPort() { return dashboard.port(); }

    public void blockUntilShutdown() throws InterruptedException {
        grpcServer.awaitTermination();
    }

    @Override
    public void close() {
        try {
            if (dashboard != null) {
                dashboard.stop();
            }
            if (selfChannel != null) {
                selfChannel.shutdownNow().awaitTermination(2, TimeUnit.SECONDS);
            }
            if (grpcServer != null) {
                grpcServer.shutdownNow().awaitTermination(2, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
