package com.kvstore;

import com.kvstore.metrics.Metrics;

import java.io.IOException;

/** Runs the instrumented state machine behind the HTTP dashboard. */
public final class AppServer implements AutoCloseable {

    private final Metrics metrics = new Metrics();
    private final InstrumentedStore store = new InstrumentedStore(metrics);
    private DashboardServer dashboard;

    public AppServer start(int dashboardPort) throws IOException {
        dashboard = new DashboardServer(metrics, store).start(dashboardPort);
        metrics.putInfo("dashboardPort", dashboard.port());
        return this;
    }

    public Metrics metrics() { return metrics; }
    public InstrumentedStore store() { return store; }
    public int dashboardPort() { return dashboard.port(); }

    public void blockUntilShutdown() throws InterruptedException {
        Thread.currentThread().join();
    }

    @Override
    public void close() {
        if (dashboard != null) {
            dashboard.stop();
        }
    }
}
