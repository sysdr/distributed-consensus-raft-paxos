package com.example.distributedkv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.distributedkv.metrics.Metrics;
import org.junit.Test;

public class MetricsTest {

    @Test
    public void startsAtZero() {
        Metrics m = new Metrics();
        assertEquals(0, m.total());
        assertEquals(0.0, m.requestsPerSecond(), 0.0001);
        assertEquals(0.0, m.percentile(0.95), 0.0001);
    }

    @Test
    public void countsSuccessAndErrors() {
        Metrics m = new Metrics();
        m.record("SayHello", "Alice", "demo", "OK", 1.0);
        m.record("SayGoodbye", "Bob", "cli", "OK", 3.0);
        m.record("SayHello", "", "demo", "INVALID_ARGUMENT", 2.0);
        assertEquals(3, m.total());
        assertEquals(2, m.success());
        assertEquals(1, m.errors());
        assertEquals(2, m.countForMethod("SayHello"));
        assertEquals(2, m.countForSource("demo"));
        assertEquals(3.0, m.percentile(1.0), 0.0001);
        assertTrue(m.requestsPerSecond() > 0);
    }

    @Test
    public void jsonContainsExpectedFields() {
        Metrics m = new Metrics();
        m.record("SayHello", "Al\"ice", "demo", "OK", 1.5);
        String json = m.toJson();
        assertTrue(json, json.contains("\"total\":1"));
        assertTrue(json, json.contains("\"avgLatencyMs\":1.500"));
        assertTrue(json, json.contains("Al\\\"ice"));
        assertTrue(json, json.contains("\"history\":["));
    }
}
