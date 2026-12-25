package com.alex.test.network;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OverviewAsksTest {

    private final Map<UUID, OverviewAsks.Last> table = OverviewAsks.newTable();
    private final UUID player = UUID.randomUUID();

    @Test
    void aNewScreenIsCountedFresh() {
        assertEquals(OverviewAsks.Answer.FRESH, OverviewAsks.decide(table, player, 3, 100));
        assertEquals(OverviewAsks.Answer.FRESH, OverviewAsks.decide(table, player, 4, 101));
    }

    @Test
    void theScreensTimerIsAnsweredFromTheKeptCount() {
        OverviewAsks.decide(table, player, 3, 100);
        assertEquals(OverviewAsks.Answer.KEPT, OverviewAsks.decide(table, player, 3, 140));
    }

    @Test
    void asksTooCloseTogetherAreDropped() {
        OverviewAsks.decide(table, player, 3, 100);
        for (int i = 0; i < 1000; i++) {
            assertEquals(OverviewAsks.Answer.DROP, OverviewAsks.decide(table, player, 3, 100 + i % OverviewAsks.MIN_GAP));
        }
        assertEquals(OverviewAsks.Answer.KEPT, OverviewAsks.decide(table, player, 3, 100 + OverviewAsks.MIN_GAP));
    }

    @Test
    void playersDoNotShareAGap() {
        OverviewAsks.decide(table, player, 3, 100);
        assertEquals(OverviewAsks.Answer.FRESH, OverviewAsks.decide(table, UUID.randomUUID(), 3, 101));
    }
}
