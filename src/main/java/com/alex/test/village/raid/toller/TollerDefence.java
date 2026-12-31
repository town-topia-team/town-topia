package com.alex.test.village.raid.toller;

/** What the village's own defenders can do against him, in numbers. No Minecraft in here, so it is tested. */
public final class TollerDefence {

    /** So near (blocks) a guard may try for the bell; an archer who sees it, from this far. */
    static final double GUARD_REACH = 12, ARCHER_REACH = 20;
    /** Between two runs at him and at a toll they stand so far off (blocks); in act two out of the reach of the bell on its chain. */
    static final double RING_FIRST = 4.5, RING_SECOND = 7;
    /** So many of them at most attack him, hold a called one or rush him at a time. */
    static final int MOST = 6;
    /** Under this share of its health a defender stays out of his reach. */
    static final float BACKS_OUT = 1 / 3F;
    /** A called villager is held back so long (ticks) by a defender from so near. */
    public static final int HOLDS = 25 * 20;
    static final double HOLD_REACH = 16;

    /** For a raid of about eleven tolls, as they come with defenders round him: alone, one guard wins 1 raid in 11 and four win 1 in 3. */
    private static final float[] CHANCES = {0, 1 / 6F, 0.2F, 0.235F, 0.27F};

    private TollerDefence() {}

    /** The whole village's one chance at a toll, by how many could try. */
    static float chance(int inReach) {
        return CHANCES[Math.max(0, Math.min(CHANCES.length - 1, inReach))];
    }

    /** {@code luck}: 0 to 1. */
    static boolean strikesTrue(int inReach, float luck) {
        return luck < chance(inReach);
    }

    public static double ring(TollerAct act) {
        return act.isChained() ? RING_SECOND : RING_FIRST;
    }

    public static boolean isFit(float health, float most) {
        return most > 0 && health / most >= BACKS_OUT;
    }

}
