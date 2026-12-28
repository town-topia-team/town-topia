package com.alex.test.village.villagers.cleric.rescue;

/**
 * The rules of the sick beds in an Infirmary: who lies in one, for how long, and where the cleric kneels beside it.
 * Plain numbers and choices without a game class, unit tested.
 */
public final class SickBedRules {

    /** Down to this share of his health somebody goes to bed. */
    public static final float GOES_AT = 0.5f;
    /** Lying there he gets half a heart back in this time: a heart in ten seconds. */
    public static final int HEAL_TICKS = 100;
    /** Up again after this long at the latest, well or not (starving he does not heal at all), and not back before this. */
    public static final int LONGEST_TICKS = 20 * 180, NOT_AGAIN_TICKS = 20 * 120;
    /** A bed he could not get to, or was driven out of: not again before this. */
    public static final int NO_WAY_TICKS = 20 * 60, DRIVEN_OUT_TICKS = 20 * 10;
    /** Woken from a night in it he is up for good: past the moment the next day begins. */
    public static final int UP_FOR_THE_DAY_TICKS = 1000;
    /** Very hungry with nothing to eat he waits this long for the cleric to bring something, then he gets up for it. */
    public static final int WAITS_FOR_FOOD_TICKS = 20 * 40;
    /** One round of the cleric's work at the bed is worth this many of its bandage. */
    public static final float VISIT_IN_BANDAGES = 2f;
    /** A cleric this close that has him for its patient already: he waits for it where he is. */
    public static final double CLERIC_NEAR = 8.0;
    /** No bed rest with a monster this close. */
    public static final double MONSTER_NEAR = 16.0;

    private SickBedRules() {}

    /** @param fellToday a cleric got him up from the ground today: he stays in bed until the next morning */
    public static boolean goes(float health, float maxHealth, boolean fellToday) {
        return fellToday || health <= maxHealth * GOES_AT;
    }

    /** @param lain how long he has been in the bed */
    public static boolean stays(float health, float maxHealth, boolean fellToday, int lain) {
        return fellToday || health < maxHealth - 0.01f && lain < LONGEST_TICKS;
    }

    /** How many guards on duty may lie in bed at one time: every second one, so somebody always keeps watch, but a lone guard may. */
    public static int guardsInBed(int onDuty) {
        return Math.max(1, onDuty / 2);
    }

    // ------------------------------------------------------------------ where the cleric is (tools/cleric/Ward.java)

    /** Where the bed's pillow is for the cleric beside it: the clips are made for these three. */
    public enum Side { PILLOW_LEFT, PILLOW_RIGHT, FOOT_END }

    /** A sleeper's feet from the middle of the bed's head block (animation/BedCarry, tools/bed/CLAUDE.md), in px. */
    private static final double FEET = 24.24;
    /** In px: how far up the bed from its foot end the cleric is, and how far from its middle line. */
    private static final double TEND_UP = 20, TEND_OFF = 14.6, TEND_END = -5.4, FEED_UP = 10.9, FEED_OFF = 19.7, FEED_END = -8.7;

    /**
     * Where the cleric is for its work, and which way it looks.
     *
     * @param towardX the way from the bed's foot to its head, one step
     * @return x, z, yaw
     */
    public static double[] beside(int headX, int headZ, int towardX, int towardZ, Side side, boolean feeding) {
        double up = side == Side.FOOT_END ? feeding ? FEED_END : TEND_END : feeding ? FEED_UP : TEND_UP;
        double off = side == Side.FOOT_END ? 0 : feeding ? FEED_OFF : TEND_OFF;
        int lookX = side == Side.FOOT_END ? towardX : side == Side.PILLOW_LEFT ? -towardZ : towardZ;
        int lookZ = side == Side.FOOT_END ? towardZ : side == Side.PILLOW_LEFT ? towardX : -towardX;
        double down = (FEET - up) / 16;
        return new double[]{headX + 0.5 - towardX * down - lookX * off / 16, headZ + 0.5 - towardZ * down - lookZ * off / 16,
                Math.toDegrees(Math.atan2(-lookX, lookZ))};
    }
}
