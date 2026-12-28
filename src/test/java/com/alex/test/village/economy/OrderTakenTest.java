package com.alex.test.village.economy;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * When a player's order counts as taken out of storage. It used to be "ready minus what lies there": a storage room that
 * was not back yet after loading, or whose door was off, closed every ready order.
 */
class OrderTakenTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final int LOOK = 40;
    private static final String BEEF = "beef";

    private final OrderTaken taken = new OrderTaken();
    private long now = 1000;

    private int look(Set<UUID> rooms, int ready, int stored) {
        return look(rooms, true, ready, stored);
    }

    private int look(Set<UUID> rooms, boolean whole, int ready, int stored) {
        now += LOOK;
        taken.look(rooms, whole, now);
        return taken.taken(BEEF, ready, stored);
    }

    @Test
    void whatLeavesStorageIsTaken() {
        look(Set.of(A), 8, 8);
        assertEquals(5, look(Set.of(A), 8, 3));
        assertEquals(0, look(Set.of(A), 3, 3), "told once");
        assertEquals(3, look(Set.of(A), 3, 0));
    }

    @Test
    void aFirstLookTakesNothing() {
        assertEquals(0, look(Set.of(A), 8, 0));
        assertEquals(0, look(Set.of(A), 8, 0));
    }

    @Test
    void roomsComingBackAfterLoadingTakeNothing() {
        assertEquals(0, look(null, 8, 0), "not one room is back");
        assertEquals(0, look(Set.of(), 8, 0));
        assertEquals(0, look(null, 8, 0), "one is still missing");
        assertEquals(0, look(Set.of(A, B), 8, 8));
        assertEquals(8, look(Set.of(A, B), 8, 0), "and then it is taken");
    }

    @Test
    void aRoomWhoseDoorIsOffTakesNothing() {
        look(Set.of(A, B), 8, 8);
        assertEquals(0, look(Set.of(A), 8, 0), "the order lies in the other room");
        assertEquals(0, look(Set.of(A), 8, 0));
        assertEquals(0, look(Set.of(A, B), 8, 8));
        assertEquals(2, look(Set.of(A, B), 8, 6));
    }

    @Test
    void theVillagesOwnGoFirst() {
        look(Set.of(A), 8, 38);
        assertEquals(0, look(Set.of(A), 8, 30));
        assertEquals(5, look(Set.of(A), 8, 3));
    }

    @Test
    void oneThingSaysNothingOfAnother() {
        look(Set.of(A), 8, 8);
        assertEquals(0, taken.taken("bread", 4, 0), "never looked at before");
        assertEquals(0, look(Set.of(A), 8, 8));
    }

    /** Taken while a room was away: ticked off late, not never. */
    @Test
    void afterALongCalmTheRestCounts() {
        look(Set.of(A), 8, 8);
        look(null, 8, 0);
        assertEquals(0, look(Set.of(A), 8, 0));
        now += OrderTaken.CALM_TICKS - 2 * LOOK;
        assertEquals(0, look(Set.of(A), 8, 0));
        now += LOOK;
        assertEquals(8, look(Set.of(A), 8, 0));
    }

    /** The order lies in B, whose door is off for a day; what leaves A meanwhile still counts. */
    @Test
    void aBrokenRoomHoldsTheCalm() {
        look(Set.of(A, B), 8, 8);
        assertEquals(0, look(Set.of(A), false, 8, 0));
        now += 2 * OrderTaken.CALM_TICKS;
        assertEquals(0, look(Set.of(A), false, 8, 0), "nobody took it");
        assertEquals(0, look(Set.of(A), false, 8, 6));
        assertEquals(6, look(Set.of(A), false, 8, 0), "these left a room that can be seen");
        assertEquals(0, look(Set.of(A, B), 2, 2));
        look(Set.of(A), false, 2, 0);
        assertEquals(0, look(Set.of(A), 2, 0), "the broken room is given up");
        now += OrderTaken.CALM_TICKS;
        assertEquals(2, look(Set.of(A), 2, 0));
    }

    /** Other rooms begin the calm anew: a door off for a while is no reason to close an order. */
    @Test
    void everyChangeOfRoomsBeginsTheCalmAnew() {
        look(Set.of(A, B), 8, 8);
        now += 2 * OrderTaken.CALM_TICKS;
        assertEquals(0, look(Set.of(A, B), 8, 8));
        assertEquals(0, look(Set.of(A), 8, 0));
        now += OrderTaken.CALM_TICKS / 2;
        assertEquals(0, look(Set.of(A), 8, 0));
    }
}
