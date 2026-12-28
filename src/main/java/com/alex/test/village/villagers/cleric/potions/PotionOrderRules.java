package com.alex.test.village.villagers.cleric.potions;

/** The counting of potion orders. A brew gives three, so an order is always a number of brews. No Minecraft classes. */
public final class PotionOrderRules {
    private PotionOrderRules() {}

    public static final int BATCH = 3;
    public static final int MAX_ONCE = 27, MAX_ALWAYS = 9, MAX_ROWS = 12;

    /** The nearest number of whole brews an order may be for. */
    public static int count(int asked, boolean once, int made) {
        int most = once ? MAX_ONCE : MAX_ALWAYS, least = once ? Math.max(BATCH, made) : BATCH;
        int whole = (Math.max(0, Math.min(asked, most)) + BATCH - 1) / BATCH * BATCH;
        return Math.min(most, Math.max(whole, (least + BATCH - 1) / BATCH * BATCH));
    }

    /** Bottles still to brew: the rest of a once order, or what an always order is short. */
    public static int toMake(boolean once, int count, int made, int held) {
        return Math.max(0, count - (once ? made : held));
    }

    /** Brews to begin now: never one that would give more than was asked for. */
    public static int brews(boolean once, int count, int made, int held) {
        return toMake(once, count, made, held) / BATCH;
    }

    /** The cleric's own belt comes first: orders wait while it holds fewer than half its bottles. */
    public static boolean ownBeltFirst(int bottles, int most) {
        return bottles * 2 < most;
    }
}
