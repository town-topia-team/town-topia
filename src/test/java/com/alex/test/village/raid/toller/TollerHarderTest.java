package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerHarderTest {

    @Test
    void blowsGrowEvenlyFromTheFirstStepToTheSeventh() {
        assertEquals(2, TollerHarder.hurts(2, 6, 1), 1e-6);
        assertEquals(4, TollerHarder.hurts(2, 6, 4), 1e-6);
        assertEquals(6, TollerHarder.hurts(2, 6, 7), 1e-6);
        assertEquals(6, TollerHarder.hurts(2, 6, 9), 1e-6);
        assertEquals(2, TollerHarder.hurts(2, 6, 0), 1e-6);
    }

    @Test
    void healthOnlyEverGrows() {
        for (int step = 2; step <= TollerSteps.LAST; step++) assertTrue(TollerHarder.health(step) > TollerHarder.health(step - 1));
        assertEquals(80, TollerHarder.health(2), 0);
        assertEquals(480, TollerHarder.health(9), 0);
    }

    @Test
    void newThingsComeAtTheirSteps() {
        assertFalse(TollerHarder.another(5, false, 0));
        assertTrue(TollerHarder.another(6, false, 0));
        assertFalse(TollerHarder.another(7, true, 0), "never three in a row");
        assertFalse(TollerHarder.isFake(6, false, true, 0));
        assertTrue(TollerHarder.isFake(7, false, false, 0.2F));
        assertFalse(TollerHarder.isFake(7, false, false, 0.3F));
        assertTrue(TollerHarder.isFake(7, false, true, 0.3F), "the toll stopped most is feigned more often");
        assertFalse(TollerHarder.isFake(7, true, true, 0), "never two running");
        assertEquals(3, TollerHarder.called(3, 3));
        assertEquals(4, TollerHarder.called(3, 4));
    }

    @Test
    void aFalseSwingStopsForABeatAndIsOtherwiseTheSame() {
        for (TollerAct act : TollerAct.values()) {
            TollClock.Swing fake = TollClock.Swing.FAKE;
            double last = -1;
            for (double t = 0; t <= act.beats(5); t += 0.25) {
                double at = TollClock.clipTime(act, t, fake);
                assertTrue(at > last, "he never goes back");
                assertEquals(t, TollClock.elapsedAt(act, at, fake), 1e-9);
                last = at;
            }
            assertEquals(act.length(), last, 1e-9);
            // Who strikes by the beat strikes too early; the opening is as long as ever, a whole beat later.
            double opens = act.beats(2), closes = opens + act.closes() - act.opens();
            for (double t = opens; t < closes - 0.01; t += 0.5) assertEquals(TollClock.Verdict.EARLY, TollClock.judge(act, t, fake));
            assertEquals(opens + act.beat(), TollClock.elapsedAt(act, act.opens(), fake), 1e-9);
            assertEquals(closes + act.beat(), TollClock.elapsedAt(act, act.closes(), fake), 1e-9);
            assertTrue(act.stopsAt() + TollClock.CREEPS < act.opens() - 3, "well short of where it hangs open");
        }
    }

    @Test
    void theFlungBellAndTheRingAreNoBlowToRepeat() {
        for (TollerClip last : new TollerClip[] {TollerClip.CHAIN_CATCH, TollerClip.CHAIN_BOLT, null}) for (double luck = 0; luck < 1; luck += 0.05) {
            TollerClip blow = TollerChainBlows.pick(3, last, true, luck);
            assertTrue(blow == TollerClip.CHAIN_SWEEP || blow == TollerClip.CHAIN_SLAM, last + " " + luck);
        }
    }
}
