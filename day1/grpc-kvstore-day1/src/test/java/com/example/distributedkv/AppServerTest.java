package com.example.distributedkv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.distributedkv.grpc.GreeterGrpc;
import com.example.distributedkv.grpc.HelloRequest;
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
    private GreeterGrpc.GreeterBlockingStub stub;
    private final HttpClient http = HttpClient.newHttpClient();

    @Before
    public void setUp() throws Exception {
        app = new AppServer().start(0, 0);
        channel = ManagedChannelBuilder.forAddress("localhost", app.grpcPort())
                .usePlaintext().intercept(MetricsInterceptor.clientSource("test")).build();
        stub = GreeterGrpc.newBlockingStub(channel);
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
    public void helloAndGoodbyeReplies() {
        HelloRequest req = HelloRequest.newBuilder().setName("World").build();
        assertEquals("Hello World", stub.sayHello(req).getMessage());
        assertEquals("Goodbye World", stub.sayGoodbye(req).getMessage());
    }

    @Test
    public void emptyNameIsRejected() {
        try {
            stub.sayHello(HelloRequest.newBuilder().setName("").build());
            org.junit.Assert.fail("expected INVALID_ARGUMENT");
        } catch (StatusRuntimeException e) {
            assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
        }
        assertEquals(1, app.metrics().errors());
    }

    @Test
    public void metricsReflectRealCalls() throws Exception {
        assertEquals(0, metric("total"));
        stub.sayHello(HelloRequest.newBuilder().setName("A").build());
        stub.sayGoodbye(HelloRequest.newBuilder().setName("B").build());
        assertEquals(2, metric("total"));
        assertEquals(2, app.metrics().countForSource("test"));
        stub.sayHello(HelloRequest.newBuilder().setName("C").build());
        assertEquals(3, metric("total"));
        assertEquals(3, metric("uniqueNames"));
    }

    @Test
    public void dashboardServesPageAndGreetEndpoint() throws Exception {
        assertTrue(get("/").contains("Live Dashboard"));
        assertTrue(get("/api/health").contains("UP"));
        HttpResponse<String> ok = post("/api/greet", "name=Alice");
        assertEquals(200, ok.statusCode());
        assertTrue(ok.body(), ok.body().contains("Hello Alice"));
        assertEquals(400, post("/api/greet", "name=").statusCode());
        assertEquals(3, metric("total"));
        assertEquals(1, metric("errors"));
        assertEquals(3, app.metrics().countForSource("dashboard"));
    }
}
