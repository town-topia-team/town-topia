package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerTurnsTest {

    @Test
    void twoAtATimeAndWithTheRisenAboutNeverAllOfASmallVillage() {
        assertEquals(0, TollerTurns.most(0, false));
        assertEquals(1, TollerTurns.most(1, false));
        assertEquals(2, TollerTurns.most(8, false));
        assertEquals(1, TollerTurns.most(1, true));
        assertEquals(1, TollerTurns.most(2, true));
        assertEquals(2, TollerTurns.most(8, true));
    }

    @Test
    void aSwordBeforeABowThenFreeHandsThenTheNearest() {
        assertNull(TollerTurns.next(List.<TollerTurns.One<String>>of()));
        assertEquals("guard", TollerTurns.next(List.of(new TollerTurns.One<>("archer", 2, false, true), new TollerTurns.One<>("guard", 30, true, false))));
        assertEquals("free", TollerTurns.next(List.of(new TollerTurns.One<>("busy", 2, true, false), new TollerTurns.One<>("free", 20, false, false))));
        assertEquals("near", TollerTurns.next(List.of(new TollerTurns.One<>("far", 9, false, false), new TollerTurns.One<>("near", 4, false, false))));
    }

    @Test
    void theyLeaveHisWayAndThePlayerFree() {
        Random random = new Random(4);
        for (int i = 0; i < 3000; i++) {
            double ahead = random.nextDouble() * 360, player = ahead + (random.nextDouble() - 0.5) * 80, own = random.nextDouble() * 360;
            double first = TollerTurns.side(own, ahead, List.of(player), List.of());
            double second = TollerTurns.side(random.nextDouble() * 360, ahead, List.of(player), List.of(first));
            for (double one : new double[] {first, second}) {
                assertTrue(TollerTurns.apart(one, ahead) >= TollerTurns.OFF_HIS_WAY, "in his way");
                assertTrue(TollerTurns.apart(one, player) >= TollerTurns.OFF_A_PLAYER, "on the player");
            }
            assertTrue(TollerTurns.apart(first, second) >= TollerTurns.OFF_THE_OTHER, "one on the other");
        }
    }

    @Test
    void whoStandsWellStaysThere() {
        assertEquals(120, TollerTurns.side(120, 0, List.of(10.0), List.of(-120.0)));
    }

    @Test
    void crowdedByPlayersHisWayStillStaysFree() {
        double at = TollerTurns.side(0, 0, List.of(0.0, 60.0, 120.0, 180.0, 240.0, 300.0), List.of(90.0));
        assertTrue(TollerTurns.apart(at, 0) >= TollerTurns.OFF_HIS_WAY);
    }

    @Test
    void allWhoRushHimLeaveThePlayersViewFree() {
        Random random = new Random(2);
        for (int village = 0; village < 500; village++) {
            double player = random.nextDouble() * 360 - 180;
            java.util.List<Double> taken = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) {
                double side = TollerTurns.side(random.nextDouble() * 360 - 180, Double.NaN, List.of(player), taken, TollerTurns.RUSHING);
                assertTrue(TollerTurns.apart(side, player) >= TollerTurns.OFF_A_PLAYER, "in the player's way");
                // Three always find room of their own, wherever the first ones stand; the last ones may have to squeeze in.
                if (i < 3) for (double other : taken) assertTrue(TollerTurns.apart(side, other) >= TollerTurns.RUSHING, "two on one side: " + i);
                taken.add(side);
            }
        }
    }

    @Test
    void roundHimTheShortWay() {
        assertEquals(-190, TollerTurns.towards(-170, 150, 20), 1e-9);
        assertEquals(35, TollerTurns.towards(0, 90, 35), 1e-9);
        assertEquals(90, TollerTurns.towards(70, 90, 35), 1e-9);
        assertTrue(TollerTurns.stillGood(60, List.of(10.0), List.of(120.0), TollerTurns.OFF_THE_OTHER));
        assertFalse(TollerTurns.stillGood(40, List.of(10.0), List.of(), TollerTurns.OFF_THE_OTHER));
        assertFalse(TollerTurns.stillGood(100, List.of(), List.of(120.0), TollerTurns.RUSHING));
    }

    @Test
    void everyRunAsOftenAsTheOthersAndNoneTwiceRunning() {
        Random random = new Random(1);
        Map<TollerTurns.Run, Integer> seen = new EnumMap<>(TollerTurns.Run.class);
        TollerTurns.Run last = null;
        for (int round = 0; round < 200; round++) {
            for (TollerTurns.Run run : TollerTurns.shuffled(true, last, random)) {
                assertNotSame(last, run);
                seen.merge(run, 1, Integer::sum);
                last = run;
            }
        }
        for (TollerTurns.Run run : TollerTurns.Run.values()) assertEquals(200, seen.get(run));
        assertFalse(TollerTurns.shuffled(false, null, random).contains(TollerTurns.Run.BASH));
    }
}
