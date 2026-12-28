package com.alex.test.village.villagers.cook;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the cooks of a village are said to wait often for the crafting table. */
class KitchenQueueTest {

    private final UUID village = UUID.randomUUID();

    /** {@code cooks} at work for {@code ticks} from {@code from}, one of them waiting in {@code percent} of the time. */
    private void work(long from, int ticks, int cooks, int percent, int tables) {
        for (int tick = 0; tick < ticks; tick++) {
            for (int cook = 0; cook < cooks; cook++) {
                KitchenQueue.worked(village, from + tick, tables, cook == 0 && tick % 100 < percent * cooks);
            }
        }
    }

    @Test
    void aLongQueueIsNoticed() {
        work(0, 6_000, 3, 12, 1);
        assertTrue(KitchenQueue.oftenWaits(village, 6_000, 1));
        assertFalse(KitchenQueue.oftenWaits(UUID.randomUUID(), 6_000, 1));
    }

    @Test
    void aShortWaitNowAndThenIsNot() {
        work(0, 6_000, 3, 4, 1);
        assertFalse(KitchenQueue.oftenWaits(village, 6_000, 1));
    }

    @Test
    void aFewMinutesOfWorkSayNothingYet() {
        work(0, 1_000, 3, 30, 1);
        assertFalse(KitchenQueue.oftenWaits(village, 1_000, 1));
    }

    @Test
    void oneMoreTableStartsTheCountAnew() {
        work(0, 6_000, 3, 30, 1);
        assertFalse(KitchenQueue.oftenWaits(village, 6_000, 2));
        work(6_000, 6_000, 3, 0, 2);
        assertFalse(KitchenQueue.oftenWaits(village, 12_000, 2));
    }

    @Test
    void whatWasTwoDaysAgoIsForgotten() {
        work(0, 6_000, 3, 30, 1);
        assertTrue(KitchenQueue.oftenWaits(village, 30_000, 1));
        assertFalse(KitchenQueue.oftenWaits(village, 60_000, 1));
        work(60_000, 6_000, 3, 0, 1);
        assertFalse(KitchenQueue.oftenWaits(village, 66_000, 1));
    }

    @Test
    void yesterdayAndTodayCountTogether() {
        work(20_000, 4_000, 3, 14, 1);
        work(24_000, 4_000, 3, 0, 1);
        assertFalse(KitchenQueue.oftenWaits(village, 28_000, 1));
        assertEquals(0.07, KitchenQueue.share(village, 28_000, 1), 0.001);
    }
}
