package com.alex.test.village.golem;

/** Whom a golem walks up to, and how it gives the flower. No Minecraft types, so it can be tested. */
final class GolemPick {

    enum Style { OFFER, KNEEL, PICK }

    private GolemPick() {}

    /**
     * How much it likes the thought of giving this villager its flower: nearer is better, its friend and children come
     * first. 0: not this one.
     */
    static double liking(double distance, double most, boolean friend, boolean child) {
        if (distance > most) return 0;
        double near = 1 - 0.5 * distance / most;
        return near * (friend ? 3 : child ? 2.5 : 1);
    }

    /** Kneels for a child; otherwise picks a fresh one off the grass or holds one out, turn about. */
    static Style style(boolean child, boolean onGrass, int given) {
        if (child) return Style.KNEEL;
        return onGrass && given % 2 == 0 ? Style.PICK : Style.OFFER;
    }

    /** The time of day a golem feels like it: its own hour, spread between morning and late afternoon. */
    static int hour(long seed) {
        return 1000 + (int) Math.floorMod(seed, 8500L);
    }
}
