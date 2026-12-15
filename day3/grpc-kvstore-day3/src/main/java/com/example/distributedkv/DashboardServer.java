package com.example.distributedkv;

import com.example.distributedkv.grpc.GetRequest;
import com.example.distributedkv.grpc.GetResponse;
import com.example.distributedkv.grpc.KeyValueStoreGrpc;
import com.example.distributedkv.grpc.PutRequest;
import com.example.distributedkv.grpc.PutResponse;
import com.example.distributedkv.metrics.Metrics;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.grpc.Channel;
import io.grpc.StatusRuntimeException;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Tiny HTTP server: static dashboard, JSON metrics API and a Put/Get endpoint over real gRPC. */
public final class DashboardServer {

    private final Metrics metrics;
    private final KeyValueStoreGrpc.KeyValueStoreBlockingStub stub;
    private HttpServer http;

    public DashboardServer(Metrics metrics, Channel channel) {
        this.metrics = metrics;
        this.stub = KeyValueStoreGrpc.newBlockingStub(channel);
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

    /** POST /api/kv  body: op=put|get&key=...&value=...  -> real gRPC Put/Get. */
    private void handleKv(HttpExchange ex) throws IOException {
        String raw = ex.getRequestURI().getRawQuery();
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String op = first(param(body, "op"), param(raw, "op"), "put");
        String key = first(param(body, "key"), param(raw, "key"), "");
        String value = first(param(body, "value"), param(raw, "value"), "");
        try {
            if ("get".equalsIgnoreCase(op)) {
                GetResponse resp = stub.withDeadlineAfter(3, TimeUnit.SECONDS)
                        .get(GetRequest.newBuilder().setKey(key).build());
                send(ex, 200, "application/json",
                        "{\"op\":\"get\",\"key\":" + Metrics.quote(key)
                        + ",\"found\":" + resp.getFound()
                        + ",\"value\":" + Metrics.quote(resp.getValue()) + "}");
            } else {
                PutResponse resp = stub.withDeadlineAfter(3, TimeUnit.SECONDS)
                        .put(PutRequest.newBuilder().setKey(key).setValue(value).build());
                send(ex, 200, "application/json",
                        "{\"op\":\"put\",\"key\":" + Metrics.quote(key)
                        + ",\"value\":" + Metrics.quote(value)
                        + ",\"success\":" + resp.getSuccess() + "}");
            }
        } catch (StatusRuntimeException e) {
            send(ex, 400, "application/json", "{\"error\":" + Metrics.quote(
                    e.getStatus().getCode() + ": " + String.valueOf(e.getStatus().getDescription())) + "}");
        }
    }

    private static String first(String a, String b, String def) {
        if (a != null) return a;
        if (b != null) return b;
        return def;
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
