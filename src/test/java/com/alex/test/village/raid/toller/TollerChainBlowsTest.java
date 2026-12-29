package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerChainBlowsTest {

    /** Left of straight ahead is more, as the sums count; he looks along +z at yaw 0, and his left is +x. */
    private static double left(double[] at) {
        return Math.toDegrees(Math.atan2(at[0], at[2]));
    }

    @Test
    void nobodyIsMetBeforeTheBellIsSeenToReachThem() {
        for (int way = -139; way < 219; way += 3) {
            double passes = TollerChainBlows.passes(way);
            double[] at = TollerMath.bell("chain_sweep", passes, 0);
            double off = Math.abs(((left(at) - way) % 360 + 540) % 360 - 180);
            assertTrue(off < 25, way + " degrees at " + passes + ": the bell is " + off + " degrees off");
            assertTrue(Math.hypot(at[0], at[2]) > 3, "far enough out at " + way);
        }
    }

    @Test
    void theSlamComesDownWhereItHurts() {
        double[] at = TollerMath.bell("chain_slam", TollerChainBlows.FALLS, 0);
        assertTrue(at[1] < 0.5, "on the ground: " + at[1]);
        assertTrue(TollerChainBlows.slamMeets(at[2], at[0], 0.3), at[0] + " " + at[2]);
        assertTrue(TollerMath.bell("chain_slam", TollerChainBlows.FALLS - 6, 0)[1] > 2, "seen coming");
    }

    @Test
    void theSweepIsLeftByGoingInOrOut() {
        assertFalse(TollerChainBlows.sweepMeets(1.2, 1.5));
        assertTrue(TollerChainBlows.sweepMeets(1.8, 2.1));
        assertTrue(TollerChainBlows.sweepMeets(4.9, 5.2));
        assertFalse(TollerChainBlows.sweepMeets(5.1, 5.4));
        assertFalse(TollerChainBlows.sweepMeets(TollerDefence.ring(TollerAct.TWO) - 1.1 - 0.3, TollerDefence.ring(TollerAct.TWO) - 1.1));
    }

    @Test
    void theSlamIsLeftByAStepAside() {
        assertTrue(TollerChainBlows.slamMeets(5, 0.9, 0.3));
        assertFalse(TollerChainBlows.slamMeets(5, 1.2, 0.3));
        assertFalse(TollerChainBlows.slamMeets(-1, 0, 0.3));
        assertFalse(TollerChainBlows.slamMeets(6.5, 0, 0.3));
    }

    @Test
    void whatHeDoesFollowsHowFarTheyAre() {
        assertNull(TollerChainBlows.pick(12, null, true, 0));
        assertEquals(TollerClip.CHAIN_SLAM, TollerChainBlows.pick(1, null, true, 0));
        assertEquals(TollerClip.CHAIN_SWEEP, TollerChainBlows.pick(1, null, false, 0.9));
        assertEquals(TollerClip.CHAIN_SLAM, TollerChainBlows.pick(3, TollerClip.CHAIN_SWEEP, true, 0.5));
        assertEquals(TollerClip.CHAIN_SWEEP, TollerChainBlows.pick(3, TollerClip.CHAIN_SWEEP, true, 0.9));
    }

    @Test
    void aRoundIsTwelveBeatsWithTwoBlowsAndAFreeBeatBeforeTheToll() {
        TollerPace pace = new TollerPace(0, TollerAct.TWO);
        pace.setOff();
        int beat = 0, blows = 0, blowEnds = 0;
        while (true) {
            if (pace.strikesNow()) {
                blows++;
                pace.struck();
                beat += TollerChainBlows.BEATS;
                blowEnds = beat;
            }
            beat++;
            if (pace.beat(false, true) == TollerPace.Next.TOLL) break;
        }
        // A CLANG anywhere ends it: the next beat begins a whole new round, not another toll.
        pace.breakOff();
        assertTrue(pace.isBrokenOff());
        TollerPace again = new TollerPace(0, TollerAct.TWO);
        int[] kept = pace.state();
        again.goOn(kept[0], kept[1], kept[2], kept[3] != 0);
        assertTrue(again.isBrokenOff());
        again.setOff();
        assertFalse(again.isBrokenOff());
        assertFalse(again.isRoundOver());
        assertTrue(again.strikesNow());
        assertEquals(TollerPace.Next.WALK, again.beat(false, true));
        assertEquals(2, blows);
        assertEquals(8, beat);
        assertTrue(beat > blowEnds);
        assertEquals(180, beat * TollerAct.TWO.beat() + TollerAct.TWO.length());
        assertEquals(TollerAct.TWO.beats(TollerChainBlows.BEATS), TollerClip.CHAIN_SLAM.ticks());
        assertTrue(TollerChainBlows.FALLS + TollerBlows.judgedAfter(900) < TollerClip.CHAIN_SLAM.ticks());
    }
}
