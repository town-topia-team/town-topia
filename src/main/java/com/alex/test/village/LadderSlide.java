package com.alex.test.village;

/** How fast a villager nobody steers comes down a ladder. No Minecraft in here (unit test). */
public final class LadderSlide {

    /** Blocks a tick, down: Minecraft's own limit for a player (3 blocks a second). */
    public static final double LIMIT = -0.15;

    private LadderSlide() {}

    /** The speed up (+) or down (-) it goes on with: never down faster than the limit. */
    public static double held(double up) {
        return Math.max(up, LIMIT);
    }
}
