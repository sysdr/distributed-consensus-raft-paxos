package com.kvstore;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Random;

/**
 * Demo traffic against the state-machine HTTP API (source "demo").
 * Mix of PUT/GET/DELETE; ~8% of ops use a blank key to produce INVALID_ARGUMENT.
 * Env: DASHBOARD_HOST, DASHBOARD_PORT, DEMO_RPS (default 4).
 */
public final class DemoLoad {

    private static final List<String> KEYS = List.of(
            "alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel",
            "india", "juliet", "kilo", "lima", "mike", "november", "oscar", "papa");
    private static final List<String> VALUES = List.of(
            "red", "green", "blue", "yellow", "purple", "orange", "cyan", "magenta");

    public static void main(String[] args) throws Exception {
        String host = System.getenv().getOrDefault("DASHBOARD_HOST", "localhost");
        int port = App.envInt("DASHBOARD_PORT", 8081);
        int rps = Math.max(1, App.envInt("DEMO_RPS", 4));
        String base = "http://" + host + ":" + port + "/api/kv";

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        Random rnd = new Random();
        long sent = 0;
        long failed = 0;
        long lastReport = System.currentTimeMillis();
        System.out.println("Demo load started -> " + base + " (" + rps + " ops/s)");

        while (!Thread.currentThread().isInterrupted()) {
            boolean bad = rnd.nextInt(100) < 8;
            String key = bad ? "" : KEYS.get(rnd.nextInt(KEYS.size()));
            String value = VALUES.get(rnd.nextInt(VALUES.size()));
            int roll = rnd.nextInt(100);
            String op = roll < 50 ? "put" : (roll < 80 ? "get" : "delete");
            String body = "op=" + enc(op) + "&key=" + enc(key) + "&value=" + enc(value) + "&source=demo";
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(base))
                        .timeout(Duration.ofSeconds(3))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("X-Source", "demo")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 500) {
                    failed++;
                } else {
                    sent++;
                }
            } catch (Exception e) {
                failed++;
                if (System.currentTimeMillis() - lastReport > 2000) {
                    System.err.println("demo: " + e.getMessage());
                }
            }
            long now = System.currentTimeMillis();
            if (now - lastReport >= 10_000) {
                System.out.println("demo: ok=" + sent + " failed=" + failed);
                lastReport = now;
            }
            Thread.sleep(Math.max(1, 1000 / rps + rnd.nextInt(80) - 40));
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
