package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnoringTest {

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    /** The ticks, counted from 1, on which a clock that is asleep all the time snores. */
    private static List<Integer> snoresOf(Snoring.Clock clock, int ticks) {
        List<Integer> at = new ArrayList<>();
        for (int t = 1; t <= ticks; t++) if (clock.tick(true)) at.add(t);
        return at;
    }

    @Test
    void aSnoreIsSoftAndGoneAtSixBlocks() {
        assertTrue(Snoring.LOUDEST > 0 && Snoring.LOUDEST <= 0.5f, "a soft sound");
        assertEquals(Snoring.LOUDEST, Snoring.heard(0), 1e-9);
        assertEquals(Snoring.LOUDEST, Snoring.heard(-2), 1e-9);
        assertEquals(Snoring.LOUDEST / 2, Snoring.heard(3), 1e-6);
        assertEquals(0, Snoring.heard(6), 1e-9);
        assertEquals(0, Snoring.heard(12), 1e-9);
        for (double far = 0; far < 6; far += 0.25) {
            assertTrue(Snoring.heard(far) > Snoring.heard(far + 0.25), "softer with every step away, at " + far);
        }
    }

    @Test
    void everySnorerHasItsOwnVoiceAndKeepsIt() {
        Set<Float> voices = new HashSet<>();
        for (UUID id : villagers(400)) {
            float pitch = Snoring.pitch(id);
            assertTrue(pitch >= Snoring.PITCH_LOW && pitch <= Snoring.PITCH_HIGH, "pitch " + pitch);
            assertEquals(pitch, Snoring.pitch(id));
            voices.add(pitch);
        }
        assertTrue(voices.size() > 300, "only " + voices.size() + " voices among 400");
    }

    @Test
    void whoDoesNotSnoreNeverDoes() {
        int quiet = 0;
        for (UUID id : villagers(400)) {
            if (SleepStyle.snores(id)) continue;
            quiet++;
            assertTrue(snoresOf(new Snoring.Clock(id), 3_000).isEmpty());
        }
        assertTrue(quiet > 200, "most villagers do not snore");
    }

    @Test
    void theFirstSnoreWaitsAWholeGapAndTheRestComeEightToTwelveSecondsApart() {
        int snorers = 0;
        Set<List<Integer>> rhythms = new HashSet<>();
        for (UUID id : villagers(400)) {
            if (!SleepStyle.snores(id)) continue;
            snorers++;
            List<Integer> at = snoresOf(new Snoring.Clock(id), 6_000);
            assertTrue(at.size() >= 6_000 / SleepStyle.SNORE_GAP_MAX, "too few snores: " + at.size());
            int before = 0;
            long n = 0;
            for (int tick : at) {
                int gap = tick - before;
                assertTrue(gap >= SleepStyle.SNORE_GAP_MIN && gap <= SleepStyle.SNORE_GAP_MAX, "gap " + gap);
                assertEquals(SleepStyle.snoreGap(id, n++), gap);
                before = tick;
            }
            rhythms.add(at);
        }
        assertTrue(snorers > 50, "only " + snorers + " snorers among 400");
        assertTrue(rhythms.size() > snorers * 9 / 10, "snorers in step: " + rhythms.size() + " rhythms for " + snorers);
    }

    @Test
    void quietWhileUpAndAWholeGapAfterLyingBackDown() {
        for (UUID id : villagers(400)) {
            if (!SleepStyle.snores(id)) continue;
            Snoring.Clock clock = new Snoring.Clock(id);
            // Asleep for a while, a snore or two.
            for (int t = 0; t < 500; t++) clock.tick(true);
            // Knocked out of bed: nothing, however long it stands there.
            for (int t = 0; t < 1_000; t++) assertFalse(clock.tick(false));
            // Back in bed: not at once.
            for (int t = 1; t < SleepStyle.SNORE_GAP_MIN; t++) assertFalse(clock.tick(true), "snored " + t + " ticks after lying down");
            boolean snored = false;
            for (int t = SleepStyle.SNORE_GAP_MIN; t <= SleepStyle.SNORE_GAP_MAX && !snored; t++) snored = clock.tick(true);
            assertTrue(snored, "no snore within the longest gap");
        }
    }
}
