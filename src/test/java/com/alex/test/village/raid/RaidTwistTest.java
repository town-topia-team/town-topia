package com.alex.test.village.raid;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaidTwistTest {

    @Test
    void tierOneGetsAtMostOneSmallTwist() {
        Random rng = new Random(77);
        for (int run = 0; run < 400; run++) {
            List<RaidTwist> twists = RaidTwist.roll(1, true, rng);
            assertTrue(twists.size() <= 1);
            assertFalse(twists.contains(RaidTwist.SIEGE_BEAST));
            assertFalse(twists.contains(RaidTwist.ELITE_GEAR));
        }
    }

    @Test
    void eliteGearOnlyAtTierThree() {
        Random rng = new Random(77);
        for (int run = 0; run < 400; run++) {
            assertFalse(RaidTwist.roll(2, true, rng).contains(RaidTwist.ELITE_GEAR));
        }
    }

    @Test
    void tierThreeCanGetTwoDifferentTwists() {
        boolean sawTwo = false;
        Random rng = new Random(77);
        for (int run = 0; run < 400; run++) {
            List<RaidTwist> twists = RaidTwist.roll(3, true, rng);
            assertTrue(twists.size() <= 2);
            assertEquals(twists.size(), new HashSet<>(twists).size());
            sawTwo |= twists.size() == 2;
        }
        assertTrue(sawTwo);
    }

    @Test
    void aboutHalfOfRaidsHaveATwist() {
        Random rng = new Random(9);
        int with = 0;
        for (int i = 0; i < 4000; i++) if (!RaidTwist.roll(2, true, rng).isEmpty()) with++;
        assertTrue(with > 1700 && with < 2300, "with " + with);
    }

    @Test
    void everyTwistCanCome() {
        Set<RaidTwist> seen = new HashSet<>();
        Random rng = new Random(2);
        for (int i = 0; i < 4000; i++) seen.addAll(RaidTwist.roll(3, true, rng));
        assertEquals(Set.of(RaidTwist.values()), seen);
    }

    @Test
    void withoutAThiefNobodyIsAfterTheFood() {
        Set<RaidTwist> seen = new HashSet<>();
        Random rng = new Random(2);
        for (int i = 0; i < 4000; i++) seen.addAll(RaidTwist.roll(3, false, rng));
        assertFalse(seen.contains(RaidTwist.HUNGRY));
        assertEquals(RaidTwist.values().length - 1, seen.size());
    }

    @Test
    void siegeBeastMovesARavagerToTheFront() {
        List<List<RaiderKind>> waves = RaidPlanner.plan(40, 2, 20, new Random(4));
        int costBefore = 0;
        for (List<RaiderKind> wave : waves) for (RaiderKind kind : wave) costBefore += kind.cost();
        List<List<RaiderKind>> beast = RaidTwist.withSiegeBeast(waves);
        assertEquals(RaiderKind.RAVAGER, beast.get(0).get(0));
        int ravagers = 0;
        int costAfter = 0;
        for (List<RaiderKind> wave : beast) {
            for (RaiderKind kind : wave) {
                costAfter += kind.cost();
                if (kind == RaiderKind.RAVAGER) ravagers++;
            }
            assertFalse(wave.isEmpty());
        }
        assertEquals(1, ravagers);
        assertTrue(costAfter <= costBefore + 2, costBefore + " -> " + costAfter);
    }

    @Test
    void namesRoundTrip() {
        for (RaidTwist twist : RaidTwist.values()) assertEquals(twist, RaidTwist.byName(twist.name()));
        assertEquals(null, RaidTwist.byName("nope"));
    }
}
