package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Act two: the bell torn off its staff. */
class TollerSecondTest {

    /** Moves only act two has. */
    private static boolean isOwn(TollerClip clip) {
        return clip == TollerClip.CHAIN_FALL || clip == TollerClip.CHAIN_CATCH || clip == TollerClip.CHAIN_BELOW || clip == TollerClip.CHAIN_BURST;
    }

    @Test
    void everyMoveOfActTwoStandsForOneOfActOneAndIsWrittenInItsBeats() {
        for (TollerClip clip : TollerClip.values()) {
            assertEquals(TollerAct.ONE, clip.kin() == clip && !clip.isTear() && !isOwn(clip) && !clip.isKnelt() ? clip.act() : TollerAct.ONE);
            if (clip.act() != TollerAct.TWO) continue;
            assertEquals(0, clip.ticks() % TollerAct.TWO.beat(), clip.id());
            assertSame(clip, clip.as(TollerAct.TWO), clip.id());
            if (clip.isTear() || isOwn(clip)) continue;
            assertEquals(TollerAct.ONE, clip.kin().act(), clip.id());
            assertSame(clip.kin(), clip.as(TollerAct.ONE), clip.id());
            // The staff's blow has two in its place: he chooses between them himself (TollerChainBlows.pick).
            assertSame(clip == TollerClip.CHAIN_SLAM ? TollerClip.CHAIN_SWEEP : clip, clip.kin().as(TollerAct.TWO), clip.id());
            assertEquals(clip.kin().loops(), clip.loops(), clip.id());
            assertEquals(clip.kin().isStruck(), clip.isStruck(), clip.id());
            assertEquals(clip.kin().isInGround(), clip.isInGround(), clip.id());
        }
    }

    /** Act three: each of its moves stands for one of act two, or is one of the three he ends with. */
    @Test
    void everyMoveOfActThreeStandsForOneOfActTwo() {
        for (TollerClip clip : TollerClip.values()) {
            if (clip.act() != TollerAct.THREE) {
                assertSame(clip, clip.second(), clip.id());
                continue;
            }
            assertEquals(0, clip.ticks() % TollerAct.THREE.beat(), clip.id());
            assertSame(clip, clip.as(TollerAct.THREE), clip.id());
            if (clip.isKnelt()) continue;
            assertEquals(TollerAct.TWO, clip.second().act(), clip.id());
            assertSame(clip, clip.second().as(TollerAct.THREE), clip.id());
            assertSame(clip.second().kin(), clip.kin(), clip.id());
            assertEquals(clip.second().loops(), clip.loops(), clip.id());
            assertEquals(clip.second().ticks() / TollerAct.TWO.beat(), clip.ticks() / TollerAct.THREE.beat(), clip.second() == TollerClip.CHAIN_WON ? 1 : 0, clip.id());
        }
    }

    /** His move goes over the line in six bits (Toller.DATA_MOVE). */
    @Test
    void allMovesFitIntoTheWordForThem() {
        assertTrue(TollerClip.values().length <= 64);
    }

    @Test
    void theBarOfActThreeSaysBoth() {
        for (int tolls = 0; tolls <= ThirdRules.TOLLS_TO_WIN; tolls++) for (double health = 0; health <= 1; health += 0.1) {
            float bar = TollerRules.barOfTolls(tolls, health);
            assertTrue(bar >= 0 && bar <= 1);
            assertEquals(tolls, TollerRules.tollsIn(bar));
            assertEquals(health, TollerRules.thirdHealthIn(bar), 0.03);
        }
    }

    @Test
    void whatEveryActNeedsIsThereInBoth() {
        for (TollerClip kin : new TollerClip[] {TollerClip.IDLE, TollerClip.WALK, TollerClip.SINK, TollerClip.RISE, TollerClip.BEATEN, TollerClip.WON}) {
            assertEquals(TollerAct.TWO, kin.as(TollerAct.TWO).act(), kin.id());
            assertSame(kin, kin.as(TollerAct.ONE), kin.id());
        }
    }

    @Test
    void theLookUpAndTheLastTollFitIntoTheirClips() {
        for (TollerClip clip : new TollerClip[] {TollerClip.BEATEN, TollerClip.CHAIN_BEATEN}) assertTrue(clip.lastLook() < clip.lastLookEnds() && clip.lastLookEnds() < clip.ticks());
        assertEquals(40, TollerClip.WON.wonRings());
        assertEquals(30, TollerClip.CHAIN_WON.wonRings());
    }

    @Test
    void theStaffIsLeftWithinBothTearings() {
        for (TollerClip clip : new TollerClip[] {TollerClip.TEAR, TollerClip.TEAR_OWN}) {
            assertTrue(clip.isTear() && clip.splits() < clip.ticks() && TollerClip.STAFF_LEFT < clip.ticks());
        }
        assertTrue(TollerClip.TEAR.isStruck(), "it goes on where the player's own CLANG began");
        assertFalse(TollerClip.TEAR_OWN.isStruck());
    }

    @Test
    void anOwnClangGoesOnAsTheTearing() {
        TollerShow show = new TollerShow();
        show.hear(TollerClip.TOLL, 100, false, 0, 10);
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(60));
        show.hear(TollerClip.TEAR, 154, false, 0, 64);
        assertEquals(TollerClip.TEAR, show.clip());
        assertEquals(4, show.clipTime(64), 1.0e-9);
        assertNull(show.takeCutOff(64));
    }

    @Test
    void theBarSaysPlatesAndHealthInOneNumber() {
        for (int notes = 0; notes <= TollerMath.CLANGS; notes++) {
            for (int i = 0; i <= 100; i++) {
                // As a bar comes over the line: a float between 0 and 1.
                float bar = TollerRules.barOf(notes, i / 100.0);
                assertTrue(bar >= 0 && bar <= 1);
                assertEquals(notes, TollerRules.notesIn(bar), notes + " plates, health " + i);
                assertEquals(i / 100.0, TollerRules.healthIn(bar), 0.001, notes + " plates");
            }
        }
    }

    @Test
    void theWayOfActTwoIsAboutEightyBeatsWithinBounds() {
        assertEquals(TollerRules.SECOND_LEAST, TollerRules.secondStep(0));
        assertEquals(TollerRules.SECOND_LEAST, TollerRules.secondStep(15));
        assertEquals(0.7, TollerRules.secondStep(21), 1.0e-9);
        assertEquals(TollerRules.SECOND_MOST, TollerRules.secondStep(500));
        assertEquals(2000, TollerRules.SECOND_LASTS);
    }

    @Test
    void theChainNeverStretchesFarAndLiesOnTheGround() {
        TollerChain chain = new TollerChain();
        double[] hand = {0, 1, 0};
        for (int t = 0; t < 200; t++) {
            double turn = t * 0.3;
            double[] bell = t < 100 ? new double[] {3 * Math.cos(turn), 2.5, 3 * Math.sin(turn)} : new double[] {1.8, 0.8, 0};
            chain.step(hand, bell, (x, y, z) -> 0);
            double[][] beads = chain.drawn(1, hand, bell);
            for (double[] bead : beads) {
                assertTrue(Double.isFinite(bead[0] + bead[1] + bead[2]));
                assertTrue(bead[1] > -0.05, "through the ground at " + t);
            }
            for (int k = 0; k < 3; k++) {
                assertEquals(hand[k], beads[0][k], 1.0e-6);
                assertEquals(bell[k], beads[beads.length - 1][k], 1.0e-6);
            }
        }
        chain.drop();
        assertFalse(chain.isLaid());
    }

    /** A name without a bell path of its own falls back to act one's standing still: the bell would be hit where it is not. */
    @Test
    void everyActHasAShoveOfItsOwn() {
        for (TollerClip clip : TollerClip.values()) {
            if (!clip.isToll()) continue;
            assertNotSame(TollerBellPath.of("no such move"), TollerBellPath.of(clip.mixed(TollerClip.SHOVE)), clip.id());
            assertNotSame(TollerBellPath.of("no such move"), TollerBellPath.of(clip.id()), clip.id());
        }
    }
}
