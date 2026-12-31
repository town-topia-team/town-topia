package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner;

/** Why there is none of a block an order needs. Saved by name; the words are made where they are read. */
public enum ShortWhy {
    /** Nothing that helps the player: there simply is none, and it can't be made. */
    NONE,
    /** It could be made, but there is nothing to make it from. */
    NO_INPUTS,
    NO_STONECUTTER, NO_TABLE, NO_FURNACE, NO_FUEL,
    PACK_FULL,
    /** Storage had less than he went for. */
    TOO_LITTLE,
    FAR_STORAGE,
    OFF_SITE,
    FAR_STONECUTTER, FAR_TABLE, FAR_FURNACE,
    BUSY_STONECUTTER, BUSY_TABLE, BUSY_FURNACE,
    /** It could be made of the last logs, coal or iron, which the village keeps. */
    KEEPS_LAST,
    /** There is a way to make it, but his setting for it is off. */
    MAKING_OFF;

    public static ShortWhy of(MaterialPlanner.Why why) {
        return switch (why) {
            case NONE, NO_RECIPE -> NONE;
            case NO_INPUTS -> NO_INPUTS;
            case NO_STONECUTTER -> NO_STONECUTTER;
            case NO_FURNACE -> NO_FURNACE;
            case NO_TABLE -> NO_TABLE;
            case NO_FUEL -> NO_FUEL;
            case PACK_FULL -> PACK_FULL;
        };
    }

    public static ShortWhy noStation(MaterialPlanner.Kind kind) {
        return pick(kind, NO_STONECUTTER, NO_TABLE, NO_FURNACE);
    }

    public static ShortWhy farStation(MaterialPlanner.Kind kind) {
        return pick(kind, FAR_STONECUTTER, FAR_TABLE, FAR_FURNACE);
    }

    public static ShortWhy busyStation(MaterialPlanner.Kind kind) {
        return pick(kind, BUSY_STONECUTTER, BUSY_TABLE, BUSY_FURNACE);
    }

    private static ShortWhy pick(MaterialPlanner.Kind kind, ShortWhy cut, ShortWhy craft, ShortWhy smelt) {
        return switch (kind) {
            case CUT -> cut;
            case CRAFT -> craft;
            case SMELT -> smelt;
        };
    }

    /** The reason saved under this name; NONE for one this version does not know. */
    static ShortWhy byName(String name) {
        for (ShortWhy why : values()) if (why.name().equals(name)) return why;
        return NONE;
    }

    /** For the brackets after the block's name; "" for {@link #NONE}. */
    public String words() {
        return switch (this) {
            case NONE -> "";
            case NO_INPUTS -> Tr.s("screen.dynamicvillages.build_short.no_inputs", "nothing to spare in storage to make it from");
            case NO_STONECUTTER -> Tr.s("screen.dynamicvillages.build_short.no_stonecutter", "no stonecutter in a storage room");
            case NO_TABLE -> Tr.s("screen.dynamicvillages.build_short.no_table", "no crafting table in a storage room");
            case NO_FURNACE -> Tr.s("screen.dynamicvillages.build_short.no_furnace", "no furnace in a storage room");
            case NO_FUEL -> Tr.s("screen.dynamicvillages.build_short.no_fuel", "no spare coal or wood for the furnace");
            case PACK_FULL -> Tr.s("screen.dynamicvillages.build_short.pack_full", "no room in the Builder's pack");
            case TOO_LITTLE -> Tr.s("screen.dynamicvillages.build_short.too_little", "storage had too little");
            case FAR_STORAGE -> Tr.s("screen.dynamicvillages.build_short.far_storage", "no way to the chest that has it");
            case OFF_SITE -> Tr.s("screen.dynamicvillages.build_short.off_site", "no way off the site");
            case FAR_STONECUTTER -> Tr.s("screen.dynamicvillages.build_short.far_stonecutter", "no way to the stonecutter");
            case FAR_TABLE -> Tr.s("screen.dynamicvillages.build_short.far_table", "no way to the crafting table");
            case FAR_FURNACE -> Tr.s("screen.dynamicvillages.build_short.far_furnace", "no way to the furnace");
            case BUSY_STONECUTTER -> Tr.s("screen.dynamicvillages.build_short.busy_stonecutter", "the stonecutter was busy");
            case BUSY_TABLE -> Tr.s("screen.dynamicvillages.build_short.busy_table", "the crafting table was busy");
            case BUSY_FURNACE -> Tr.s("screen.dynamicvillages.build_short.busy_furnace", "the furnace was busy");
            case KEEPS_LAST -> Tr.s("screen.dynamicvillages.build_short.keeps_last", "the village keeps its last 32 logs, 16 coal and 16 iron");
            case MAKING_OFF -> Tr.s("screen.dynamicvillages.build_short.making_off", "Make Missing Blocks is off");
        };
    }
}
