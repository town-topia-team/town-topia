package com.alex.test.village.brain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NightOutingsTest {

    private final Random random = new Random(4);

    private UUID id() {
        return new UUID(random.nextLong(), random.nextLong());
    }

    @BeforeEach
    void fresh() {
        NightOutings.forgetAll();
    }

    @Test
    void twoANightInAVillageAndNobodyTwice() {
        UUID village = id(), a = id(), b = id(), c = id();
        assertTrue(NightOutings.open(village, a, 5));
        NightOutings.take(village, a, 5, true);
        assertFalse(NightOutings.open(village, a, 5));
        assertTrue(NightOutings.open(village, b, 5));
        assertTrue(NightOutings.open(id(), a, 5), "another village has its own nights");
        NightOutings.take(village, b, 5, true);
        assertFalse(NightOutings.open(village, c, 5));
        assertTrue(NightOutings.open(village, a, 6), "a new night");
    }

    @Test
    void whoComfortsTheChildIsUpButTakesNobodysTurn() {
        UUID village = id(), child = id(), parent = id(), other = id();
        NightOutings.take(village, child, 5, true);
        assertFalse(NightOutings.wasUp(village, parent, 5));
        NightOutings.take(village, parent, 5, false);
        assertTrue(NightOutings.wasUp(village, parent, 5));
        assertFalse(NightOutings.wasUp(village, parent, 6), "a new night");
        assertFalse(NightOutings.open(village, parent, 5));
        assertTrue(NightOutings.open(village, other, 5));
    }

    @Test
    void everybodysMomentLiesDeepInTheNight() {
        for (int i = 0; i < 2000; i++) {
            UUID who = id();
            int at = NightOutings.moment(who, i);
            assertTrue(at >= NightOutings.FROM && at + NightOutings.LATE <= NightOutings.TO);
            assertTrue(NightOutings.isMoment(who, i, at));
            assertFalse(NightOutings.isMoment(who, i, at - 1));
            assertFalse(NightOutings.isMoment(who, i, at + NightOutings.LATE));
        }
    }

    @Test
    void everyReasonIsAsLikelyAndTheRestFollow() {
        Map<NightOutings.Kind, Integer> first = new EnumMap<>(NightOutings.Kind.class);
        for (int i = 0; i < 3000; i++) {
            NightOutings.Kind[] order = NightOutings.order(id(), i);
            assertEquals(3, EnumSet.copyOf(List.of(order)).size());
            first.merge(order[0], 1, Integer::sum);
        }
        for (int n : first.values()) assertTrue(n > 880 && n < 1120, first.toString());
        assertNull(first.get(NightOutings.Kind.COMFORT));
    }
}
