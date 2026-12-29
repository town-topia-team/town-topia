package com.alex.test.village.raid;

import java.util.random.RandomGenerator;

/**
 * The Raiding Thief's numbers and small decisions (docs/features/raids/2026-12-22-raiding-thief.plan.md).
 *
 * <p>No Minecraft types: unit-tested on a plain JVM.
 */
public final class ThiefMath {

    /** Easy to kill, as the user asked (12-22). */
    public static final double MAX_HEALTH = 10.0;
    /** About 4.4 blocks a second at a run: a sprinting player (5.6) catches it, a walking one (4.3) does not. */
    public static final double MOVE_SPEED = 0.32;
    public static final double RUN = 1.0;
    /** Of its run (Minecraft's pace goes with the square): about 1.4 blocks a second. */
    public static final double SNEAK = 0.56;
    public static final double KNIFE_DAMAGE = 3.0;

    /** Somebody this near who can see it: it is found out. */
    public static final double SPOT_RANGE = 6.0;
    /** While it fills its bag: anybody it sees this near, and it runs. */
    public static final double DANGER_RANGE = 10.0;
    /** In a fight: nobody this near for {@link #CALM_TICKS}, and it sneaks on. */
    public static final double FIGHT_RANGE = 12.0;
    public static final int CALM_TICKS = 10 * 20;
    /** A foe near but out of its reach for this long: it runs home. */
    public static final int NO_REACH_TICKS = 10 * 20;
    /** Hands up, then the knife: the length of that clip. */
    public static final int FOUND_TICKS = 40;

    /** On tiptoe from this near the first houses; a jog again past the second. */
    public static final double SNEAK_FROM = 40.0;
    public static final double JOG_FROM = 46.0;
    /** Its bag is full at this many stacks; one goes in every three seconds (two for each round of the clip). */
    public static final int BAG_STACKS = 6;
    public static final int STACK_TICKS = 60;

    /** It leaves the camp at a random moment this long after the horn. */
    private static final int SET_OFF_MIN = 15 * 20;
    private static final int SET_OFF_MAX = 35 * 20;
    /** Times each of them goes out in one raid; after that it stays at the camp. */
    public static final int TRIPS = 2;
    /** A breather at the camp between two trips. */
    private static final int REST_MIN = 5 * 20;
    private static final int REST_MAX = 15 * 20;

    /** The knife clip goes round once in this many ticks, and cuts at these two moments of it. */
    private static final int KNIFE_ROUND = 25;
    private static final int FIRST_CUT = 9;
    private static final int SECOND_CUT = 21;

    /** The Toller's thief: so much of what lies in storage (its worth) he takes at most in one raid. */
    public static final double TOLLER_SHARE = 0.15;
    /** The most his bag holds, in the richest village (a double chest). */
    public static final int TOLLER_BAG_MOST = 54;
    /** However big his bag, he has it full after about so many grabs (three seconds each). */
    private static final int TOLLER_GRABS = 10;

    private ThiefMath() {}

    /** Thieves a warband brings: none to a village's first raid, then one, and two from the strongest. */
    public static int thieves(int raidsSeen, int tier) {
        if (raidsSeen <= 0) return 0;
        return tier >= 3 ? 2 : 1;
    }

    /** Thieves a Bad Omen raid brings, whatever the village has been through: one, two from Bad Omen III. */
    public static int omenThieves(int omenLevel) {
        return omenLevel >= 3 ? 2 : 1;
    }

    /**
     * How many of a pile of {@code count} go in the bag: half of it (the bigger half), and no more than the raid may still
     * take ({@code left}, with each one worth {@code each}), but always one.
     */
    public static int share(int count, double each, double left) {
        int half = (count + 1) / 2;
        if (each <= 0 || half * each <= left) return half;
        return Math.max(1, (int) (left / each));
    }

    /**
     * Stacks the bag of the Toller's thief holds with {@code piles} in the village's storage: his share of them, since he takes
     * whole piles and the dearest first. Never less than another thief's.
     */
    public static int tollerBag(int piles) {
        return Math.max(BAG_STACKS, Math.min(TOLLER_BAG_MOST, (int) Math.ceil(TOLLER_SHARE * piles)));
    }

    /** Stacks he takes in one grab. */
    public static int tollerGrab(int bag) {
        return Math.max(1, (bag + TOLLER_GRABS - 1) / TOLLER_GRABS);
    }

    /** How many of a pile of {@code count}, each worth {@code each}, he may take with {@code left} still open: none when one alone is too dear. */
    public static int fill(int count, double each, double left) {
        if (count <= 0 || each <= 0 || left <= 0) return 0;
        return (int) Math.min(count, Math.floor(left / each + 1.0e-6));
    }

    /** Whether somebody on his way still gets nearer. Off a known way his patience wears out four times as fast. */
    public static final class Patience {
        private static final double NEARER = 2.0;
        private static final int OFF_ROUTE = 4;
        private final int most;
        private double nearest = Double.MAX_VALUE;
        private int worn;

        /** {@code most}: ticks on a known way without getting nearer. */
        public Patience(int most) {
            this.most = most;
        }

        /** One tick, {@code distance} blocks from where he wants to be. True: he gets nowhere. */
        public boolean isOut(double distance, boolean onRoute) {
            if (distance <= nearest - NEARER) {
                nearest = distance;
                worn = 0;
                return false;
            }
            worn += onRoute ? 1 : OFF_ROUTE;
            return worn > most;
        }
    }

    /** Ticks after the horn at which it sets off. */
    public static int setOffTicks(RandomGenerator rng) {
        return SET_OFF_MIN + rng.nextInt(SET_OFF_MAX - SET_OFF_MIN + 1);
    }

    /** Ticks of rest at the camp before the next trip. */
    public static int restTicks(RandomGenerator rng) {
        return REST_MIN + rng.nextInt(REST_MAX - REST_MIN + 1);
    }

    /** The knife cuts on this tick, {@code clipTicks} after the standing knife clip was started (its blend included). */
    public static boolean cuts(int clipTicks) {
        int into = clipTicks - ThiefClip.KNIFE_STAND.blendTicks();
        if (into <= 0) return false;
        int at = into % KNIFE_ROUND;
        return at == FIRST_CUT || at == SECOND_CUT;
    }

    /** From its feet it gets a hand into a container whose middle is this far off: a shelf above its head included. */
    public static boolean reaches(double dx, double dy, double dz) {
        return dx * dx + dz * dz <= 2.3 * 2.3 && dy >= -1.6 && dy <= 3.6;
    }

    /** On tiptoe now, this far from the nearest house? {@code sneaking}: it is already. */
    public static boolean sneaks(double toHouses, boolean sneaking) {
        return toHouses < (sneaking ? JOG_FROM : SNEAK_FROM);
    }

    /**
     * The angles (radians) that show the same turn as {@code from} and lie nearest {@code to}: whole turns taken off, and
     * the other way of writing any turn made Z, then Y, then X (x + 180, 180 - y, z + 180) when that one is nearer.
     */
    public static float[] nearestTurn(float[] from, float[] to) {
        float[] same = nearestWhole(from[0], from[1], from[2], to);
        float half = (float) Math.PI;
        float[] other = nearestWhole(from[0] + half, half - from[1], from[2] + half, to);
        return apart(other, to) < apart(same, to) ? other : same;
    }

    private static float[] nearestWhole(float x, float y, float z, float[] to) {
        return new float[] {nearestWhole(x, to[0]), nearestWhole(y, to[1]), nearestWhole(z, to[2])};
    }

    private static float nearestWhole(float angle, float to) {
        float turn = (float) (2.0 * Math.PI);
        return angle - turn * Math.round((angle - to) / turn);
    }

    private static float apart(float[] a, float[] b) {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]);
    }
}
