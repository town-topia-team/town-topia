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
    /** On its knees while he laughs and sinks (from {@link TollerClip#wonRings} to the end of his sinking), and up again. */
    public static final int KNEEL_TICKS = 120;

    /** The same in the act he wins in: act one's last toll dies away to a slower beat. */
    public static int kneels(TollerAct act) {
        return act == TollerAct.ONE ? (int) Math.round(TollerClip.WON.lasts() - TollerClip.WON.after(TollerClip.WON.wonRings())) + TollerClip.SINK.lasts() : KNEEL_TICKS;
    }

    public static final VillagerAnimations.State SNAP = add("called_snap", false), WALK = add("called_walk", true),
            /** Both together, for as long as a defender holds it back: the one behind and the called one ({@code tools/toller/hold}). */
            HOLD = add("called_hold", true), STRUGGLE = add("called_struggle", true),
            BOW = add("called_bow", true), KNEEL = add("called_kneel", false), WOKEN = add("called_woken", false);

    /** The one who holds stands so far behind the middle of the other (blocks). */
    public static final double HOLDER_BEHIND = 6.8 / 16;

    private CalledClips() {}

    /** At start-up on both sides: the class is loaded, and with it the moves are known. */
    public static void register() {
        VillagerAnimations.addFile(id("animations/called.animation.json"));
    }

    /** Whether it is one of these. */
    public static boolean isOne(VillagerAnimations.State state) {
        return state == SNAP || state == WALK || state == BOW || state == KNEEL || state == WOKEN || state == STRUGGLE;
    }

    private static VillagerAnimations.State add(String clip, boolean loop) {
        return VillagerAnimations.register(id(clip), clip, loop, 0);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }
}
