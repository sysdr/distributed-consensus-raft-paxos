package com.kvstore;

import java.util.logging.Logger;

/** Entry point: dashboard + KV API on DASHBOARD_PORT (default 8081). */
public final class App {

    private static final Logger logger = Logger.getLogger(App.class.getName());

    public static void main(String[] args) throws Exception {
        int dashboardPort = envInt("DASHBOARD_PORT", 8081);
        AppServer app = new AppServer().start(dashboardPort);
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
