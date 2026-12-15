package com.kvstore.statemachine;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Single-node state machine for a key-value store.
 * Holds data in memory and supports PUT, GET and DELETE.
 */
public class StateMachine {

    private final Map<String, String> store = new HashMap<>();

    public void put(String key, String value) {
        if (key == null || value == null) {
            throw new NullPointerException("Key and value cannot be null.");
        }
        store.put(key, value);
    }

    public Optional<String> get(String key) {
        if (key == null) {
            throw new NullPointerException("Key cannot be null.");
        }
        return Optional.ofNullable(store.get(key));
    }

    public boolean delete(String key) {
        if (key == null) {
            throw new NullPointerException("Key cannot be null.");
        }
        return store.remove(key) != null;
    }

    public int size() {
        return store.size();
    }

    public void clear() {
        store.clear();
    }
}
