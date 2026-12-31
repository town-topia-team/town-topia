package com.alex.test.village.golem.day;

import java.util.Random;

/**
 * How a tug of war goes, drawn before it begins: where the rope is at every tick, who slips when, who wins. Everybody who has a part in it
 * (the golem, each villager, the rope) reads it off the same clock. No Minecraft types, so it can be tested.
 *
 * <p>The clock is 0 when the hands go down for the rope. {@link #TAKE} ticks later the first round begins; each has two heaves, and only during
 * those does the rope go anywhere.
 */
final class TugPull {

    static final int TAKE = 40, ROUND = 96, FEWEST_ROUNDS = 8, MOST_ROUNDS = 10;
    /** From when to when a heave lasts, ticks into a round. */
    static final int[] HEAVES = {18, 66};
    static final int HEAVE = 18;
    /** How far the rope gets from the middle before the last round, and in the end; the most one heave moves it. Blocks. */
    static final double WANDERS = 0.62, WON = 0.85, MOST = 0.5;
    /** Nobody slips on every heave. */
    private static final double SLIPS = 0.4;

    final int rounds;
    final boolean villagersWin;
    /** Where the rope is after each heave; more than 0 is toward the villagers. */
    private final double[] after;
    /** Who sits down in that round, or -1. */
    private final int[] slips;

    TugPull(long seed, int pullers, boolean villagersWin) {
        Random dice = new Random(seed * 0x9E3779B97F4A7C15L + 77);
        this.villagersWin = villagersWin;
        rounds = FEWEST_ROUNDS + dice.nextInt(MOST_ROUNDS - FEWEST_ROUNDS + 1);
        after = new double[rounds * 2];
        slips = new int[rounds];
        double at = 0;
        int before = -1;
        for (int r = 0; r < rounds; r++) {
            slips[r] = -1;
            // Not in the first round nor the last, and never the same one twice running.
            if (r > 0 && r < rounds - 1 && pullers > 0 && dice.nextDouble() < SLIPS) {
                int who = dice.nextInt(pullers);
                if (who != before) slips[r] = who;
            }
            before = slips[r];
            for (int h = 0; h < 2; h++) {
                int nth = r * 2 + h, left = after.length - nth;
                double by;
                if (left <= 2) {
                    double end = villagersWin ? WON : -WON;
                    by = (end - at) / left;
                } else {
                    // With one of them on his seat the golem gets a good pull.
                    by = h == 0 && slips[r] >= 0 ? -0.25 - 0.15 * dice.nextDouble() : (dice.nextDouble() * 2 - 1) * 0.38;
                    double least = -WANDERS, most = WANDERS;
                    // Before the last round it has to be near enough to be won in two heaves.
                    if (left == 3 && villagersWin) least = WON - 2 * MOST;
                    if (left == 3 && !villagersWin) most = 2 * MOST - WON;
                    by = Math.max(least, Math.min(most, at + by)) - at;
                }
                at += Math.max(-MOST, Math.min(MOST, by));
                after[nth] = at;
            }
        }
    }

    /** The tick it is decided. */
    int end() { return TAKE + rounds * ROUND; }

    /** The round of this tick; -1 before the first. */
    static int roundAt(int clock) { return clock < TAKE ? -1 : (clock - TAKE) / ROUND; }

    int slips(int round) { return round < 0 || round >= rounds ? -1 : slips[round]; }

    /** Where the rope is, blocks toward the villagers. */
    double at(double clock) {
        double t = Math.min(clock, end()) - TAKE;
        if (t <= 0) return 0;
        double was = 0;
        for (int nth = 0; nth < after.length; nth++) {
            double into = t - (nth / 2 * ROUND + HEAVES[nth % 2]);
            if (into <= 0) return was;
            if (into < HEAVE) {
                double x = into / HEAVE;
                return was + (after[nth] - was) * x * x * (3 - 2 * x);
            }
            was = after[nth];
        }
        return was;
    }

    /** Whether a heave begins on this tick. */
    boolean isHeave(int clock) {
        if (clock < TAKE || clock >= end()) return false;
        int into = (clock - TAKE) % ROUND;
        return into == HEAVES[0] || into == HEAVES[1];
    }

    /** One in four games is the villagers'; with six of them on the rope every other one. */
    static boolean villagersWin(int pullers, double dice) { return dice < (pullers >= 6 ? 0.5 : 0.25); }

    /** How high the rope is above the ground, blocks: the clips' own moments (tools/sculptor, TugClips.high). {@code dropped}: ticks since it was let go, or less than 0. */
    static double high(double clock, double dropped) {
        double low = 1.2 / 16, up = 14 / 16.0, x = Math.max(0, Math.min(1, (clock / 20 - 0.84) / 0.66));
        double high = low + (up - low) * x * x * (3 - 2 * x);
        if (dropped < 0) return high;
        double fall = Math.min(1, dropped / 7);
        return high - (high - 1 / 16.0) * fall * fall;
    }
}
