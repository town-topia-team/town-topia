package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.api.VillagerAnimations;
import net.minecraft.resources.ResourceLocation;

/** The moves of a villager he has called. Made by tools/toller/called (never edited by hand). */
public final class CalledClips {

    /** The head snaps round to the bell and the arms fall. */
    public static final int SNAP_TICKS = 40;
    /** A gasp, a stumble, a look at its own hands. */
    public static final int WOKEN_TICKS = 60;
    /** On its knees while he laughs and sinks (from {@link TollerClip#WON_RINGS} to the end of his sinking), and up again. */
    public static final int KNEEL_TICKS = 120;

    public static final VillagerAnimations.State SNAP = add("called_snap", false), WALK = add("called_walk", true),
            BOW = add("called_bow", true), KNEEL = add("called_kneel", false), WOKEN = add("called_woken", false);

    private CalledClips() {}

    /** At start-up on both sides: the class is loaded, and with it the moves are known. */
    public static void register() {
        VillagerAnimations.addFile(id("animations/called.animation.json"));
    }

    /** Whether it is one of these. */
    public static boolean isOne(VillagerAnimations.State state) {
        return state == SNAP || state == WALK || state == BOW || state == KNEEL || state == WOKEN;
    }

    private static VillagerAnimations.State add(String clip, boolean loop) {
        return VillagerAnimations.register(id(clip), clip, loop, 0);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
