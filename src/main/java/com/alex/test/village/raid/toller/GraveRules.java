package com.alex.test.village.raid.toller;

/** The Grave, in numbers: dead hands under everybody near, the ground shakes first, and whoever still stands there is held. No Minecraft in here. */
public final class GraveRules {

    /** So far from him, and so much higher or lower (blocks). */
    static final double FAR = 16, STEEP = 6;
    /** Ticks: the ground shakes, the hands come out, they close; and how long they hold. */
    public static final int SHAKES = 10, CLOSES = SHAKES + 8, HOLDS = 60;
    /** Whoever is off by more than this, or so high over the ground, is not caught; whoever is carried so far off is let go. */
    static final double REACH = 0.9, OVER = 0.6, TORN = 2.2;
    static final float HURTS = 2;

    private GraveRules() {}

    static boolean isNear(double off, double higher) {
        return off <= FAR && Math.abs(higher) <= STEEP;
    }

    /** {@code late}: how many ticks later what they did gets here. */
    static boolean isMoment(int age, int late) {
        return age == CLOSES + late;
    }

    static boolean catches(double off, double feet) {
        return off <= REACH && feet < OVER && feet > -OVER;
    }
}
