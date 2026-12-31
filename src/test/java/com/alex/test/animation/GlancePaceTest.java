package com.alex.test.animation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class GlancePaceTest {

    private static final IntUnaryOperator YES = n -> 0, NO = n -> n - 1;
    private static final double CLOSE = 4, BETWEEN = 81, AWAY = 400;

    @AfterEach
    void asItWas() {
        GlancePace.oneIn = 6;
    }

    @Test
    void mostWalkOn() {
        Random random = new Random(7);
        int looked = 0;
        for (int i = 0; i < 6000; i++) if (new GlancePace().wants(CLOSE, 0, random::nextInt)) looked++;
        assertEquals(1000, looked, 120);
    }

    @Test
    void standingTogetherBringsNoMoreLooks() {
        GlancePace pace = new GlancePace();
        assertFalse(pace.wants(CLOSE, 0, NO));
        for (long now = 1; now < 20000; now++) assertFalse(pace.wants(CLOSE, now, YES), "settled when they met");
    }

    @Test
    void aFewStepsOffAndBackIsTheSameMeeting() {
        GlancePace pace = new GlancePace();
        pace.wants(CLOSE, 0, NO);
        assertFalse(pace.wants(BETWEEN, 100, YES));
        assertFalse(pace.wants(CLOSE, 200, YES));
        pace.wants(AWAY, 300, YES);
        assertTrue(pace.wants(CLOSE, 400, YES), "they were apart");
    }

    @Test
    void aMinuteNotNearIsANewMeeting() {
        GlancePace pace = new GlancePace();
        pace.wants(CLOSE, 0, NO);
        pace.wants(BETWEEN, 600, YES);
        assertTrue(pace.wants(CLOSE, GlancePace.FORGETS + 1, YES));
    }

    @Test
    void afterALookItRestsForFiveMinutes() {
        GlancePace pace = new GlancePace();
        assertTrue(pace.wants(CLOSE, 0, YES));
        pace.rests(0);
        assertFalse(pace.wants(CLOSE, 1, YES));
        pace.wants(AWAY, 2, YES);
        assertFalse(pace.wants(CLOSE, GlancePace.AGAIN - 1, YES));
        pace.wants(AWAY, GlancePace.AGAIN, YES);
        assertTrue(pace.wants(CLOSE, GlancePace.AGAIN + 1, YES));
    }

    @Test
    void anotherNumberCountsAtOnceAndNoughtIsNobody() {
        GlancePace pace = new GlancePace();
        pace.wants(CLOSE, 0, NO);
        GlancePace.oneIn = 1;
        assertTrue(pace.wants(CLOSE, 1, YES));
        GlancePace.oneIn = 0;
        assertFalse(pace.wants(CLOSE, 2, YES));
    }

    @Test
    void oneAtATimeAndThenAPause() {
        GlancePace.Quiet quiet = new GlancePace.Quiet();
        assertTrue(quiet.may(0));
        quiet.looks(1000, 20, YES);
        assertFalse(quiet.may(1000));
        assertFalse(quiet.may(1139));
        assertTrue(quiet.may(1140));
        quiet.looks(1000, 20, NO);
        assertFalse(quiet.may(1259));
        assertTrue(quiet.may(1260));
        assertTrue(quiet.may(5), "another world");
    }
}
