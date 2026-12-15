package com.kvstore;

import com.kvstore.metrics.Metrics;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/** HTTP dashboard + KV API for the single-node state machine. */
public final class DashboardServer {

    private final Metrics metrics;
    private final InstrumentedStore store;
    private HttpServer http;

    public DashboardServer(Metrics metrics, InstrumentedStore store) {
        this.metrics = metrics;
        this.store = store;
    }

    public DashboardServer start(int port) throws IOException {
        http = HttpServer.create(new InetSocketAddress(port), 0);
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "dashboard-http");
            t.setDaemon(true);
            return t;
        }));
        http.createContext("/", this::handleIndex);
        http.createContext("/api/health", ex -> send(ex, 200, "application/json", "{\"status\":\"UP\"}"));
        http.createContext("/api/metrics", ex -> send(ex, 200, "application/json", metrics.toJson()));
        http.createContext("/api/kv", this::handleKv);
        http.start();
        return this;
    }

    public int port() { return http.getAddress().getPort(); }

    public void stop() { http.stop(0); }

    private void handleIndex(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            send(ex, 404, "text/plain", "Not found");
            return;
        }
        try (InputStream in = DashboardServer.class.getResourceAsStream("/dashboard/index.html")) {
            if (in == null) {
                send(ex, 500, "text/plain", "dashboard resource missing");
                return;
            }
            send(ex, 200, "text/html; charset=utf-8", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** POST /api/kv  body: op=put|get|delete&key=...&value=...&source=dashboard */
    private void handleKv(HttpExchange ex) throws IOException {
        String raw = ex.getRequestURI().getRawQuery();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String op = first(param(body, "op"), param(raw, "op"), "");
        String key = first(param(body, "key"), param(raw, "key"), "");
        String value = first(param(body, "value"), param(raw, "value"), "");
        String source = first(param(body, "source"), param(raw, "source"), header(ex, "X-Source"), "dashboard");

        InstrumentedStore.Result result;
        switch (op.toLowerCase()) {
            case "put" -> result = store.put(key, value, source);
            case "get" -> result = store.get(key, source);
            case "delete" -> result = store.delete(key, source);
            default -> {
                send(ex, 400, "application/json",
                        "{\"status\":\"INVALID_ARGUMENT\",\"message\":\"op must be put, get or delete\"}");
                return;
            }
        }
        int code = switch (result.status()) {
            case "OK" -> 200;
            case "NOT_FOUND" -> 404;
            case "INVALID_ARGUMENT" -> 400;
            default -> 500;
        };
        send(ex, code, "application/json", result.toJson());
    }

    private static String header(HttpExchange ex, String name) {
        return ex.getRequestHeaders().getFirst(name);
    }

    private static String first(String... values) {
        for (String v : values) {
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        return values.length == 0 ? null : values[values.length - 1];
    }

    private static String param(String query, String key) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String k = eq < 0 ? pair : pair.substring(0, eq);
            if (k.equals(key)) {
                return eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, bytes.length);
        try (var os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
