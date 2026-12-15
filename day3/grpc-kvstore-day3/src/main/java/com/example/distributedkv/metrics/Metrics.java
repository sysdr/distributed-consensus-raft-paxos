package com.example.distributedkv.metrics;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Thread-safe, in-memory metrics collector for every RPC served. */
public final class Metrics {

    public record Event(long timestampMillis, String method, String name, String source,
                        String status, double latencyMs) { }

    private static final int LATENCY_WINDOW = 1024;
    private static final int HISTORY_SECONDS = 60;
    private static final int RECENT_EVENTS = 15;
    private static final int MAX_UNIQUE_KEYS = 10_000;

    private final long startMillis = System.currentTimeMillis();
    private final double[] latencies = new double[LATENCY_WINDOW];
    private int latencyCount = 0;
    private long latencySeq = 0;
    private double latencySum = 0;
    private double latencyMax = 0;

    private long total = 0;
    private long success = 0;
    private long errors = 0;
    private volatile int storeSize = 0;

    private final Map<String, Long> byMethod = new TreeMap<>();
    private final Map<String, Long> bySource = new TreeMap<>();
    private final Map<String, Long> byStatus = new TreeMap<>();
    private final Set<String> uniqueKeys = new HashSet<>();
    private final ArrayDeque<Event> recent = new ArrayDeque<>();
    private final Map<String, Long> info = new LinkedHashMap<>();

    private final long[] bucketSecond = new long[HISTORY_SECONDS];
    private final long[] bucketCount = new long[HISTORY_SECONDS];

    public synchronized void putInfo(String key, long value) {
        info.put(key, value);
    }

    public synchronized void setStoreSize(int size) {
        storeSize = size;
    }

    public synchronized int storeSize() {
        return storeSize;
    }

    public synchronized void record(String method, String name, String source, String status,
                                    double latencyMs) {
        long now = System.currentTimeMillis();
        total++;
        if ("OK".equals(status)) {
            success++;
        } else {
            errors++;
        }
        byMethod.merge(method, 1L, Long::sum);
        bySource.merge(source, 1L, Long::sum);
        byStatus.merge(status, 1L, Long::sum);
        if (name != null && !name.isBlank() && uniqueKeys.size() < MAX_UNIQUE_KEYS) {
            uniqueKeys.add(name);
        }
        latencies[(int) (latencySeq++ % LATENCY_WINDOW)] = latencyMs;
        latencyCount = Math.min(latencyCount + 1, LATENCY_WINDOW);
        latencySum += latencyMs;
        latencyMax = Math.max(latencyMax, latencyMs);

        long sec = now / 1000;
        int idx = (int) (sec % HISTORY_SECONDS);
        if (bucketSecond[idx] != sec) {
            bucketSecond[idx] = sec;
            bucketCount[idx] = 0;
        }
        bucketCount[idx]++;

        recent.addFirst(new Event(now, method, name == null ? "" : name, source, status, latencyMs));
        while (recent.size() > RECENT_EVENTS) {
            recent.removeLast();
        }
    }

    public synchronized long total() { return total; }
    public synchronized long success() { return success; }
    public synchronized long errors() { return errors; }
    public synchronized long countForMethod(String m) { return byMethod.getOrDefault(m, 0L); }
    public synchronized long countForSource(String s) { return bySource.getOrDefault(s, 0L); }

    public synchronized double percentile(double p) {
        if (latencyCount == 0) {
            return 0;
        }
        double[] copy = Arrays.copyOf(latencies, latencyCount);
        Arrays.sort(copy);
        int idx = (int) Math.ceil(p * copy.length) - 1;
        return copy[Math.max(0, Math.min(copy.length - 1, idx))];
    }

    /** Requests/second averaged over the last 10 seconds. */
    public synchronized double requestsPerSecond() {
        long nowSec = System.currentTimeMillis() / 1000;
        long sum = 0;
        for (int i = 0; i < 10; i++) {
            sum += countAt(nowSec - i);
        }
        return sum / 10.0;
    }

    private long countAt(long sec) {
        int idx = (int) (sec % HISTORY_SECONDS);
        return bucketSecond[idx] == sec ? bucketCount[idx] : 0;
    }

    public synchronized String toJson() {
        long nowMs = System.currentTimeMillis();
        long nowSec = nowMs / 1000;
        StringBuilder sb = new StringBuilder(2048);
        sb.append('{');
        sb.append("\"now\":").append(nowMs);
        sb.append(",\"uptimeSeconds\":").append((nowMs - startMillis) / 1000);
        sb.append(",\"total\":").append(total);
        sb.append(",\"success\":").append(success);
        sb.append(",\"errors\":").append(errors);
        sb.append(",\"successRate\":").append(fmt(total == 0 ? 0 : 100.0 * success / total));
        sb.append(",\"rps\":").append(fmt(requestsPerSecond()));
        sb.append(",\"avgLatencyMs\":").append(fmt(total == 0 ? 0 : latencySum / total));
        sb.append(",\"p50LatencyMs\":").append(fmt(percentile(0.50)));
        sb.append(",\"p95LatencyMs\":").append(fmt(percentile(0.95)));
        sb.append(",\"p99LatencyMs\":").append(fmt(percentile(0.99)));
        sb.append(",\"maxLatencyMs\":").append(fmt(latencyMax));
        sb.append(",\"uniqueKeys\":").append(uniqueKeys.size());
        sb.append(",\"storeSize\":").append(storeSize);
        sb.append(",\"byMethod\":").append(mapJson(byMethod));
        sb.append(",\"bySource\":").append(mapJson(bySource));
        sb.append(",\"byStatus\":").append(mapJson(byStatus));
        sb.append(",\"info\":").append(mapJson(info));
        sb.append(",\"history\":[");
        for (int i = HISTORY_SECONDS - 1; i >= 0; i--) {
            sb.append(countAt(nowSec - i));
            if (i > 0) {
                sb.append(',');
            }
        }
        sb.append("],\"recent\":[");
        Iterator<Event> it = recent.iterator();
        while (it.hasNext()) {
            Event e = it.next();
            sb.append("{\"ts\":").append(e.timestampMillis())
              .append(",\"method\":").append(quote(e.method()))
              .append(",\"name\":").append(quote(e.name()))
              .append(",\"source\":").append(quote(e.source()))
              .append(",\"status\":").append(quote(e.status()))
              .append(",\"latencyMs\":").append(fmt(e.latencyMs())).append('}');
            if (it.hasNext()) {
                sb.append(',');
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String mapJson(Map<String, Long> m) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Long> e : m.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(quote(e.getKey())).append(':').append(e.getValue());
        }
        return sb.append('}').toString();
    }

    private static String fmt(double d) {
        return String.format(java.util.Locale.ROOT, "%.3f", d);
    }

    public static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
