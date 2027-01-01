package com.alex.test.village.villagers.butcher;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import net.minecraft.nbt.CompoundTag;

/**
 * Why the butcher is not working ("Needs a lead", "Needs a sword", "Needs a Butchery"),
 * or empty while it can. Since 12-04 each line is also a shared {@link WorkReason}
 * (the villager screen and, since round 5, the Butchery window show that, translated);
 * the English here is for the diary and the away run's log. A new line needs a case in
 * {@link #reason}.
 */
public final class ButcherStatus {

    private static final String TAG_STATUS = "ButcherStatus";

    /** Its work switched off on its Settings page (round 17; grey on the villager screen). */
    public static final String SWITCHED_OFF = "Switched off";
    public static final String NEEDS_LEAD = "Needs a lead";
    public static final String NEEDS_SWORD = "Needs a sword";
    public static final String NEEDS_RANCH = "Needs a Ranch";
    public static final String NEEDS_BUTCHERY = "Needs a Butchery";
    public static final String NEEDS_CHOPPING_BLOCK = "Needs a chopping block";
    public static final String TOO_FAR = "Butchery too far from the Ranch";
    /** Too many animals given up at the Butchery lately: no culls there until the next morning. */
    public static final String PAUSED = "Paused: animals kept getting stuck at the Butchery\n"
            + "No more animals go there until tomorrow morning.\n"
            + "Fix the room, then right-click the Butchery token and press Try again now.";
    /** The same pause, because animals were still alive after the blows: the room is not at fault. */
    public static final String PAUSED_SURVIVED = "Paused: animals kept surviving the blows\n"
            + "No more animals go to the Butchery until tomorrow morning. The room is fine.\n"
            + "To try sooner, right-click the Butchery token and press Try again now.";
    /** The pack has no room for meat and storage will not take what it could bank. */
    public static final String STORAGE_FULL = "Storage is full";
    /** The pack has no room for meat and everything in it is something the butcher keeps. */
    public static final String PACK_FULL = "Pack is full";

    private ButcherStatus() {}

    public static String get(NpcEntity npc) {
        return npc.getBrainData().getString(TAG_STATUS);
    }

    /**
     * Saves the English line (the Butchery window's Checks list still reads it) and
     * says the same reason through {@link WorkTrouble}, which the villager screen
     * shows translated and which writes the diary line once a day.
     */
    public static void set(Activity.Context ctx, String text) {
        CompoundTag data = ctx.npc().getBrainData();
        data.putString(TAG_STATUS, text);
        if (text.isEmpty()) {
            WorkTrouble.clear(ctx.npc());
            return;
        }
        // A status with line breaks: its first line is the reason, the rest is help for the hover box.
        WorkTrouble.note(ctx, reason(text), "BUTCHER idle: " + text.split("\n", 2)[0]);
    }

    public static void clear(Activity.Context ctx) {
        ctx.npc().getBrainData().putString(TAG_STATUS, "");
        WorkTrouble.clear(ctx.npc());
    }

    /** The shared reason for one of the lines above; every line here has one. */
    static WorkReason reason(String text) {
        return switch (text) {
            case SWITCHED_OFF -> WorkReason.WORK_SWITCHED_OFF;
            case NEEDS_LEAD -> WorkReason.NEEDS_LEAD;
            case NEEDS_SWORD -> WorkReason.NEEDS_SWORD;
            case NEEDS_RANCH -> WorkReason.NO_RANCH;
            case NEEDS_BUTCHERY -> WorkReason.NO_BUTCHERY;
            case NEEDS_CHOPPING_BLOCK -> WorkReason.NO_CHOPPING_BLOCK;
            case TOO_FAR -> WorkReason.BUTCHERY_TOO_FAR;
            case PAUSED -> WorkReason.BUTCHERY_PAUSED;
            case PAUSED_SURVIVED -> WorkReason.BUTCHERY_PAUSED_SURVIVED;
            case STORAGE_FULL -> WorkReason.STORAGE_FULL;
            case PACK_FULL -> WorkReason.PACK_FULL;
            default -> WorkReason.NO_WORK;
        };
    }
}
