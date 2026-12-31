package com.alex.test.village.golem.day;

/** How a thrown ball flies in Minecraft: each tick on by its speed, then the speed a hundredth less and a little further down. No Minecraft types. */
final class SnowFlight {

    private static final double DRAG = 0.99;

    private SnowFlight() {}

    /** The speed along one axis with which it is {@code far} further on after so many ticks; {@code falls}: what gravity takes a tick, 0 sideways. */
    static double speed(double far, int ticks, double falls) {
        double share = 1, reach = 0, drop = 0, dropped = 0;
        for (int i = 0; i < ticks; i++) {
            reach += share;
            dropped += drop;
            share *= DRAG;
            drop = drop * DRAG + falls;
        }
        return (far + dropped) / reach;
    }
}
