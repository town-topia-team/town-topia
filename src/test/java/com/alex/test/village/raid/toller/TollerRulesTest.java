package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerRulesTest {

    /** Beats of walking until he has won. */
    private static double beats(double way) {
        return TollerRules.toWin(way) / TollerRules.step(TollerRules.toWin(way));
    }

    @Test
    void hasWonAfterTwoMinutesHoweverLongTheWay() {
        for (double way = 45; way <= 200; way += 5) assertEquals(TollerRules.WALKS_TO_WIN, beats(way), 0.01, "way " + way);
    }

    @Test
    void halfTheWayWhereTheWayIsAsWanted() {
        assertEquals(48, TollerRules.toWin(96), 1e-9);
        assertEquals(40, TollerRules.toWin(80), 1e-9);
        assertEquals(TollerRules.WAY_MOST / 2, TollerRules.toWin(TollerRules.WAY_MOST), 1e-9);
    }

    @Test
    void hisTwoMinutesEndWherePeopleLive() {
        for (double spread = 0; spread <= 120; spread += 3) {
            double least = TollerRules.wayLeast(spread), most = TollerRules.wayMost(spread);
            assertTrue(least < most && most <= TollerRules.WAY_MOST);
            for (double way = least; way <= most; way += 1) {
                double left = way - TollerRules.toWin(way);
                assertTrue(left >= 7 && left <= Math.max(8, Math.min(40, spread)) * 1.5 + 12.01, "spread " + spread + " way " + way + " ends " + left);
                assertEquals(TollerRules.WALKS_TO_WIN, beats(way), 0.01);
            }
        }
        assertEquals(80, TollerRules.wayLeast(200), 1e-9);
        assertEquals(112, TollerRules.wayMost(200), 1e-9);
    }

    @Test
    void neverHasToWalkFurtherThanTheBell() {
        for (double way = 0; way < 60; way++) assertTrue(TollerRules.toWin(way) <= Math.max(1, way - 3));
    }

    @Test
    void stepsStayBetweenShufflingAndRunning() {
        for (double way = 0; way < 400; way += 7) {
            double step = TollerRules.step(TollerRules.toWin(way));
            assertTrue(step >= 0.5 && step <= 0.7, "way " + way + " step " + step);
        }
    }

    @Test
    void blowsDoLittleUntilTheBellIsStruck() {
        assertEquals(0.5F, TollerRules.hurt(10, -1, TollerRules.STAGGER, false), 1e-6F);
        assertEquals(1.0F, TollerRules.hurt(10, -1, TollerRules.STAGGER, true), 1e-6F);
        assertEquals(10, TollerRules.hurt(10, 0, TollerRules.STAGGER, false), 1e-6F);
        assertEquals(20, TollerRules.hurt(10, 59, TollerRules.STAGGER, true), 1e-6F);
        assertEquals(1.0F, TollerRules.hurt(10, 60, TollerRules.STAGGER, true), 1e-6F);
    }

    @Test
    void aPerfectNoteLeavesFiveSeconds() {
        assertEquals(20, TollerRules.hurt(10, 99, TollerRules.STAGGER_PERFECT, true), 1e-6F);
        assertEquals(1.0F, TollerRules.hurt(10, 100, TollerRules.STAGGER_PERFECT, true), 1e-6F);
    }

    @Test
    void heIsOpenAsLongAsHeIsSeenToReel() {
        for (boolean perfect : new boolean[] {false, true}) {
            assertEquals((perfect ? TollerClip.CLANG_PERFECT : TollerClip.CLANG).lasts(), TollerRules.reels(TollerAct.ONE, perfect));
            for (TollerAct act : new TollerAct[] {TollerAct.TWO, TollerAct.THREE}) assertEquals(perfect ? 100 : 60, TollerRules.reels(act, perfect));
        }
    }
}
