package com.kvstore.statemachine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Optional;
import org.junit.Before;
import org.junit.Test;

public class StateMachineTest {

    private StateMachine stateMachine;

    @Before
    public void setUp() {
        stateMachine = new StateMachine();
    }

    @Test
    public void putAndGet() {
        stateMachine.put("key1", "value1");
        Optional<String> result = stateMachine.get("key1");
        assertTrue(result.isPresent());
        assertEquals("value1", result.get());
    }

    @Test
    public void getNonExistentKey() {
        assertFalse(stateMachine.get("nonexistent").isPresent());
    }

    @Test
    public void putUpdatesExistingKey() {
        stateMachine.put("key1", "value1");
        stateMachine.put("key1", "newValue1");
        assertEquals("newValue1", stateMachine.get("key1").get());
    }

    @Test
    public void sizeAndClear() {
        assertEquals(0, stateMachine.size());
        stateMachine.put("key1", "value1");
        stateMachine.put("key2", "value2");
        assertEquals(2, stateMachine.size());
        stateMachine.clear();
        assertEquals(0, stateMachine.size());
    }

    @Test
    public void deleteExistingAndMissing() {
        stateMachine.put("key1", "value1");
        assertTrue(stateMachine.delete("key1"));
        assertFalse(stateMachine.delete("key1"));
    }

    @Test(expected = NullPointerException.class)
    public void putNullKeyThrows() {
        stateMachine.put(null, "value");
    }

    @Test(expected = NullPointerException.class)
    public void putNullValueThrows() {
        stateMachine.put("key", null);
    }

    @Test(expected = NullPointerException.class)
    public void getNullKeyThrows() {
        stateMachine.get(null);
    }

    @Test(expected = NullPointerException.class)
    public void deleteNullKeyThrows() {
        stateMachine.delete(null);
    }
}
