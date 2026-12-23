package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallLayout;

/**
 * Which model parts are drawn. The stall pieces ({@link MerchantKind#pieces()} and every {@code x_...} part but the
 * Large's watch) ride packed on his back and move in his unpack and pack-up; while his goods are out the ones his
 * layout sets out are drawn by the stall display, not on him, and the ones it keeps ({@link StallLayout#stays}) stay
 * on his back. A piece's own plain sub-bones ({@link MerchantKind#parts}) go with it; the straps holding a piece on
 * his back ({@link MerchantKind#ties}) show on him only while it does, never on the display. Parts named {@code x_...} exist only unpacked (flat rugs, open lids, goods) or in one beat (the Large's
 * watch); every other part always draws.
 */
public final class MerchantShow {

    public static final String HIDDEN_PREFIX = "x_";
    static final String WATCH = "x_watch";
    static final String WATCH_BEAT = "beat_watch";
    /** The Large's coin (12-19): in his hand only while he flips it. */
    static final String COIN = "x_coin";

    private MerchantShow() {}

    /**
     * Whether a bone of a {@code kind} merchant draws on him in this stall phase while {@code playingBeat} (or null)
     * plays; {@code layout} is his layout at the stall (null: none).
     */
    public static boolean visible(String bone, StallRoutine.Phase phase, String playingBeat, MerchantKind kind,
                                  StallLayout layout) {
        if (bone.equals(WATCH)) return WATCH_BEAT.equals(playingBeat);
        if (bone.equals(COIN)) return MerchantKind.COIN_WIN.equals(playingBeat) || MerchantKind.COIN_LOSE.equals(playingBeat);
        String owner = kind.parts().get(bone);
        if (owner != null) return visible(owner, phase, playingBeat, kind, layout);
        String held = kind.ties().get(bone);
        if (MerchantKind.WHOLE_PACK.equals(held))       // the frame: his clips hide it; out of them, while a piece rides
            return phase == StallRoutine.Phase.UNPACK || phase == StallRoutine.Phase.PACK_UP || !goodsOut(phase)
                    || layout != null && !layout.staying().isEmpty();
        if (held != null) return visible(held, phase, playingBeat, kind, layout);
        if (!isPiece(bone, kind)) return true;
        if (phase == StallRoutine.Phase.UNPACK || phase == StallRoutine.Phase.PACK_UP) return true;
        if (bone.startsWith(HIDDEN_PREFIX)) return false;        // packed or set out: never on him
        return !goodsOut(phase) || layout != null && layout.stays(bone);
    }

    /** Whether the stall display of this layout draws this bone (it hides everything else of the merchant's model). */
    public static boolean onDisplay(String bone, MerchantKind kind, StallLayout layout) {
        String owner = kind.parts().get(bone);
        if (owner != null) return onDisplay(owner, kind, layout);
        return isPiece(bone, kind) && (layout == null || bone.startsWith(HIDDEN_PREFIX) || !layout.stays(bone));
    }

    static boolean isPiece(String bone, MerchantKind kind) {
        return bone.startsWith(HIDDEN_PREFIX) ? !bone.equals(WATCH) && !bone.equals(COIN) : kind.pieces().contains(bone);
    }

    private static boolean goodsOut(StallRoutine.Phase phase) {
        return phase.ordinal() >= StallRoutine.Phase.TRADING.ordinal() && phase.ordinal() <= StallRoutine.Phase.CLOSING.ordinal();
    }
}
