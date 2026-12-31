package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RisenRulesTest {

    @Test
    void asManyAsTheVillageIsBig() {
        assertEquals(3, RisenRules.count(6, false, 0));
        assertEquals(3, RisenRules.count(14, false, 0));
        assertEquals(5, RisenRules.count(15, false, 0));
        assertEquals(5, RisenRules.count(29, false, 0));
        assertEquals(8, RisenRules.count(30, false, 0));
        assertEquals(11, RisenRules.count(60, true, 0));
    }

    @Test
    void eachCursedOneTakesThePlaceOfOne() {
        assertEquals(3, RisenRules.count(20, false, 2));
        assertEquals(0, RisenRules.count(6, false, 10));
        assertEquals(1, RisenRules.count(30, true, 10));
    }

    @Test
    void axesAreMoreThanCrossbows() {
        for (int all : new int[] {3, 5, 8, 11}) {
            int bows = 0;
            for (int i = 0; i < all; i++) if (RisenRules.isBow(i)) bows++;
            assertTrue(bows >= 1 && bows * 2 < all, all + ": " + bows);
        }
    }

    @Test
    void nobodyStandsBeforeHisBellNorInAnother() {
        for (int i = 0; i < 11; i++) {
            double[] one = RisenRules.beside(i);
            assertTrue(Math.abs(one[0]) >= 70, "before him: " + one[0]);
            for (int k = 0; k < i; k++) {
                double[] two = RisenRules.beside(k);
                double x = Math.sin(Math.toRadians(one[0])) * one[1] - Math.sin(Math.toRadians(two[0])) * two[1];
                double z = Math.cos(Math.toRadians(one[0])) * one[1] - Math.cos(Math.toRadians(two[0])) * two[1];
                assertTrue(Math.hypot(x, z) > 1.1, i + " and " + k + ": " + Math.hypot(x, z));
            }
        }
    }

    @Test
    void neverMoreThanTwoOnADefender() {
        Random random = new Random(7);
        for (int round = 0; round < 500; round++) {
            List<RisenRules.Foe> foes = new ArrayList<>();
            int defenders = random.nextInt(4), others = random.nextInt(3);
            for (int i = 0; i < defenders + others; i++) foes.add(new RisenRules.Foe(100 + i, random.nextDouble() * 20, 0, random.nextDouble() * 20, i < defenders ? RisenRules.ON_DEFENDER : RisenRules.ON_OTHERS, 0));
            List<RisenRules.One> all = new ArrayList<>();
            for (int i = 0; i < random.nextInt(12); i++) all.add(new RisenRules.One(random.nextDouble() * 20, 0, random.nextDouble() * 20, foes.isEmpty() ? -1 : 100 + random.nextInt(foes.size())));
            int[] whom = RisenRules.assign(all, foes, (one, foe) -> false);
            for (RisenRules.Foe foe : foes) assertTrue(Arrays.stream(whom).filter(id -> id == foe.id()).count() <= foe.most());
        }
    }

    @Test
    void whoHasAFoeKeepsItAndTheOthersTakeTheNearest() {
        List<RisenRules.Foe> foes = List.of(new RisenRules.Foe(1, 0, 0, 0, 2, 0), new RisenRules.Foe(2, 10, 0, 0, 2, 0));
        List<RisenRules.One> all = List.of(new RisenRules.One(1, 0, 0, 2), new RisenRules.One(2, 0, 0, -1), new RisenRules.One(3, 0, 0, -1), new RisenRules.One(4, 0, 0, -1), new RisenRules.One(5, 0, 0, -1));
        assertArrayEquals(new int[] {2, 1, 1, -1, 2}, RisenRules.assign(all, foes, (one, foe) -> false));
        assertArrayEquals(new int[] {1, 1, -1, 2, 2}, RisenRules.assign(all, foes, (one, foe) -> one == 0 && foe == 2));
        assertArrayEquals(new int[] {-1}, RisenRules.assign(List.of(new RisenRules.One(60, 0, 0, 1)), foes, (one, foe) -> false));
    }

    @Test
    void aBlowMeetsWhoStandsInIt() {
        // Yaw 0 is south, +z.
        assertTrue(RisenRules.meets(0, 0, 1.8, 0.6, 0, RisenRules.CHOP_ARC));
        assertFalse(RisenRules.meets(0, 0, 2.6, 0.6, 0, RisenRules.CHOP_ARC), "a step back is enough");
        assertFalse(RisenRules.meets(1.8, 0, 0.4, 0.6, 0, RisenRules.CHOP_ARC), "a step aside is enough");
        assertTrue(RisenRules.meets(1.5, 0, 0.8, 0.6, 0, RisenRules.SWEEP_ARC), "not from the wide one");
        assertFalse(RisenRules.meets(0, 0, -1.5, 0.6, 0, RisenRules.SWEEP_ARC), "behind it");
        assertFalse(RisenRules.meets(0, 2, 1, 0.6, 0, RisenRules.CHOP_ARC), "over it");
        assertTrue(RisenRules.meets(-1.8, 0, 0, 0.6, 90, RisenRules.CHOP_ARC), "yaw 90 is west");
    }

    @Test
    void slowerThanAPlayerAndAsFastAsMinecraftIsTold() {
        assertTrue(RisenRules.CHASES < 0.216 && RisenRules.CATCHES_UP < 0.216);
        double modifier = RisenRules.modifier(RisenRules.CHASES, 0.264);
        assertEquals(RisenRules.CHASES, 2.16 * Math.pow(modifier * 0.264, 2), 1.0e-9);
        assertTrue(RisenRules.follows(0.7, 0.06) < RisenRules.follows(3, 0.06));
        assertEquals(RisenRules.CATCHES_UP, RisenRules.follows(30, 0.06));
    }

    @Test
    void halfTheDefendersStayOnHim() {
        assertEquals(0, RisenRules.staysOnHim(0, 6));
        assertEquals(1, RisenRules.staysOnHim(1, 6));
        assertEquals(2, RisenRules.staysOnHim(3, 6));
        assertEquals(6, RisenRules.staysOnHim(20, 6));
    }

    @Test
    void onAVillagesFirstVisitOnlyForThoseWithNothingToDo() {
        int[] with = {0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 3};
        for (int defenders = 0; defenders < with.length; defenders++) assertEquals(with[defenders], RisenRules.onFirstVisit(defenders));
    }

    @Test
    void theMomentsLieInTheirClips() {
        assertTrue(RisenRules.BLOW_SET < RisenRules.HITS_AT && RisenRules.HITS_AT < RisenClip.CHOP.ticks() && RisenRules.HITS_AT < RisenClip.SWEEP.ticks());
        assertTrue(RisenRules.SHOT_SET < RisenRules.SHOT_AT && RisenRules.SHOT_AT < RisenClip.SHOOT.ticks());
        assertTrue(RisenRules.LOADED_AT < RisenClip.RELOAD.ticks());
        for (RisenClip one : RisenClip.values()) {
            assertSame(one, RisenClip.byIndex(one.ordinal()));
            assertSame(one, RisenClip.byName(one.name()));
        }
    }

    /** The village wears them down, the player fells them. */
    @Test
    void theVillageTakesLittleAtATime() {
        assertEquals(RisenRules.FROM_VILLAGE, RisenRules.taken(21, true));
        assertEquals(1, RisenRules.taken(1, true));
        assertEquals(21, RisenRules.taken(21, false));
    }
}
