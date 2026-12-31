package com.alex.test.village.golem.copper.errand;

/** When a golem comes for what a worker carries. No Minecraft types, so it can be tested. */
public final class CollectRules {

    private CollectRules() {}

    /** Fewer of one thing are no trip. */
    public static final int FEWEST = 8;
    /** Blocks to the nearest storage door from which it is worth a golem's way. */
    public static final int FAR = 16;

    /** From here on his bag is full enough: early enough to be there before he would walk himself. */
    public static boolean isFullEnough(int carried, int limit) { return limit > 0 && carried * 10 >= limit * 6; }

    /** How many of his largest pile go: a stack at most, 0 for no trip. */
    public static int goes(int pile, int stack) {
        int most = Math.min(pile, stack);
        return most >= Math.min(FEWEST, stack) ? most : 0;
    }
}
