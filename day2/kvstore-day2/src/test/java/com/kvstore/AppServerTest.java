package com.kvstore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AppServerTest {

    private AppServer app;
    private final HttpClient http = HttpClient.newHttpClient();

    @Before
    public void setUp() throws Exception {
        app = new AppServer().start(0);
    }

    @After
    public void tearDown() {
        app.close();
    }

    private String get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + app.dashboardPort() + path)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + app.dashboardPort() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private long metric(String field) throws Exception {
        Matcher m = Pattern.compile("\"" + field + "\":(\\d+)").matcher(get("/api/metrics"));
        assertTrue("field " + field, m.find());
        return Long.parseLong(m.group(1));
    }

    @Test
    public void putGetDeleteRoundTrip() throws Exception {
        assertEquals(200, post("/api/kv", "op=put&key=k1&value=v1&source=test").statusCode());
        HttpResponse<String> got = post("/api/kv", "op=get&key=k1&source=test");
        assertEquals(200, got.statusCode());
        assertTrue(got.body(), got.body().contains("\"found\":\"v1\""));
        assertEquals(200, post("/api/kv", "op=delete&key=k1&source=test").statusCode());
        assertEquals(404, post("/api/kv", "op=get&key=k1&source=test").statusCode());
    }

    @Test
    public void blankKeyRejected() throws Exception {
        assertEquals(400, post("/api/kv", "op=put&key=&value=x&source=test").statusCode());
        assertEquals(1, app.metrics().errors());
    }

    @Test
    public void metricsReflectRealCalls() throws Exception {
        assertEquals(0, metric("total"));
        post("/api/kv", "op=put&key=a&value=1&source=test");
        post("/api/kv", "op=get&key=a&source=test");
        assertEquals(2, metric("total"));
        assertEquals(2, app.metrics().countForSource("test"));
    }

    @Test
    public void dashboardServesPage() throws Exception {
        assertTrue(get("/").contains("Live Dashboard"));
        assertTrue(get("/api/health").contains("UP"));
    }
}
