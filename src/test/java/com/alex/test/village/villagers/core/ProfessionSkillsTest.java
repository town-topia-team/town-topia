package com.alex.test.village.villagers.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfessionSkillsTest {
    private static final List<Profession> ELIGIBLE = List.of(
            Profession.LUMBERJACK, Profession.FARMER, Profession.MINER,
            Profession.GUARD, Profession.COOK);

    @Test
    void rollsNinetyThenFiftyThenConditionalTwentyPercent() {
        // Chance rolls come first (90% / 50% / 20%, each only after the one
        // before it passed), then one level roll per granted skill.
        assertEquals(0, ProfessionSkills.rollInitial(
                scripted(.90), ELIGIBLE, Profession.NONE).size());
        assertEquals(1, ProfessionSkills.rollInitial(
                scripted(.89, .50, .1), ELIGIBLE, Profession.NONE).size());
        assertEquals(2, ProfessionSkills.rollInitial(
                scripted(.89, .49, .20, .1, .1), ELIGIBLE, Profession.NONE).size());
        assertEquals(3, ProfessionSkills.rollInitial(
                scripted(.89, .49, .19, .1, .1, .1), ELIGIBLE, Profession.NONE).size());
    }

    @Test
    void empiricalRatesMatchIndependentConditionalRolls() {
        Random random = new Random(921_2026L);
        int trials = 200_000;
        int none = 0;
        int second = 0;
        int third = 0;
        for (int i = 0; i < trials; i++) {
            int count = ProfessionSkills.rollInitial(random, ELIGIBLE, Profession.NONE).size();
            if (count == 0) none++;
            if (count >= 2) second++;
            if (count == 3) third++;
        }
        assertEquals(.10, none / (double) trials, .006);
        assertEquals(.45, second / (double) trials, .006);
        assertEquals(.09, third / (double) trials, .006);
    }

    @Test
    void professionsAreUniqueAndLimitedToThree() {
        Random random = new Random(42L);
        for (int i = 0; i < 10_000; i++) {
            List<ProfessionSkill> skills = ProfessionSkills.rollInitial(
                    random, ELIGIBLE, Profession.FARMER);
            assertTrue(skills.size() <= 3);
            assertEquals(skills.size(), skills.stream().map(ProfessionSkill::profession).distinct().count());
            if (!skills.isEmpty()) assertEquals(Profession.FARMER, skills.get(0).profession());
        }
    }

    @Test
    void assignedProfessionUsesFourthFallbackSlotWithoutReplacingExistingSkills() {
        List<ProfessionSkill> existing = List.of(
                new ProfessionSkill(Profession.LUMBERJACK, 8),
                new ProfessionSkill(Profession.FARMER, 12),
                new ProfessionSkill(Profession.MINER, 4));

        List<ProfessionSkill> updated = ProfessionSkills.appendAssignedProfession(
                existing, Profession.GUARD, scripted(.25));

        assertEquals(4, updated.size());
        assertEquals(existing, updated.subList(0, 3));
        assertEquals(Profession.GUARD, updated.get(3).profession());
        assertTrue(updated.get(3).level() >= 1
                && updated.get(3).level() <= ProfessionSkills.MAX_INITIAL_LEVEL);
    }

    @Test
    void duplicateOrFifthAssignedProfessionDoesNotDisturbSlots() {
        List<ProfessionSkill> full = List.of(
                new ProfessionSkill(Profession.LUMBERJACK, 8),
                new ProfessionSkill(Profession.FARMER, 12),
                new ProfessionSkill(Profession.MINER, 4),
                new ProfessionSkill(Profession.GUARD, 16));

        assertEquals(full, ProfessionSkills.appendAssignedProfession(
                full, Profession.FARMER, scripted(.2)));
        assertEquals(full, ProfessionSkills.appendAssignedProfession(
                full, Profession.COOK, scripted(.2)));
    }

    @Test
    void initialLevelsFollowTheClimbingRoll() {
        // Each climb from level L succeeds with 1 - 0.011 * L, capped at MAX_INITIAL_LEVEL.
        int samples = 200_000;
        Random random = new Random(7L);
        int[] atLeast = new int[ProfessionSkills.MAX_INITIAL_LEVEL + 1];
        for (int i = 0; i < samples; i++) {
            int level = ProfessionSkills.rollLevel(random);
            assertTrue(level >= 1 && level <= ProfessionSkills.MAX_INITIAL_LEVEL);
            for (int k = 1; k <= level; k++) atLeast[k]++;
        }
        double reach = 1.0;
        for (int k = 1; k <= ProfessionSkills.MAX_INITIAL_LEVEL; k++) {
            if (k > 1) reach *= 1.0 - (k - 1) * 0.011;
            assertEquals(reach, atLeast[k] / (double) samples, .004, "level " + k + "+");
        }
        // The user-facing numbers: about 60% reach 10, 10% reach 20.
        assertEquals(.60, atLeast[10] / (double) samples, .01);
        assertEquals(.10, atLeast[20] / (double) samples, .01);
    }

    @Test
    void emptyRegistryFailsSafely() {
        assertTrue(ProfessionSkills.rollInitial(
                new Random(1L), List.of(), Profession.NONE).isEmpty());
    }

    private static Random scripted(double... values) {
        return new Random() {
            private final Deque<Double> samples = new ArrayDeque<>(
                    java.util.Arrays.stream(values).boxed().toList());

            @Override public double nextDouble() { return samples.removeFirst(); }
            @Override public int nextInt(int bound) { return 0; }
        };
    }
}
