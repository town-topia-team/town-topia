package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AncientVisitTest {

    @Test
    void allThreeWaysComeInEveryRoundAndNeverOneTwiceRunning() {
        Set<String> orders = new HashSet<>();
        for (long seed = -50; seed < 50; seed++) for (long day = 0; day < 90; day += 3) {
            EnumSet<GolemMove> seen = EnumSet.noneOf(GolemMove.class);
            StringBuilder order = new StringBuilder();
            for (int i = 0; i < 3; i++) {
                GolemMove way = AncientVisit.way(seed, day + i);
                seen.add(way);
                order.append(way).append(' ');
                assertNotEquals(way, AncientVisit.way(seed, day + i + 1));
            }
            assertEquals(3, seen.size());
            orders.add(order.toString());
        }
        assertEquals(6, orders.size());
    }

    @Test
    void theGroundHasFeltItsHandBeforeItRises() {
        for (GolemMove way : AncientVisit.WAYS) {
            int[] touches = AncientVisit.touches(way);
            assertTrue(touches.length > 0);
            for (int touch : touches) assertTrue(touch < AncientVisit.FELT_AT);
            assertTrue(AncientVisit.FELT_AT < way.reached() - 40);
        }
    }
}
