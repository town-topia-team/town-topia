package com.alex.test.village.raid.toller;

import com.alex.test.village.raid.toller.TollClock.Verdict;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollClockTest {

    @Test
    void theOpeningHasSharpEdges() {
        assertEquals(Verdict.EARLY, TollClock.judge(0, false));
        assertEquals(Verdict.EARLY, TollClock.judge(39.99, false));
        assertEquals(Verdict.PERFECT, TollClock.judge(40, false));
        assertEquals(Verdict.PERFECT, TollClock.judge(44.99, false));
        assertEquals(Verdict.IN, TollClock.judge(45, false));
        assertEquals(Verdict.IN, TollClock.judge(59.99, false));
        assertEquals(Verdict.LATE, TollClock.judge(60, false));
    }

    @Test
    void theFirstTollStaysOpenTwiceAsLongAndRunsOnWithoutAJump() {
        assertEquals(Verdict.EARLY, TollClock.judge(39.99, true));
        assertEquals(Verdict.PERFECT, TollClock.judge(49.99, true));
        assertEquals(Verdict.IN, TollClock.judge(50, true));
        assertEquals(Verdict.IN, TollClock.judge(79.99, true));
        assertEquals(Verdict.LATE, TollClock.judge(80, true));
        double before = 0;
        for (double t = 0; t <= 100; t += 0.25) {
            double at = TollClock.clipTime(t, true);
            assertTrue(at >= before && at - before <= 0.2501, "jump at " + t);
            assertEquals(t, TollClock.elapsedAt(at, true), 1e-9);
            before = at;
        }
        assertEquals(TollClock.LENGTH, TollClock.clipTime(100, true), 1e-9);
    }

    @Test
    void everyDelayHasTheSameLengthOfOpening() {
        for (double delay : new double[] {0, 50, 120, 200, 250}) {
            int open = 0;
            // A blow struck at each moment of what that player sees arrives a whole delay later, and one tick for the word to leave.
            for (double seen = 0; seen < 80; seen += 0.5) {
                double arrives = seen + 1 + delay / 50;
                double worked = TollClock.shownThere(arrives, delay);
                assertEquals(seen, worked, 1e-9);
                Verdict verdict = TollClock.judge(worked, false);
                if (verdict == Verdict.PERFECT || verdict == Verdict.IN) open++;
            }
            assertEquals(40, open, "delay " + delay);
        }
    }

    @Test
    void theSlowestBlowAllowedForComesBeforeTheToll() {
        double arrives = TollClock.CLOSES + 1 + TollClock.MOST_DELAY_MS / 50.0;
        assertTrue(arrives - TollClock.WORD_LEAVES <= TollClock.RINGS);
    }

    @Test
    void moreDelayThanTheCapGainsNothing() {
        assertEquals(TollClock.shownThere(60, 250), TollClock.shownThere(60, 5000), 0);
        assertEquals(TollClock.shownThere(60, 0), TollClock.shownThere(60, -40), 0);
    }

    @Test
    void aClaimIsBelievedOnlyAsFarAsItFits() {
        assertEquals(41.5, TollClock.settle(41.5, 40), 0);
        assertEquals(43, TollClock.settle(55, 40), 0);
        assertEquals(37, TollClock.settle(-10, 40), 0);
        assertEquals(40, TollClock.settle(Double.NaN, 40), 0);
        assertEquals(40, TollClock.settle(Double.POSITIVE_INFINITY, 40), 0);
    }

    @Test
    void aSlowServerDoesNotTurnAGoodHitIntoAShove() {
        // 15 ticks a second: 41 on the screen are 30 of the server's own.
        double byTicks = 30, byRealTime = 41.4;
        assertEquals(TollClock.Verdict.PERFECT, TollClock.judge(TollClock.settle(41, byTicks, byRealTime), false));
        assertEquals(TollClock.Verdict.EARLY, TollClock.judge(TollClock.settle(38, byTicks, byRealTime), false));
        // A freeze after the blow: it came in late, but it was struck in time.
        assertEquals(50, TollClock.settle(50, 52, 90), 0);
        // A server that keeps up: as before.
        assertEquals(43, TollClock.settle(55, 40, 40), 0);
        assertEquals(40, TollClock.settle(Double.NaN, 40, 60), 0);
    }

    @Test
    void missedByCountsFromTheNearestEdge() {
        assertEquals(-3, TollClock.missedBy(37, false), 1e-9);
        assertEquals(0, TollClock.missedBy(50, false), 0);
        assertEquals(2, TollClock.missedBy(62, false), 1e-9);
        assertEquals(2, TollClock.missedBy(82, true), 1e-9);
    }
}
