package com.alex.test.village.social;

import javax.annotation.Nullable;

/**
 * How far apart two stand who talk. The moves are made for one and a half blocks; two may start a talk at less than one.
 * Then they step back ({@code brain/TalkTouches}), or keep to moves that stay small ({@link TalkMoves#whenClose}).
 *
 * <p>No Minecraft in here (plain JUnit tests).
 */
public final class TalkRoom {

    /** Nearer than this, middle to middle, many moves would go into the other one. */
    public static final double CLOSE = 1.35;
    /** So far apart they go if there is room: two wide hats need a little more than the moves do. */
    public static final double WANTED = 1.7;
    /** Where they end is a hair off where they were sent. */
    private static final double SPARE = 0.02;

    public static boolean isClose(double apart) { return apart < CLOSE; }

    /**
     * How far each of two who stand {@code apart} steps back: the same for both, or whoever has more room does more.
     *
     * @param room  how far the one can step back, and {@code others} the other one
     * @return {the one, the other}; null: they stand well as it is, or there is no room to get out of {@link #CLOSE}
     */
    @Nullable
    public static double[] share(double apart, double room, double others) {
        if (!isClose(apart)) return null;
        double need = WANTED - apart;
        double one = Math.min(need / 2, room);
        double other = Math.min(need - one, others);
        one = Math.min(need - other, room);
        return apart + one + other < CLOSE + SPARE ? null : new double[] {one, other};
    }

    private TalkRoom() {}
}
