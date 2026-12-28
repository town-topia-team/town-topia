package com.alex.test.village.villagers.tradesman;

import java.util.ArrayList;
import java.util.List;

/** What would help a Merchant Stall sell more, for its window (12-28). No Minecraft types. */
public final class StallTips {

    /** What helps most first. */
    public enum Kind {
        /** Items without the village's mark: the tradesman never touches them, so they only take up room. */
        FOREIGN,
        /** Every slot is taken, so the emeralds have nowhere to go. */
        FULL,
        /** An open-air stall works without a barrel, but then there is no sell box. */
        BARREL,
        /** The merchant's purse is empty. */
        PURSE
    }

    /** {@code count}: for FOREIGN how many items. */
    public record Tip(Kind kind, int count) {}

    private StallTips() {}

    /**
     * @param foreign   items in the barrels from outside the village
     * @param barrels   how many barrels there are, with {@code used} of their {@code slots} taken
     * @param openAir   a stall without a room; in a room a missing barrel is a fault, not a tip
     * @param purseDry  the merchant is here and has no emeralds left
     */
    public static List<Tip> of(int foreign, int barrels, int used, int slots, boolean openAir, boolean purseDry) {
        List<Tip> tips = new ArrayList<>();
        if (foreign > 0) tips.add(new Tip(Kind.FOREIGN, foreign));
        if (slots > 0 && used >= slots) tips.add(new Tip(Kind.FULL, 0));
        if (openAir && barrels == 0) tips.add(new Tip(Kind.BARREL, 0));
        if (purseDry) tips.add(new Tip(Kind.PURSE, 0));
        return List.copyOf(tips);
    }
}
