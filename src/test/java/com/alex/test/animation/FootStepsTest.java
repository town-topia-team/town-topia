package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FootStepsTest {

    /** Steps heard in {@code ticks} ticks at {@code pace} blocks a second, the clip going with the pace or standing still. */
    private static int heard(double pace, int ticks, boolean drawn, float[] lands) {
        FootSteps steps = new FootSteps();
        steps.rest();
        int n = 0;
        for (int i = 0; i < ticks; i++) {
            double rate = pace / RunPace.WALK_PACE;
            double phase = drawn ? (i * rate / 20.6667) % 1 : 0.4;
            if (steps.tick(phase, lands, pace / 20, true)) n++;
        }
        return n;
    }

    @Test
    void oneSoundForEachFootThatComesDown() {
        float[] walk = FootSteps.lands("mixamo_walk");
        // ten rounds of the walk, two feet each
        assertEquals(20, heard(RunPace.WALK_PACE, 207, true, walk), 1);
        // at half the pace half as many
        assertEquals(10, heard(RunPace.WALK_PACE / 2, 207, true, walk), 1);
    }

    @Test
    void aSoundFallsOnTheFoot() {
        FootSteps steps = new FootSteps();
        steps.rest();
        float[] walk = FootSteps.lands("mixamo_walk");
        double before = 0;
        for (int i = 1; i < 200; i++) {
            double phase = (i / 20.6667) % 1;
            if (steps.tick(phase, walk, RunPace.WALK_PACE / 20, true) && i > 25) assertTrue(FootSteps.passes(before, phase, walk), "tick " + i);
            before = phase;
        }
    }

    @Test
    void nobodyDrawsItOrNobodyMeasuredTheClipGoesByTheDistance() {
        float[] walk = FootSteps.lands("mixamo_walk");
        double blocks = RunPace.WALK_PACE * 10;
        assertEquals(blocks * 0.6, heard(RunPace.WALK_PACE, 200, false, walk), 2);
        assertEquals(blocks * 0.6, heard(RunPace.WALK_PACE, 200, true, null), 2);
    }

    @Test
    void aSlowPictureDoublesNoStep() {
        float[] walk = FootSteps.lands("mixamo_walk");
        for (int every = 2; every <= 4; every++) {        // 10 to 5 pictures a second
            FootSteps steps = new FootSteps();
            steps.rest();
            int n = 0;
            for (int i = 0; i < 413; i++) {
                double phase = (i / every * every / 20.6667) % 1;
                if (steps.tick(phase, walk, RunPace.WALK_PACE / 20, true)) n++;
            }
            assertEquals(40, n, 2, "a picture every " + every + " ticks");
        }
    }

    @Test
    void downAStairItIsHeardAsTheFeetTouch() {
        float[] walk = FootSteps.lands("mixamo_walk");
        FootSteps steps = new FootSteps();
        steps.rest();
        int n = 0;
        for (int i = 0; i < 207; i++) {
            boolean stands = i % 4 == 0;
            boolean step = steps.tick((i / 20.6667) % 1, walk, RunPace.WALK_PACE / 20, stands);
            assertTrue(stands || !step);
            if (step) n++;
        }
        assertEquals(20, n, 1);
    }

    @Test
    void aClipPutElsewhereIsNoStep() {
        assertFalse(FootSteps.passes(0.9, 0.7, new float[] {0.338f, 0.8f}));
        assertTrue(FootSteps.passes(0.98, 0.02, new float[] {0f}));
    }

    @Test
    void theLegsGoWithTheBodyAndNeverFasterThanOnARoad() {
        assertEquals(1.0, RunPace.paced(RunPace.WALK_PACE, RunPace.WALK_PACE, 1, 1.15), 1e-6);
        assertEquals(0.5, RunPace.paced(RunPace.WALK_PACE / 2, RunPace.WALK_PACE, 1, 1.15), 1e-6);
        assertEquals(1.15, RunPace.paced(9, RunPace.WALK_PACE, 1, 1.15), 1e-6);
        assertEquals(1.48, RunPace.paced(RunPace.SAD_PACE, RunPace.SAD_PACE, 1.48, 1.15), 1e-6);
        assertEquals(RunPace.WALK_MIN, RunPace.paced(0, RunPace.WALK_PACE, 1, 1.15), 1e-6);
    }
}
