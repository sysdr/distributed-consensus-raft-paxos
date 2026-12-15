package com.example.distributedkv;

import java.util.logging.Logger;

/** Entry point: gRPC on GRPC_PORT (default 50052), dashboard on DASHBOARD_PORT (default 8082). */
public final class App {

    private static final Logger logger = Logger.getLogger(App.class.getName());

    public static void main(String[] args) throws Exception {
        int grpcPort = envInt("GRPC_PORT", 50052);
        int dashboardPort = envInt("DASHBOARD_PORT", 8082);
        AppServer app = new AppServer().start(grpcPort, dashboardPort);
        logger.info("gRPC server listening on " + app.grpcPort());
        logger.info("Dashboard available at http://localhost:" + app.dashboardPort() + "/");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.err.println("*** shutting down");
            app.close();
        }));
        app.blockUntilShutdown();
    }

    static int envInt(String key, int def) {
        String v = System.getenv(key);
        return v == null || v.isBlank() ? def : Integer.parseInt(v.trim());
    }
}
