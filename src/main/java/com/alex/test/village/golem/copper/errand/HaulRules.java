package com.alex.test.village.golem.copper.errand;

/** What may go from a storage room to the main one. One way only, so nothing is ever carried back and forth. No Minecraft types, so it can be tested. */
public final class HaulRules {

    private HaulRules() {}

    /** What the player's settings say about a thing in a chest. */
    public enum Belongs {
        /** Set to Nothing, or upgraded to change what is in it: the player's own. */
        OWN,
        /** Asked for by name: an item frame, picked items. */
        NAMED,
        /** One of the chest's categories. */
        CATEGORY,
        /** The chest takes anything. */
        FREE,
        /** The chest does not take this any more. */
        WRONG;

        /** Whether the player set the chest up for this thing: it may be brought there from any room. */
        public boolean isMeant() { return this == NAMED || this == CATEGORY; }
    }

    /**
     * An item frame counts before picked items, those before the categories.
     *
     * @param named    a frame hangs on it or items are picked
     * @param byName   ... and this thing is one of them
     * @param nothing  set to Nothing
     * @param anything set to Anything, whatever is kept out
     * @param accepts  the categories take it
     * @param changes  an upgrade in it turns things into others or deletes them
     */
    public static Belongs belongs(boolean named, boolean byName, boolean nothing, boolean anything, boolean accepts, boolean changes) {
        if (changes) return Belongs.OWN;
        if (named) return byName ? Belongs.NAMED : Belongs.WRONG;
        if (nothing) return Belongs.OWN;
        if (!accepts) return Belongs.WRONG;
        return anything ? Belongs.FREE : Belongs.CATEGORY;
    }

    /** Which goes first out of a room, 0 for not at all. A category's chest gives only while it is {@link #spills}. */
    public static int rank(Belongs belongs, boolean locked, boolean spills) {
        if (locked) return 0;
        return switch (belongs) {
            case OWN, NAMED -> 0;
            case CATEGORY -> spills ? 1 : 0;
            case FREE -> 1;
            case WRONG -> 2;
        };
    }

    /** A category's chest gives from over three quarters full down to half, so villagers find room and nothing goes one by one. */
    public static boolean spills(boolean didSo, double full) {
        return didSo ? full > 0.5 : full > 0.75;
    }

    /** Up to here a category's chest in another room takes loads: well below where it {@link #spills}, or things would be carried on to the main room. */
    public static final double TAKES_TO = 0.5;

    /** Only a room more than half full gives anything away. */
    public static boolean gives(int usedSlots, int slots) {
        return slots > 0 && usedSlots * 2 > slots;
    }

    /** The main room keeps a tenth of its slots for the villagers. */
    public static boolean hasRoom(int usedSlots, int slots) {
        return slots > 0 && usedSlots * 10 < slots * 9;
    }

    /**
     * How many go in one trip: a stack at most, a stack always stays for those who work nearby, and what is held back in the village is not touched.
     * Nothing under a quarter of a stack: that is no trip.
     */
    public static int goes(int inRoom, int stack, int notHeldBack) {
        int most = Math.min(stack, Math.min(inRoom - stack, notHeldBack));
        return most * 4 >= stack ? Math.max(0, most) : 0;
    }

    /** ... and not more than is in the chest it goes to; a few pieces are no trip either. */
    public static int fromOneChest(int goes, int inChest, int stack) {
        int most = Math.min(goes, inChest);
        return most * 4 >= stack ? Math.max(0, most) : 0;
    }

    /**
     * Whether it is worth waiting for: there within {@code ticks}, and no later than they would be back from the chest by themselves. Blocks as the crow flies,
     * paces in blocks a tick; roads bend, and picking up and handing over take a while.
     */
    public static boolean isWorthWaiting(double blocks, double pace, double ownWay, double ownPace, int ticks) {
        double comes = takes(blocks, pace);
        return pace > 0 && comes <= ticks && comes <= ownWay * 2 * 1.4 / ownPace + 60;
    }

    /** Ticks for that many blocks as the crow flies, hands and doors included. */
    public static double takes(double blocks, double pace) { return blocks * 1.4 / pace + 60; }
}
