package com.alex.test.network;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestGateTest {

    @Test
    void firstRequestStartsAtOnce() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        assertEquals(1, gate.offer("a", 1, 100));
    }

    @Test
    void aFloodKeepsOnlyTheNewestWaiting() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        assertEquals(0, gate.offer("a", 0, 100));
        for (int i = 1; i <= 1000; i++) assertNull(gate.offer("a", i, 100));
        gate.done("a", gate.turn("a"));
        assertTrue(gate.due(104).isEmpty(), "the wait between pages still runs");
        List<Map.Entry<String, Integer>> due = gate.due(105);
        assertEquals(1, due.size());
        assertEquals(1000, due.get(0).getValue());
        assertTrue(gate.due(200).isEmpty(), "the newest one is in flight; nothing else waits");
    }

    @Test
    void nothingStartsWhileOneIsInFlight() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        assertNull(gate.offer("a", 2, 150));
        assertTrue(gate.due(150).isEmpty());
        gate.done("a", gate.turn("a"));
        assertEquals(2, gate.due(151).get(0).getValue());
    }

    @Test
    void aSlowFlipIsAnsweredAtOnce() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        gate.done("a", gate.turn("a"));
        assertEquals(2, gate.offer("a", 2, 105));
    }

    @Test
    void playersDoNotWaitForEachOther() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        assertEquals(1, gate.offer("a", 1, 100));
        assertEquals(2, gate.offer("b", 2, 100));
    }

    @Test
    void aLostAnswerIsLetGo() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        assertNull(gate.offer("a", 2, 101));
        assertTrue(gate.due(299).isEmpty());
        assertEquals(2, gate.due(300).get(0).getValue());
    }

    @Test
    void finishedAskersAreForgotten() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        gate.done("a", gate.turn("a"));
        gate.due(104);
        assertEquals(1, gate.size(), "kept until the wait is over");
        gate.due(105);
        assertEquals(0, gate.size());
        gate.offer("b", 1, 100);
        gate.forget("b");
        assertEquals(0, gate.size());
    }

    @Test
    void askingAgainRightAfterTheAnswerStillWaits() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        gate.done("a", gate.turn("a"));
        assertNull(gate.offer("a", 2, 101));
        assertEquals(2, gate.due(105).get(0).getValue());
    }

    @Test
    void aLateAnswerDoesNotEndTheNextTurn() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        long first = gate.turn("a");
        assertNull(gate.offer("a", 2, 101));
        assertEquals(2, gate.due(300).get(0).getValue(), "the first one is given up on");
        assertNull(gate.offer("a", 3, 310));
        gate.done("a", first);
        assertTrue(gate.due(311).isEmpty(), "request 2 is still in flight");
        gate.done("a", gate.turn("a"));
        assertEquals(3, gate.due(312).get(0).getValue());
    }

    @Test
    void aTurnIsNotReusedAfterTheAskerIsForgotten() {
        RequestGate<String, Integer> gate = new RequestGate<>(5, 200);
        gate.offer("a", 1, 100);
        long before = gate.turn("a");
        gate.forget("a");
        gate.offer("a", 2, 100);
        assertNull(gate.offer("a", 3, 200));
        gate.done("a", before);
        assertTrue(gate.due(201).isEmpty(), "the old answer does not free the new turn");
    }
}
