package com.alex.test.village.villagers.tradesman.behavior;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.merchant.StallRoutine.Phase;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CounterWaitTest {

    /** Ticks he waits from {@code start} on for one who stands still. */
    private static int ticks(CounterWait wait, long start) {
        int ticks = 0;
        while (wait.goesOn(start + ticks, 5, false)) ticks++;
        return ticks;
    }

    /** The two rounds in which he gave up (12-22): the merchant was at his stand 42 and 21 ticks later. */
    @Test
    void waitsForAMerchantOnHisWayBack() {
        for (int way : new int[] {42, 21}) {
            CounterWait wait = new CounterWait();
            for (int t = 0; t <= way; t++) assertTrue(wait.goesOn(24_591 + t, 2 + (way - t) * 0.1, t < way));
        }
    }

    /** Strolling, called back and as slow as his own routine allows: he is still there when the merchant is. */
    @Test
    void waitsForTheLongestWayBack() {
        StallRoutine routine = new StallRoutine();
        routine.start(false, false);
        for (int t = 0; routine.phase() != Phase.WANDER; t++) {
            assertTrue(t < 2000);
            routine.tick(routine.phase() == Phase.WALK_IN, false, MerchantKind.MID, 40, 40);
        }
        CounterWait wait = new CounterWait();
        int t = 0;
        for (; CounterWait.onHisWay(routine.phase()); t++) {
            assertTrue(wait.goesOn(t, 9, true));
            routine.tick(false, true, MerchantKind.MID, 40, 40);
        }
        assertEquals(Phase.TRADING, routine.phase());
        assertTrue(t >= StallRoutine.WALK_LIMIT_TICKS);
    }

    @Test
    void doesNotWaitLongForOneWhoDoesNotStir() {
        CounterWait wait = new CounterWait();
        assertEquals(CounterWait.TICKS, ticks(wait, 1000));
        assertFalse(wait.goesOn(1000 + CounterWait.TICKS, 0.5, true), "over is over, also when he comes after all");
        assertEquals(0, ticks(wait, 9000));
        wait.reset();
        assertEquals(CounterWait.TICKS, ticks(wait, 9000));
    }

    @Test
    void neverStandsThereForGood() {
        Random random = new Random(10);
        for (int round = 0; round < 2000; round++) {
            CounterWait wait = new CounterWait();
            double distance = 3 + random.nextDouble() * 20, nearest = distance;
            int oddsOfWalking = random.nextInt(400) + 1;
            long start = random.nextInt(100_000), now = start, stirred = start;
            while (true) {
                boolean walking = random.nextInt(oddsOfWalking) == 0;
                boolean goes = wait.goesOn(now, distance, walking);
                if (walking || distance <= nearest - 0.25) {
                    if (goes) stirred = now;
                    nearest = Math.min(nearest, distance);
                }
                assertEquals(now < Math.min(stirred + CounterWait.TICKS, start + CounterWait.LONGEST), goes);
                if (!goes) break;
                assertEquals(wait.until(), Math.min(stirred + CounterWait.TICKS, start + CounterWait.LONGEST));
                now++;
                distance = Math.max(0, distance + (random.nextDouble() - 0.5) * 0.2);
            }
            assertTrue(now - start <= CounterWait.LONGEST);
        }
    }

    /** At his counter, or packing up: nothing to wait for, the tries count. */
    @Test
    void waitsOnlyWhileHeIsNotAtHisCounter() {
        Set<Phase> onHisWay = EnumSet.of(Phase.TO_SIGN, Phase.SIGN_UP, Phase.WALK_IN, Phase.RISE, Phase.WANDER, Phase.RETURN);
        for (Phase phase : Phase.values()) assertEquals(onHisWay.contains(phase), CounterWait.onHisWay(phase), phase.name());
    }
}
