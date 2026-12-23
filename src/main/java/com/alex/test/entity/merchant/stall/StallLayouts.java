package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;

import java.util.List;

/**
 * The three layouts of each merchant, biggest first, and the fallback (docs/features/visitors/
 * 2026-12-07-merchant-stall-layouts-build.plan.md, "The stall frame"). The game fits them ({@link StallFit}); the clip
 * tool (tools/merchant/MerchantClips.java) reads this same class to key and check each layout's unpack.
 */
public final class StallLayouts {

    private static final int[] S = {0, 0}, L1 = {-1, 1}, R1 = {1, 1}, L0 = {-1, 0}, R0 = {1, 0}, K = {0, -1};

    /** No room even for the smallest: the pack is set down at his feet and he trades standing. */
    public static final StallLayout FALLBACK = new StallLayout("pack_down", List.of(S), false, List.of(), List.of(StallLayout.ALL));

    private static final List<StallLayout> MINI = List.of(
            new StallLayout("full", List.of(S, L1, L0), false, List.of(), List.of()),          // blanket across the left flank, box seat
            new StallLayout("smaller", List.of(S, L0), false, List.of(), List.of()),           // blanket beside him
            new StallLayout("smallest", List.of(S), true, List.of(), List.of()));              // blanket over the barrel
    private static final List<StallLayout> MID = List.of(
            new StallLayout("full", List.of(S, L1, R1, K), false, List.of(), List.of()),       // rugs on both flanks, trunk behind
            new StallLayout("smaller", List.of(S, L1, K), false, List.of(), List.of("pack_rug2")),        // one rug, trunk
            new StallLayout("smallest", List.of(S, R0), true, List.of("hang", "lean"), List.of()));   // trunk beside, map and deeds on the barrel
    private static final List<StallLayout> LARGE = List.of(
            new StallLayout("full", List.of(S, L1, R1, L0, R0), false, List.of(), List.of()),  // four chests round the barrel
            new StallLayout("smaller", List.of(S, L1, R1), false, List.of(), List.of("third chest", "pack_one")),       // two chests
            new StallLayout("smallest", List.of(S, R0), true, List.of(), List.of()));          // one chest on the barrel, rest stacked

    private StallLayouts() {}

    /** The kind's layouts, biggest first. */
    public static List<StallLayout> of(MerchantKind kind) {
        return switch (kind) {
            case MINI -> MINI;
            case MID -> MID;
            case LARGE -> LARGE;
        };
    }

    public static String unpackClip(StallLayout l, String variant) {
        return l == FALLBACK ? "pack_down" : "unpack_" + suffix(l, variant);
    }

    public static String packClip(StallLayout l, String variant) {
        return l == FALLBACK ? "pick_up" : "pack_up_" + suffix(l, variant);
    }

    /** The one-frame pose the stall display holds: the unpack's last frame. */
    public static String heldClip(StallLayout l, String variant) {
        return l == FALLBACK ? "held_pack_down" : "held_" + suffix(l, variant);
    }

    /**
     * Ticks to blend from clip {@code from} (null: none yet) into {@code to}: none out of an unpack (his goods' display
     * appears in its last frame that very tick; only an answer to a seller blends in there too, it has to run in step
     * with the seller's move) and none into a pack-up (it starts with the pieces laid out where the
     * display stood: a blend would swing them from his back); {@code normal} otherwise. Into an unpack the blend stays,
     * and the server waits that long more before the display takes over.
     */
    public static int blendTicks(String from, String to, int normal) {
        boolean outOfUnpack = from != null && (from.startsWith("unpack_") || from.equals("pack_down"));
        boolean intoPackUp = to != null && (to.startsWith("pack_up_") || to.equals("pick_up"));
        boolean intoAnswer = to != null && to.startsWith(MerchantTalk.CLIP_PREFIX);
        return outOfUnpack && !intoAnswer || intoPackUp ? 0 : normal;
    }

    /** Tidying one of his laid-out goods in this layout (null for the fallback: nothing laid out). */
    public static String tidyNudgeClip(StallLayout l, String variant) {
        return l == FALLBACK ? null : "tidy_nudge_" + suffix(l, variant);
    }

    private static String suffix(StallLayout l, String variant) {
        return variant == null ? l.name() : l.name() + "_" + variant;
    }
}
