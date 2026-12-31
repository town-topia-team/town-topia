package com.alex.test.village.villagers.builder.project;

/**
 * Why the Builder left a cell for later. Saved by its place in this list ({@link BuildProjects.Project#putOff}):
 * add new ones at the end only.
 */
public enum PutOff {
    /** Not known (an order from before 12-28). */
    NONE,
    /** Somebody stood there for three seconds. */
    SOMEBODY,
    /** Nothing there to hold it: a torch without its wall, sand over a hole. */
    NO_HOLD,
    /** He finds no place to do it from. */
    OUT_OF_REACH,
    /** What stands there can't be broken (bedrock). */
    TOO_HARD,
    /** A chest or the like that still holds something. */
    HOLDS_SOMETHING,
    /** The room of another building of the village. */
    ROOM,
    /** The place of its other half (a door's top, a bed's head) is taken. */
    OTHER_HALF,
    /** Placed four times, and gone again each time (leaves that wither, ice that melts). Only once the order is done. */
    WONT_STAY,
    /** Taking down: something that is not his hangs on it or stands on it, and would fall. */
    HOLDS_UP,
    /** Taking down: somebody sleeps in this bed. */
    IN_USE,
    /** An armour stand ({@link OrderStands}): something fills its place. */
    NO_ROOM,
    /** Taking down: somebody hung armour on this armour stand. */
    DRESSED,
    /** Somebody put a door, bed or window of their own there before he came to it; it stays. */
    YOURS,
    /** There was none of the block, and he was not to wait for it ({@link BuildProjects.Project#goesWithout}). Only once the order is done. */
    NONE_HAD;

    private static final PutOff[] ALL = values();

    /** Nothing he can do about it: he waits until a player has seen to it. */
    public boolean needsPlayer() {
        return this == HOLDS_SOMETHING || this == ROOM;
    }

    /** With whether something of the site stood in the cell, in one byte. The reason 0 is what older saves have. */
    byte save(boolean blocked) {
        return (byte) (ordinal() << 1 | (blocked ? 1 : 0));
    }

    static boolean blocked(byte saved) {
        return (saved & 1) != 0;
    }

    static PutOff of(byte saved) {
        int i = (saved & 0xFF) >> 1;
        return i < ALL.length ? ALL[i] : NONE;
    }
}
