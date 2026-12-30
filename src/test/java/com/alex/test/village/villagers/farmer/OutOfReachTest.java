package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutOfReachTest {
    private static final int MINUTE = FarmerManager.UNREACHABLE_RETRY_TICKS;
    private final UUID field = new UUID(0, 1), other = new UUID(0, 2);
    private final OutOfReach spots = new OutOfReach();

    /** Three plots behind a fence that all rest the same minute come up again together, and nothing else ever does. */
    @Test
    void aSpotRestsLongerEachTimeUpToFiveMinutes() {
        assertEquals(MINUTE, spots.missed(field, 7, MINUTE));
        assertEquals(2 * MINUTE, spots.missed(field, 7, MINUTE));
        for (int i = 0; i < 9; i++) spots.missed(field, 7, MINUTE);
        assertEquals(5 * MINUTE, spots.missed(field, 7, MINUTE));
        assertEquals(MINUTE, spots.missed(field, 8, MINUTE));
    }

    @Test
    void knowsTheSpotsOfOneFieldOnly() {
        spots.missed(field, 7, MINUTE);
        spots.missed(field, 8, MINUTE);
        spots.missed(other, 9, MINUTE);
        assertEquals(Set.of(7L, 8L), Set.copyOf(spots.in(field)));
        assertEquals(List.of(9L), spots.in(other));
    }

    /** The player opened the fence: one spot can be reached, so all of them get a new chance at once. */
    @Test
    void oneReachedGivesTheWholeFieldANewChance() {
        spots.missed(field, 7, MINUTE);
        spots.missed(field, 8, MINUTE);
        spots.missed(other, 9, MINUTE);
        assertEquals(List.of(), spots.reached(field, 1));
        assertEquals(Set.of(7L, 8L), Set.copyOf(spots.reached(field, 7)));
        assertTrue(spots.in(field).isEmpty());
        assertEquals(List.of(9L), spots.in(other));
    }
}
