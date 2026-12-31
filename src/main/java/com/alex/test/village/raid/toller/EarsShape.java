package com.alex.test.village.raid.toller;

/** How ringing ears look and sound, in numbers: the rings round the head, the edges of the own screen, how much is still heard. No Minecraft in here, so it is tested. */
public final class EarsShape {

    /** The ring's picture has so many pixels a side ({@code toller_ears.png}, painted by tools/toller/EarsArt.java by the same sums; a unit test compares them). */
    public static final int RING = 18;
    /** The ring closes in so many ticks, from so many times its size. */
    static final double CLOSES = 9, WIDE = 3.2;
    /** A blow on the bell all the same: the rings jump for so many ticks. */
    public static final double JOLTS = 9;
    /** Seconds: the sound falls away, comes up again a little, and is given back at the end. */
    private static final double FALLS = 0.12, STAYS = 0.6, SETTLES = 2.5, BACK = 0.9;
    /** What is left of the sound: at the blow, and until the toll is over. Never so little that a Wave goes unheard. */
    static final double LEAST = 0.2, RESTS = 0.45;

    private EarsShape() {}

    /** 1 on the beat of his march and quickly less; {@code since}: ticks since beat one. */
    public static double beat(double since, int every) {
        double into = since % every;
        if (into < 0) into += every;
        return Math.exp(-into / (every / 6.0));
    }

    /** How many times its own size a ring is, {@code age} ticks after the blow. */
    public static double size(double age, double beat, double jolt) {
        double k = Math.max(0, Math.min(1, age / CLOSES)), left = (1 - k) * (1 - k);
        return 1 + (WIDE - 1) * left + 0.13 * beat * k + 0.4 * jolt;
    }

    /** 1 at the jolt, 0 when it is over or there was none ({@code since} less than 0). */
    public static double jolt(double since) {
        if (since < 0 || since >= JOLTS) return 0;
        double left = 1 - since / JOLTS;
        return left * left;
    }

    /** How green the edges of the own screen are, 0 to 1. */
    public static double edges(double age, double beat, double jolt) {
        double blow = Math.max(0, 1 - Math.max(0, age) / 14);
        return Math.min(1, 0.30 + 0.35 * beat + 0.5 * blow * blow + 0.45 * jolt);
    }

    /** How far (degrees) that pixel lies from the nearest crack of the ring; below 0: there is no pixel. */
    public static double fromCrack(int x, int y) {
        double dx = x - (RING - 1) / 2.0, dy = y - (RING - 1) / 2.0, far = Math.hypot(dx, dy), turn = Math.toDegrees(Math.atan2(dy, dx)) + 180;
        if (far < 7.7 || far > 8.75) return -1;
        // Three cracks of different width: so one sees it turn.
        double gap = Math.min(apart(turn, 40), Math.min(apart(turn, 171) + 3, apart(turn, 283) + 5));
        return gap < 10 ? -1 : gap;
    }

    private static double apart(double a, double b) {
        double apart = Math.abs(a - b) % 360;
        return Math.min(apart, 360 - apart);
    }

    /** The share of the sound still heard so many seconds after the blow. */
    public static double heard(double seconds) {
        if (seconds <= 0) return 1;
        if (seconds < FALLS) return 1 + (LEAST - 1) * seconds / FALLS;
        if (seconds < STAYS) return LEAST;
        return LEAST + (RESTS - LEAST) * soft((seconds - STAYS) / SETTLES);
    }

    /** The same once it is over: from what it was then back to all of it. */
    public static double back(double from, double seconds) {
        return seconds >= BACK ? 1 : from + (1 - from) * soft(seconds / BACK);
    }

    /** How loud the ringing itself is so many seconds after the blow. */
    public static double rings(double seconds) {
        return 0.4 + 0.6 * Math.exp(-Math.max(0, seconds) / 1.6);
    }

    private static double soft(double k) {
        k = Math.max(0, Math.min(1, k));
        return k * k * (3 - 2 * k);
    }
}
