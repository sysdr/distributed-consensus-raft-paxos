package com.kvstore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.kvstore.metrics.Metrics;
import org.junit.Test;

public class MetricsTest {

    @Test
    public void startsAtZero() {
        Metrics m = new Metrics();
        assertEquals(0, m.total());
        assertEquals(0.0, m.requestsPerSecond(), 0.0001);
    }

    @Test
    public void countsSuccessAndErrors() {
        Metrics m = new Metrics();
        m.record("PUT", "alpha", "demo", "OK", 1.0);
        m.record("GET", "bravo", "cli", "OK", 3.0);
        m.record("GET", "", "demo", "INVALID_ARGUMENT", 2.0);
        assertEquals(3, m.total());
        assertEquals(2, m.success());
        assertEquals(1, m.errors());
        assertEquals(2, m.countForMethod("GET"));
        assertEquals(2, m.countForSource("demo"));
        assertTrue(m.requestsPerSecond() > 0);
    }

    @Test
    public void jsonContainsExpectedFields() {
        Metrics m = new Metrics();
        m.setStoreSize(2);
        m.record("PUT", "a\"b", "demo", "OK", 1.5);
        String json = m.toJson();
        assertTrue(json, json.contains("\"total\":1"));
        assertTrue(json, json.contains("\"storeSize\":2"));
        assertTrue(json, json.contains("a\\\"b"));
        assertTrue(json, json.contains("\"history\":["));
    }
}
