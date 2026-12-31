package com.alex.test.village.raid.toller;

import java.util.List;
import java.util.Random;

/**
 * Whose turn it is to attack him, from which side, and with what. Two defenders at a time: they run in, strike, spring back and
 * go again, and after a few runs others take over. Nobody stands round him. No Minecraft in here, so it is tested.
 */
public final class TollerTurns {

    /** So many attack him at a time. */
    static final int MOST = 2;
    /** So many runs at him in one turn, if somebody else is there to take over; then a rest from him (ticks). */
    static final int RUNS = 3, REST = 160;
    /** Called to him and not come (busy, asleep, no way): so long another one is asked (ticks). */
    static final int COMES_WITHIN = 40, NOT_AGAIN = 200;
    /** So near (blocks) whoever takes over is there, and the other one may go. */
    static final double IS_THERE = 9;
    /** Between two runs, shield up, a step to the side (ticks): at least, and so much more at most. */
    public static final int BREATH = 8, BREATH_MORE = 12;
    /** Degrees: so far from his way, where his bell opens; from a player beside him; and from the other one at him. */
    static final double OFF_HIS_WAY = 50, OFF_A_PLAYER = 50, OFF_THE_OTHER = 60;
    /** All who rush him while he reels: so many degrees from each other. */
    static final double RUSHING = 45;
    private static final int STEP = 15;

    /** What one run at him is made of. */
    public enum Run {
        CUTS, THRUST, SWEEP, BASH, KICK;

        /** Whether it needs a shield on the arm. */
        public boolean needsShield() {
            return this == BASH;
        }
    }

    /** Somebody who could take the next turn. {@code busy}: has a Risen at its throat; {@code shoots}: an archer. */
    record One<T>(T who, double far, boolean busy, boolean shoots) {}

    private TollerTurns() {}

    /** How many of {@code near} fit defenders attack him: with the Risen about the smaller half is left to them, but one always is at him. */
    static int most(int near, boolean risen) {
        return Math.min(MOST, risen ? (near + 1) / 2 : near);
    }

    /** Who goes next: a sword before a bow, one with free hands before a busy one, then the nearest. Null: nobody. */
    static <T> T next(List<One<T>> all) {
        One<T> best = null;
        for (One<T> one : all) if (best == null || isBefore(one, best)) best = one;
        return best == null ? null : best.who;
    }

    private static boolean isBefore(One<?> one, One<?> best) {
        if (one.shoots != best.shoots) return best.shoots;
        if (one.busy != best.busy) return best.busy;
        return one.far < best.far;
    }

    /**
     * The side it attacks from (degrees, as yaw): the nearest to where it is that leaves the way before him free, and the players beside
     * him, and the other one at him. Too crowded for all that: the players and his way count, then his way alone.
     */
    public static double side(double own, double ahead, List<Double> players, List<Double> others) {
        return side(own, ahead, players, others, OFF_THE_OTHER);
    }

    /** As above; {@code each}: degrees between two of them. {@code ahead} NaN: he reels, and any side will do. */
    static double side(double own, double ahead, List<Double> players, List<Double> others, double each) {
        for (int strict = 2; strict >= 0; strict--) {
            for (int step = 0; step <= 180 / STEP; step++) {
                for (int way = -1; way <= 1; way += 2) {
                    double at = own + way * step * STEP;
                    if (apart(at, ahead) < OFF_HIS_WAY || strict > 0 && isNear(at, players, OFF_A_PLAYER) || strict > 1 && isNear(at, others, each)) continue;
                    return at;
                }
            }
        }
        return own;
    }

    /** Whether a side taken a moment ago will still do: nobody has come so near it that it is in a player's way. */
    static boolean stillGood(double side, List<Double> players, List<Double> others, double each) {
        return !isNear(side, players, OFF_A_PLAYER - STEP) && !isNear(side, others, each - STEP);
    }

    /** From {@code own} towards {@code side} the short way round him, at most so many degrees at once. */
    static double towards(double own, double side, double most) {
        double turn = ((side - own) % 360 + 540) % 360 - 180;
        return own + Math.max(-most, Math.min(most, turn));
    }

    private static boolean isNear(double at, List<Double> all, double least) {
        for (double one : all) if (apart(at, one) < least) return true;
        return false;
    }

    /** Between two directions, 0 to 180. */
    static double apart(double a, double b) {
        double off = Math.abs(a - b) % 360;
        return off > 180 ? 360 - off : off;
    }

    /** All the runs in a new order, those it can do; never the one it did last first, so nothing comes twice running. */
    public static List<Run> shuffled(boolean hasShield, Run last, Random random) {
        List<Run> all = new java.util.ArrayList<>(List.of(Run.values()));
        if (!hasShield) all.removeIf(Run::needsShield);
        java.util.Collections.shuffle(all, random);
        if (all.size() > 1 && all.get(0) == last) java.util.Collections.swap(all, 0, 1 + random.nextInt(all.size() - 1));
        return all;
    }
}
