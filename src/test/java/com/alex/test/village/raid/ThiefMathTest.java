package com.alex.test.village.raid;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThiefMathTest {

    @Test
    void noThiefInTheFirstRaidThenOneThenTwo() {
        for (int tier = 1; tier <= 3; tier++) assertEquals(0, ThiefMath.thieves(0, tier));
        assertEquals(1, ThiefMath.thieves(1, 1));
        assertEquals(1, ThiefMath.thieves(1, 2));
        assertEquals(2, ThiefMath.thieves(1, 3));
        assertEquals(1, ThiefMath.thieves(40, 2));
    }

    @Test
    void aBadOmenRaidBringsOneAndTwoFromLevelThree() {
        assertEquals(1, ThiefMath.omenThieves(1));
        assertEquals(1, ThiefMath.omenThieves(2));
        assertEquals(2, ThiefMath.omenThieves(3));
        assertEquals(2, ThiefMath.omenThieves(5));
    }

    @Test
    void easyToKill() {
        assertEquals(10.0, ThiefMath.MAX_HEALTH);
    }

    @Test
    void setsOffAndRestsWithinItsTimes() {
        Random rng = new Random(7);
        int least = Integer.MAX_VALUE, most = 0;
        for (int i = 0; i < 20000; i++) {
            int off = ThiefMath.setOffTicks(rng);
            least = Math.min(least, off);
            most = Math.max(most, off);
            int rest = ThiefMath.restTicks(rng);
            assertTrue(rest >= 100 && rest <= 300, "rest " + rest);
        }
        assertEquals(300, least);
        assertEquals(700, most);
    }

    @Test
    void takesHalfOfAPileAndNoMoreThanTheRaidMay() {
        assertEquals(2, ThiefMath.TRIPS);
        assertEquals(32, ThiefMath.share(64, 1.0, 1000));
        assertEquals(1, ThiefMath.share(1, 1.0, 1000));
        assertEquals(2, ThiefMath.share(3, 1.0, 1000));
        // Worth nothing: half of it all the same.
        assertEquals(32, ThiefMath.share(64, 0, 0.5));
        assertEquals(9, ThiefMath.share(64, 1.0, 9.6));
        assertEquals(32, ThiefMath.share(64, 1.0, 32));
        // Always one, however dear.
        assertEquals(1, ThiefMath.share(16, 500, 3));
    }

    @Test
    void theKnifeCutsTwiceEachRoundAndNeverBeforeItIsOut() {
        int cuts = 0;
        for (int t = 0; t <= ThiefClip.KNIFE_STAND.blendTicks(); t++) assertFalse(ThiefMath.cuts(t));
        for (int t = 0; t < 3 + 25 * 8; t++) if (ThiefMath.cuts(t)) cuts++;
        assertEquals(16, cuts);
        assertTrue(ThiefMath.cuts(12));
        assertTrue(ThiefMath.cuts(24));
        assertTrue(ThiefMath.cuts(12 + 25));
        assertFalse(ThiefMath.cuts(13));
    }

    @Test
    void anArmsLength() {
        assertTrue(ThiefMath.reaches(1, 0.5, 0));
        assertTrue(ThiefMath.reaches(1.5, 0.5, 1.5));
        // A barrel on a shelf above its head; not one on the floor above.
        assertTrue(ThiefMath.reaches(1, 3.5, 0));
        assertFalse(ThiefMath.reaches(1, 4.5, 0));
        assertFalse(ThiefMath.reaches(1, -2.5, 0));
        assertFalse(ThiefMath.reaches(2, 0.5, 2));
    }

    @Test
    void onTiptoeNearTheHousesWithoutSwappingBackAndForth() {
        assertFalse(ThiefMath.sneaks(41, false));
        assertTrue(ThiefMath.sneaks(39, false));
        assertTrue(ThiefMath.sneaks(41, true));
        assertFalse(ThiefMath.sneaks(47, true));
        // No building at all.
        assertFalse(ThiefMath.sneaks(Math.sqrt(Double.MAX_VALUE), false));
    }

    @Test
    void theSameTurnTheShortWayRound() {
        float turn = (float) (2 * Math.PI);
        float[] near = ThiefMath.nearestTurn(new float[] {turn + 0.1F, -turn, 0.2F}, new float[] {0, 0, 0});
        assertEquals(0.1F, near[0], 1e-4);
        assertEquals(0.0F, near[1], 1e-4);
        assertEquals(0.2F, near[2], 1e-4);
        // (180, 180, 180) is no turn at all.
        float half = (float) Math.PI;
        for (float angle : ThiefMath.nearestTurn(new float[] {half, half, half}, new float[] {0, 0, 0})) {
            assertEquals(0.0F, angle, 1e-4);
        }
    }

    @Test
    void whoLeavesItAloneAndWhenItFights() {
        for (ThiefMood mood : ThiefMood.values()) {
            assertSame(mood, ThiefMood.byName(mood.name()));
            boolean quiet = mood == ThiefMood.JOGGING || mood == ThiefMood.SNEAKING || mood == ThiefMood.STUFFING;
            assertEquals(quiet, mood.unseen(), mood.name());
        }
        assertSame(ThiefMood.WAITING, ThiefMood.byName(""));
        assertTrue(ThiefMood.SNEAKING.fightsWhenSpotted());
        // Once at the chests it only ever runs.
        assertFalse(ThiefMood.STUFFING.fightsWhenSpotted());
        assertFalse(ThiefMood.FLEEING.fightsWhenSpotted());
    }

    @Test
    void everyClipIsFoundByItsNameAndNumber() {
        for (ThiefClip clip : ThiefClip.values()) {
            assertSame(clip, ThiefClip.byIndex(clip.ordinal()));
            assertSame(clip, ThiefClip.byId(clip.id()));
        }
        assertSame(ThiefClip.IDLE, ThiefClip.byIndex(-1));
        assertSame(ThiefClip.IDLE, ThiefClip.byIndex(99));
    }

    @Test
    void aThiefIsAKindOfRaiderThatCostsNothing() {
        assertSame(RaiderKind.THIEF, RaiderKind.byName("THIEF"));
        assertEquals(0, RaiderKind.THIEF.cost());
        assertFalse(RaiderKind.THIEF.boss());
        assertFalse(RaiderKind.THIEF.canLead());
    }
}
