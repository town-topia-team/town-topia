package com.alex.test.village.golem;

/**
 * The ways a village's golem fights and their numbers. No Minecraft types, so it can be tested. The ticks are the
 * moments of the clips (tools/golem/GolemFights.java): change both.
 */
enum GolemBlow {
    /** Minecraft's own. */
    SWING(1.0, 0),
    /** Runs at one farther off and rams it. */
    CHARGE(1.35, 0.35),
    /** Both fists on the ground: everyone round it. */
    SLAM(1.4, 0.4),
    /** The straight arm mows what stands in front. */
    SWEEP(1.2, 0.45),
    /** Picks one up and throws it, best of all at another. */
    THROW(1.3, 0.35),
    /** Only with a tower shield: through the shield into whoever stands before it. */
    BASH(1.05, 0.6),
    /** Only a Colossus: one foot, and everybody round it leaves the ground. */
    STOMP(1.2, 0.55);

    static final int SLAM_HITS = 14, SWEEP_HITS = 11, GRABS = 9, LIFTED = GRABS + 6, TOSSES = 26;
    /** A player's game shows other creatures this many ticks late, but the golem's hands at once: the one it holds goes ahead by as much. */
    public static final int AHEAD = 3;
    /** Running up, and from the shoulder starting to lift until it hits. */
    static final int CHARGE_WINDS_UP = 8, CHARGE_LIFTS = 2, CHARGE_MOST = 40;
    static final double CHARGE_FROM = 5, CHARGE_TO = 12, CHARGE_SPEED = 0.34, CHARGE_REACH = 2.1, CHARGE_WAY = 0.75;
    static final double SLAM_AHEAD = 1.2, SLAM_RADIUS = 3.2, SWEEP_REACH = 3.4, SWEEP_HALF_ANGLE = 80;
    static final int BASH_HITS = 10, BASH_SLOWS = 40;
    static final double BASH_REACH = 3.0, BASH_HALF_ANGLE = 60, BASH_PUSH = 1.5;
    static final int STOMP_HITS = 17, STOMP_SLOWS = 30;
    static final double STOMP_REACH = 4.2;
    /** The ring of the rune fists: how fast it runs outwards, blocks a tick. */
    static final double RING_PACE = 0.8;
    static final double GRAB_REACH = 2.9, THROW_SPEED = 1.15, THROW_UP = 0.32, THROW_AIMS_WITHIN = 10;
    /** A breath after a move before the next one. */
    static final int PAUSE = 6;
    /** Every hit is this much stronger or weaker, by chance. */
    static final double SPREAD = 0.2;

    /** Share of the golem's strength for the one it went for, and for the others it catches. */
    final double aimed, others;

    GolemBlow(double aimed, double others) {
        this.aimed = aimed;
        this.others = others;
    }

    /** {@code strength}: the golem's attack damage; {@code chance}: 0 to 1. */
    float damage(double strength, boolean aimedAt, double chance) {
        return (float) (strength * (aimedAt ? aimed : others) * (1 - SPREAD + 2 * SPREAD * chance));
    }

    /** Whether something that way and that far is caught by the sweep: {@code off} degrees beside straight ahead. */
    static boolean inSweep(double distance, double off, double halfWidth) {
        return distance - halfWidth <= SWEEP_REACH && (Math.abs(off) <= SWEEP_HALF_ANGLE || distance < 1.4 && Math.abs(off) <= 110);
    }

    /** Where the middle of the one it holds is, blocks ahead of the golem and up: rows are ticks from {@link #GRABS}. The clip's hands are there. */
    private static final double[][] HELD = {
            {1.19, 0.94}, {1.18, 0.96}, {1.17, 1.00}, {1.16, 1.03}, {1.21, 1.20}, {1.28, 1.44}, {1.33, 1.71}, {1.34, 1.88}, {1.26, 2.17},
            {1.07, 2.56}, {0.83, 2.91}, {0.65, 3.08}, {0.41, 3.18}, {0.19, 3.28}, {0.10, 3.27}, {0.10, 3.24}, {0.52, 3.09}, {1.19, 2.81}};

    /** The same for a golem with somebody on its shoulder, which never lifts it past him (clip {@code throw_carrying}). */
    private static final double[][] HELD_CARRYING = {
            {1.19, 0.94}, {1.19, 0.96}, {1.19, 1.00}, {1.19, 1.06}, {1.24, 1.18}, {1.33, 1.36}, {1.38, 1.50}, {1.38, 1.60}, {1.38, 1.67},
            {1.37, 1.67}, {1.30, 1.50}, {1.22, 1.31}, {1.16, 1.15}, {1.13, 1.06}, {1.19, 1.13}, {1.30, 1.32}, {1.49, 1.78}, {1.59, 2.13}};

    static double heldAhead(int tick, boolean carrying) {
        return held(tick, carrying)[0];
    }

    static double heldUp(int tick, boolean carrying) {
        return held(tick, carrying)[1];
    }

    private static double[] held(int tick, boolean carrying) {
        return (carrying ? HELD_CARRYING : HELD)[Math.max(0, Math.min(HELD.length - 1, tick - GRABS))];
    }
}
