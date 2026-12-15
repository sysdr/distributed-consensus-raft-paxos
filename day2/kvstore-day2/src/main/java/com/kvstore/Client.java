package com.kvstore;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** CLI client: Client put|get|delete <key> [value]  (counted as source "cli"). */
public final class Client {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: Client put <key> <value> | Client get <key> | Client delete <key>");
            System.exit(1);
        }
        String op = args[0].toLowerCase();
        String key = args[1];
        String value = args.length > 2 ? args[2] : "";
        int port = App.envInt("DASHBOARD_PORT", 8081);
        String host = System.getenv().getOrDefault("DASHBOARD_HOST", "localhost");

        String body = "op=" + enc(op) + "&key=" + enc(key) + "&value=" + enc(value) + "&source=cli";
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://" + host + ":" + port + "/api/kv"))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("X-Source", "cli")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        System.out.println(resp.statusCode() + " " + resp.body());
        if (resp.statusCode() >= 500) {
            System.exit(1);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
