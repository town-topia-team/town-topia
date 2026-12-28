package com.alex.test.animation;

import java.util.List;

/**
 * What somebody on a chair is busy with for a while: a loop of the whole body, with the things it uses drawn along their own
 * paths (tools/everyday, n5 to n7; {@code everyday_props/<clip>_<item>.json}). The things are only shown: no item is taken,
 * made or used up. The server says which (NpcEntity {@code setSeatWork}); the villager's animation state stays the chair's.
 *
 * <p>No Minecraft types in here: it is unit tested (EverydayClipsTest).
 */
public enum SeatWork {
    WRITE("home_write", 160, "writable_book", "feather"),
    CARVE("home_carve", 160, "stick", "iron_sword"),
    MEND("home_mend", 160, "leather", "string"),
    /** A child leaning in to a story. */
    LISTEN("story_lean", 160),
    /** The evening after somebody of the house has died. */
    ALONE("mourn_alone", 200),
    /** Awake in the dark, on a chair away from any table. */
    NIGHT("night_sit", 160),
    /** The drink of a meal, for a bottle of water at night: once through, then its last picture. */
    DRINK("eat_drink_sit", EatStyle.TICKS, "potion");

    public final String clip;
    public final int ticks;
    public final List<String> items;

    SeatWork(String clip, int ticks, String... items) {
        this.clip = clip;
        this.ticks = ticks;
        this.items = List.of(items);
    }

    /** Made for a table a whole block high in front of the chair. */
    public boolean atTable() {
        return this != NIGHT && this != DRINK;
    }

    /** Where {@code item} is: the name of its path. */
    public String path(String item) {
        return this == DRINK ? clip : clip + "_" + item;
    }
}
