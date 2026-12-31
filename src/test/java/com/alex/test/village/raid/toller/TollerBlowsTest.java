package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerBlowsTest {

    private static TollerBlows.Mark<String> mark(String who, double far, boolean struck) {
        return new TollerBlows.Mark<>(who, far, struck, true);
    }

    private static TollerBlows.Mark<String> guard(String who, double far) {
        return new TollerBlows.Mark<>(who, far, false, false);
    }

    /** Whom so many blows went at, one letter each. */
    private static String blows(int count, List<TollerBlows.Mark<String>> marks) {
        TollerBlows blows = new TollerBlows();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < count; i++) all.append(blows.pick(marks));
        return all.toString();
    }

    @Test
    void neverTwoRunningAtDefendersWhileAPlayerIsInReach() {
        assertEquals("gpgpgpgp", blows(8, List.of(mark("p", 9, false), guard("g", 2), guard("h", 3))));
        java.util.Random random = new java.util.Random(3);
        TollerBlows blows = new TollerBlows();
        boolean before = false;
        for (int i = 0; i < 4000; i++) {
            String one = blows.pick(List.of(mark("p", 1 + random.nextDouble() * 22, random.nextInt(4) == 0), guard("g", random.nextDouble() * 6), guard("h", random.nextDouble() * 6)));
            assertFalse(before && !one.equals("p"));
            before = !one.equals("p");
        }
    }

    @Test
    void whoeverStruckTheBellGetsTwoOfThree() {
        assertEquals("ppgppgppg", blows(9, List.of(mark("p", 9, true), guard("g", 2), guard("h", 3))));
    }

    @Test
    void twoPlayersShareTheirPart() {
        assertEquals("gpgqgpgq", blows(8, List.of(mark("p", 5, false), mark("q", 9, false), guard("g", 2))));
    }

    @Test
    void noPlayerInReachTheDefendersHaveItAll() {
        assertEquals("gghggh", blows(6, List.of(mark("p", 25, true), guard("g", 2), guard("h", 3))));
    }

    @Test
    void aMoveThatCannotMeetThePlayerIsNotDoneToADefenderInstead() {
        TollerBlows blows = new TollerBlows();
        assertEquals("g", blows.pick(List.of(guard("g", 2), mark("p", 9, false)), true));
        assertTrue(blows.owesPlayer());
        assertNull(blows.pick(List.of(guard("g", 2)), true));
        assertEquals("p", blows.pick(List.of(guard("g", 2), mark("p", 9, false)), true));
    }

    @Test
    void neverInTheBeatBeforeAToll() {
        TollerPace pace = new TollerPace(0);
        pace.setOff();
        int blows = 0, beat = 0;
        while (pace.beat(false, true) == TollerPace.Next.WALK) {
            beat++;
            if (!pace.mayStrike()) continue;
            pace.struck();
            blows++;
            assertTrue(TollerPace.WALK_BEATS - beat >= 1);
        }
        assertEquals(3, blows);
        assertEquals(TollerPace.WALK_BEATS - 1, beat, "a blow takes nothing off his walk");
    }

    @Test
    void afterATollHeWalksTwoBeatsFirst() {
        TollerPace pace = new TollerPace(0);
        pace.setOff();
        pace.beat(false, true);
        assertFalse(pace.mayStrike());
        pace.beat(false, true);
        assertTrue(pace.mayStrike());
    }

    @Test
    void whoeverStruckTheBellThenTheNearest() {
        TollerBlows blows = new TollerBlows();
        assertEquals("a", blows.pick(List.of(mark("b", 2, false), mark("a", 12, true))));
        assertEquals("b", new TollerBlows().pick(List.of(mark("a", 12, false), mark("b", 2, false))));
        assertNull(new TollerBlows().pick(List.of(mark("a", 25, true))));
    }

    @Test
    void theSameOneTwiceAtMostUnlessAlone() {
        TollerBlows blows = new TollerBlows();
        List<TollerBlows.Mark<String>> two = List.of(mark("a", 3, true), mark("b", 9, false));
        assertEquals("a", blows.pick(two));
        assertEquals("a", blows.pick(two));
        assertEquals("b", blows.pick(two));
        assertEquals("a", blows.pick(two));
        TollerBlows alone = new TollerBlows();
        for (int i = 0; i < 5; i++) assertEquals("a", alone.pick(List.of(mark("a", 3, true))));
    }

    @Test
    void outOfReachOrBehindHimIsSafe() {
        assertTrue(TollerBlows.staffMeets(2.9, 0));
        assertTrue(TollerBlows.staffMeets(1, 360 - 60));
        assertFalse(TollerBlows.staffMeets(3.1, 0));
        assertFalse(TollerBlows.staffMeets(1, 100));
        assertFalse(TollerBlows.staffMeets(0, 180));
    }

    @Test
    void aSlowLineShiftsTheMomentAndNoMoreThanTheMost() {
        assertEquals(0, TollerBlows.judgedAfter(0));
        assertEquals(4, TollerBlows.judgedAfter(200));
        assertEquals(5, TollerBlows.judgedAfter(900));
        assertTrue(TollerBlows.FALLS - TollerBlows.AIMED >= 5);
        assertTrue(TollerBlows.FALLS + TollerBlows.judgedAfter(900) < TollerClip.STRIKE.ticks(), "judged while he still does it");
    }

    @Test
    void difficulty() {
        assertEquals(1.5F, TollerBlows.hurts(2, 1));
        assertEquals(2, TollerBlows.hurts(2, 2));
        assertEquals(4.5F, TollerBlows.hurts(3, 3));
        assertEquals(0, TollerBlows.hurts(3, 0));
        assertEquals(0, TollerClip.STRIKE.lasts() % TollerAct.ONE.beat());
        assertEquals(TollerClip.STRIKE.ticks(), TollerClip.BOLT.ticks());
    }
}
