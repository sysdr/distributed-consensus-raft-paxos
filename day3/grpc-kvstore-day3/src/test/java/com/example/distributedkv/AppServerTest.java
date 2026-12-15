package com.example.distributedkv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.distributedkv.grpc.GetRequest;
import com.example.distributedkv.grpc.GetResponse;
import com.example.distributedkv.grpc.KeyValueStoreGrpc;
import com.example.distributedkv.grpc.PutRequest;
import com.example.distributedkv.metrics.MetricsInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;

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
    private ManagedChannel channel;
    private KeyValueStoreGrpc.KeyValueStoreBlockingStub stub;
    private final HttpClient http = HttpClient.newHttpClient();

    @Before
    public void setUp() throws Exception {
        app = new AppServer().start(0, 0);
        channel = ManagedChannelBuilder.forAddress("localhost", app.grpcPort())
                .usePlaintext().intercept(MetricsInterceptor.clientSource("test")).build();
        stub = KeyValueStoreGrpc.newBlockingStub(channel);
    }

    @After
    public void tearDown() {
        channel.shutdownNow();
        app.close();
    }

    private String get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + app.dashboardPort() + path)).build(),
                HttpResponse.BodyHandlers.ofString()).body();
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + app.dashboardPort() + path))
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private long metric(String field) throws Exception {
        Matcher m = Pattern.compile("\"" + field + "\":(\\d+)").matcher(get("/api/metrics"));
        assertTrue("field " + field, m.find());
        return Long.parseLong(m.group(1));
    }

    @Test
    public void putAndGetUpdateState() {
        assertTrue(stub.put(PutRequest.newBuilder().setKey("k1").setValue("v1").build()).getSuccess());
        GetResponse g = stub.get(GetRequest.newBuilder().setKey("k1").build());
        assertTrue(g.getFound());
        assertEquals("v1", g.getValue());
        assertEquals(1, app.metrics().storeSize());
    }

    @Test
    public void emptyKeyIsRejected() {
        try {
            stub.put(PutRequest.newBuilder().setKey("").setValue("x").build());
            org.junit.Assert.fail("expected INVALID_ARGUMENT");
        } catch (StatusRuntimeException e) {
            assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
        }
        assertEquals(1, app.metrics().errors());
    }

    @Test
    public void metricsReflectRealCalls() throws Exception {
        assertEquals(0, metric("total"));
        stub.put(PutRequest.newBuilder().setKey("a").setValue("1").build());
        stub.get(GetRequest.newBuilder().setKey("a").build());
        assertEquals(2, metric("total"));
        assertEquals(2, app.metrics().countForSource("test"));
        stub.put(PutRequest.newBuilder().setKey("b").setValue("2").build());
        assertEquals(3, metric("total"));
        assertEquals(2, metric("uniqueKeys"));
        assertEquals(2, metric("storeSize"));
    }

    @Test
    public void dashboardServesPageAndKvEndpoint() throws Exception {
        assertTrue(get("/").contains("Live Dashboard"));
        assertTrue(get("/api/health").contains("UP"));
        HttpResponse<String> ok = post("/api/kv", "op=put&key=Alice&value=hi");
        assertEquals(200, ok.statusCode());
        assertTrue(ok.body(), ok.body().contains("\"success\":true"));
        HttpResponse<String> got = post("/api/kv", "op=get&key=Alice");
        assertEquals(200, got.statusCode());
        assertTrue(got.body(), got.body().contains("\"found\":true"));
        assertEquals(400, post("/api/kv", "op=put&key=&value=x").statusCode());
        assertEquals(3, metric("total"));
        assertEquals(1, metric("errors"));
        assertEquals(3, app.metrics().countForSource("dashboard"));
    }
}
