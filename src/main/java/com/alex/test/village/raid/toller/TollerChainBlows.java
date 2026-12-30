package com.alex.test.village.raid.toller;

/**
 * Act two's blows with the bell on its chain: whom they meet and when. The sweep's round is the one of the clip "chain_sweep"
 * (tools/toller TollerBroken.SWEEP), so nobody is hit before the bell is seen to reach them. No Minecraft in here, so it is tested.
 */
public final class TollerChainBlows {

    /** Two beats after they begin they fall: the slam hits the ground, the ring flies off, and the sweep begins its round. */
    public static final int FALLS = TollerAct.TWO.beats(2);
    /** The same in that act: two beats in. */
    public static int falls(TollerAct act) {
        return act == TollerAct.THREE ? act.beats(2) : FALLS;
    }

    /** Until then he still turns after the one he means, in that act. */
    static int aimed(TollerAct act) {
        return falls(act) - (FALLS - AIMED);
    }

    /** So long each of them takes him. */
    static final int BEATS = 3;
    /** Until then he still turns after the one he means. */
    static final int AIMED = FALLS - 8;
    /** The sweep: from his right heel over his right side once round him, so many degrees a tick; it meets who stands this far off (blocks). */
    static final double SWEEP_FROM = -140, SWEEP_TURNS = 35, SWEEP_NEAR = 2, SWEEP_FAR = 5;
    static final double SWEEP_TICKS = 360 / SWEEP_TURNS;
    /** The slam: so far straight ahead of him, so wide. */
    static final double SLAM_FAR = 6, SLAM_WIDE = 1.5;
    /** Half hearts at normal difficulty. */
    static final float SWEEP_HURTS = 4, SLAM_HURTS = 5;
    /** So much of the slam goes through a shield. */
    static final float SLAM_THROUGH = 0.5F;
    /** For the slam he needs so much room over him. */
    static final double SLAM_ROOM = 4.6;
    static final double SWEEP_PUSH = 0.6, SWEEP_LIFT = 0.25, SLAM_PUSH = 0.9, SLAM_LIFT = 0.45;
    /** Beats of an eight-beat walk in which he strikes: every fourth, so none in the beat before a toll. */
    private static final int EVERY = 4;

    private TollerChainBlows() {}

    /** Whether he strikes in that beat after a toll (0: the first). */
    static boolean strikesAt(int beat) {
        return beat % EVERY == 0;
    }

    /** How far into the clip (ticks) the sweeping bell comes by somebody {@code left} degrees to the left of straight ahead of him. */
    static double passes(double left) {
        return passes(TollerAct.TWO, left);
    }

    static double passes(TollerAct act, double left) {
        return falls(act) + turned(left - SWEEP_FROM) / SWEEP_TURNS;
    }

    private static double turned(double degrees) {
        double turn = degrees % 360;
        return turn < 0 ? turn + 360 : turn;
    }

    /** {@code far}: from his middle to the near side of them (blocks); {@code middle}: to their middle. Close to him the chain goes over them. */
    static boolean sweepMeets(double far, double middle) {
        return middle >= SWEEP_NEAR && far <= SWEEP_FAR;
    }

    /** {@code ahead}, {@code aside}: their middle, seen from him (blocks); {@code half}: half as wide as they are. */
    static boolean slamMeets(double ahead, double aside, double half) {
        return ahead >= -half && ahead - half <= SLAM_FAR && Math.abs(aside) - half <= SLAM_WIDE / 2;
    }

    /** What he does to somebody that far off: null when only the ring reaches them. {@code last}: the one before, {@code luck}: 0 to 1. */
    static TollerClip pick(double far, TollerClip last, boolean hasRoom, double luck) {
        if (far > SLAM_FAR - 0.5) return null;
        if (!hasRoom) return far <= SWEEP_FAR ? TollerClip.CHAIN_SWEEP : null;
        if (far < SWEEP_NEAR || far > SWEEP_FAR - 0.5) return TollerClip.CHAIN_SLAM;
        // A ring or the flung bell before this one is no blow to change places with.
        if (last != TollerClip.CHAIN_SWEEP && last != TollerClip.CHAIN_SLAM) last = null;
        TollerClip other = last == TollerClip.CHAIN_SWEEP ? TollerClip.CHAIN_SLAM : TollerClip.CHAIN_SWEEP;
        return last == null ? luck < 0.5 ? TollerClip.CHAIN_SWEEP : TollerClip.CHAIN_SLAM : luck < 0.7 ? other : last;
    }
}
