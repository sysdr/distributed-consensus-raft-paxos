package com.kvstore;

import com.kvstore.metrics.Metrics;
import com.kvstore.statemachine.StateMachine;

import java.util.Optional;

/** Applies StateMachine ops while recording latency/status into Metrics. */
public final class InstrumentedStore {

    private final StateMachine sm = new StateMachine();
    private final Metrics metrics;
    private final Object lock = new Object();

    public InstrumentedStore(Metrics metrics) {
        this.metrics = metrics;
    }

    public Result put(String key, String value, String source) {
        long start = System.nanoTime();
        String status = "OK";
        String message = "ok";
        try {
            if (key == null || key.isBlank() || value == null) {
                status = "INVALID_ARGUMENT";
                message = "key and value are required";
            } else {
                synchronized (lock) {
                    sm.put(key, value);
                    metrics.setStoreSize(sm.size());
                }
                message = "stored";
            }
        } catch (RuntimeException e) {
            status = "ERROR";
            message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        metrics.record("PUT", key == null ? "" : key, source, status, ms);
        return new Result(status, message, key, value, null, false);
    }

    public Result get(String key, String source) {
        long start = System.nanoTime();
        String status = "OK";
        String message = "ok";
        String found = null;
        boolean present = false;
        try {
            if (key == null || key.isBlank()) {
                status = "INVALID_ARGUMENT";
                message = "key is required";
            } else {
                Optional<String> v;
                synchronized (lock) {
                    v = sm.get(key);
                    metrics.setStoreSize(sm.size());
                }
                present = v.isPresent();
                found = v.orElse(null);
                if (!present) {
                    status = "NOT_FOUND";
                    message = "key not found";
                }
            }
        } catch (RuntimeException e) {
            status = "ERROR";
            message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        metrics.record("GET", key == null ? "" : key, source, status, ms);
        return new Result(status, message, key, found, found, present);
    }

    public Result delete(String key, String source) {
        long start = System.nanoTime();
        String status = "OK";
        String message = "ok";
        boolean removed = false;
        try {
            if (key == null || key.isBlank()) {
                status = "INVALID_ARGUMENT";
                message = "key is required";
            } else {
                synchronized (lock) {
                    removed = sm.delete(key);
                    metrics.setStoreSize(sm.size());
                }
                if (!removed) {
                    status = "NOT_FOUND";
                    message = "key not found";
                } else {
                    message = "deleted";
                }
            }
        } catch (RuntimeException e) {
            status = "ERROR";
            message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        metrics.record("DELETE", key == null ? "" : key, source, status, ms);
        return new Result(status, message, key, null, null, removed);
    }

    public int size() {
        synchronized (lock) {
            return sm.size();
        }
    }

    public record Result(String status, String message, String key, String value,
                         String foundValue, boolean flag) {
        public boolean ok() {
            return "OK".equals(status);
        }

        public String toJson() {
            StringBuilder sb = new StringBuilder("{");
            sb.append("\"status\":").append(Metrics.quote(status));
            sb.append(",\"message\":").append(Metrics.quote(message == null ? "" : message));
            sb.append(",\"key\":").append(Metrics.quote(key == null ? "" : key));
            if (value != null) {
                sb.append(",\"value\":").append(Metrics.quote(value));
            }
            if (foundValue != null) {
                sb.append(",\"found\":").append(Metrics.quote(foundValue));
            }
            sb.append(",\"flag\":").append(flag);
            sb.append('}');
            return sb.toString();
        }
    }
}
