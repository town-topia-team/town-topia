package com.alex.test.entity.merchant;

import java.util.List;

/**
 * Which sound is heard at which moment of a merchant's set-up and pack-up clip. The user's six recordings are cut into single
 * thuds, rustles and lids ({@code tools/sound/StallCutTool.java}); each is played so that its loud moment falls on its
 * thing landing, coming off the ground or opening. The clips' times come from the animation files (made by
 * {@code tools/merchant/MerchantClips.java}): a landing that moves there moves here too. No Minecraft in here.
 */
public final class StallCues {

    /**
     * A piece of a recording ({@code merchant_<name>} in sounds.json).
     *
     * @param hit    seconds from its start to the moment that is laid on the clip: a thud's hit, a grab's or rustle's beginning
     * @param volume so that a thud is about as loud as a Minecraft chest, a rustle a little more than a step
     */
    public record Piece(String name, double hit, float volume) {
        /** Its {@link #hit} falls {@code clip} seconds into the clip. */
        Cue at(double clip) { return new Cue(this, clip); }
    }

    public record Cue(Piece piece, double clip) {
        /** Ticks from the clip's start to the sound's. */
        public int startTick() { return Math.max(0, (int) Math.round((clip - piece.hit) * 20)); }
    }

    // the Large: chests set down, the big one heaved down, three lids; then lids shut, the big one lifted, three more
    private static final Piece THUD_1 = new Piece("large_thud_1", 0.34, 0.35f), THUD_2 = new Piece("large_thud_2", 0.28, 0.25f),
            THUD_3 = new Piece("large_thud_3", 0.30, 0.30f), HEAVE = new Piece("large_heave", 0.44, 0.60f),
            LID_1 = new Piece("large_lid_1", 0.16, 0.35f), LID_2 = new Piece("large_lid_2", 0.06, 0.35f),
            LID_3 = new Piece("large_lid_3", 0.05, 0.35f),
            SHUT_1 = new Piece("large_shut_1", 0.18, 0.50f), SHUT_2 = new Piece("large_shut_2", 0.11, 0.35f),
            SHUT_3 = new Piece("large_shut_3", 0.15, 0.40f), LIFT_BIG = new Piece("large_lift_big", 0.03, 0.50f),
            LIFT_1 = new Piece("large_lift_1", 0.20, 0.55f), LIFT_2 = new Piece("large_lift_2", 0.08, 0.60f),
            LIFT_3 = new Piece("large_lift_3", 0.04, 0.50f);

    // the Mid: a rug off his back, two unrolled, map, deed box and trunk set down, its lid; then five grabs
    private static final Piece RUG_OFF = new Piece("mid_rug_off", 0.08, 0.80f), UNROLL_1 = new Piece("mid_unroll_1", 0.04, 0.45f),
            UNROLL_2 = new Piece("mid_unroll_2", 0.10, 0.45f), SET_1 = new Piece("mid_thud_1", 0.60, 0.20f),
            SET_2 = new Piece("mid_thud_2", 0.11, 0.20f), TRUNK = new Piece("mid_trunk", 0.43, 0.22f),
            TRUNK_LID = new Piece("mid_lid", 0.11, 0.28f), TRUNK_SHUT = new Piece("mid_lid_shut", 0.11, 0.28f),   // one recording, two subtitles
            GRAB_1 = new Piece("mid_grab_1", 0.04, 0.28f), GRAB_2 = new Piece("mid_grab_2", 0.18, 0.27f),
            GRAB_3 = new Piece("mid_grab_3", 0.33, 0.25f), GRAB_4 = new Piece("mid_grab_4", 0.05, 0.26f),
            GRAB_5 = new Piece("mid_grab_5", 0.06, 0.26f);

    // the Mini: box, blanket, box lid; his recordings run together, so these are the longest pieces
    private static final Piece BOX_OFF = new Piece("mini_box_off", 0.04, 0.50f), BLANKET_OUT = new Piece("mini_blanket_out", 0.44, 0.60f),
            BLANKET_UNROLL = new Piece("mini_unroll", 0.56, 0.38f), BOX_LID_OPEN = new Piece("mini_lid_open", 0.11, 0.35f),
            GET_UP = new Piece("mini_get_up", 0.04, 0.50f), BOX_LID_SHUT = new Piece("mini_lid_shut", 0.04, 0.60f),
            BLANKET_ROLL = new Piece("mini_roll", 0.14, 0.38f), ON_BACK = new Piece("mini_on_back", 0.15, 0.42f),
            BOX_AWAY = new Piece("mini_box_away", 0.06, 0.50f);

    /** All pieces, for the test that each has its sound. */
    static final List<Piece> PIECES = List.of(THUD_1, THUD_2, THUD_3, HEAVE, LID_1, LID_2, LID_3, SHUT_1, SHUT_2, SHUT_3, LIFT_BIG,
            LIFT_1, LIFT_2, LIFT_3, RUG_OFF, UNROLL_1, UNROLL_2, SET_1, SET_2, TRUNK, TRUNK_LID, TRUNK_SHUT, GRAB_1, GRAB_2, GRAB_3, GRAB_4, GRAB_5,
            BOX_OFF, BLANKET_OUT, BLANKET_UNROLL, BOX_LID_OPEN, GET_UP, BOX_LID_SHUT, BLANKET_ROLL, ON_BACK, BOX_AWAY);

    /** The Mini's times are the same in every layout. BLANKET_UNROLL rustles while it unrolls and ends in a thud, as the box lid gives. */
    static final List<Cue> MINI_UNPACK = List.of(BOX_OFF.at(0.55), BLANKET_OUT.at(1.80), BLANKET_UNROLL.at(3.20), BOX_LID_OPEN.at(3.60));
    static final List<Cue> MINI_PACK = List.of(GET_UP.at(0.50), BOX_LID_SHUT.at(1.28), BLANKET_ROLL.at(1.45), ON_BACK.at(2.30), BOX_AWAY.at(3.55));

    // three chests, the big one, then lids one, two and four open; packing up backwards
    static final List<Cue> LARGE_UNPACK = List.of(THUD_1.at(1.50), THUD_2.at(2.40), THUD_3.at(3.30), HEAVE.at(4.80),
            LID_1.at(5.20), LID_2.at(5.35), LID_3.at(5.50));
    static final List<Cue> LARGE_PACK = List.of(SHUT_1.at(0.80), SHUT_2.at(0.95), SHUT_3.at(1.10), LIFT_BIG.at(1.20), LIFT_1.at(2.70),
            LIFT_2.at(3.60), LIFT_3.at(4.50));
    /** Two chests only. */
    static final List<Cue> LARGE_UNPACK_SMALLER = List.of(THUD_1.at(1.50), THUD_2.at(2.40), LID_1.at(2.80), LID_3.at(3.00));
    static final List<Cue> LARGE_PACK_SMALLER = List.of(SHUT_2.at(1.30), SHUT_3.at(1.50), LIFT_2.at(1.60), LIFT_3.at(2.50));

    // first rug, second rug, map, deed box, trunk and its lid; the third rug stays rolled
    static final List<Cue> MID_UNPACK = List.of(RUG_OFF.at(0.65), UNROLL_1.at(1.45), UNROLL_2.at(2.25), SET_1.at(3.00), SET_2.at(3.80),
            TRUNK.at(4.60), TRUNK_LID.at(4.76));
    /** One rug less. */
    static final List<Cue> MID_UNPACK_SMALLER = List.of(RUG_OFF.at(0.65), UNROLL_1.at(1.45), SET_1.at(2.20), SET_2.at(3.00),
            TRUNK.at(3.80), TRUNK_LID.at(3.96));
    /** The second rug is hung up; map and deeds come last, onto the barrel. */
    static final List<Cue> MID_UNPACK_HANG = List.of(RUG_OFF.at(0.65), UNROLL_1.at(1.45), UNROLL_2.at(2.35), TRUNK.at(3.90),
            TRUNK_LID.at(4.06), SET_1.at(4.80), SET_2.at(5.40));
    /** The second rug is only leaned up, not unrolled: the short rustle for it. */
    static final List<Cue> MID_UNPACK_LEAN = List.of(RUG_OFF.at(0.65), UNROLL_2.at(1.45), UNROLL_1.at(2.05), SET_1.at(3.00), SET_2.at(3.80),
            TRUNK.at(4.60), TRUNK_LID.at(4.76));

    // the lid shut, then each thing as it leaves the ground: trunk, deed box, map, the two rugs once rolled, the third rug
    static final List<Cue> MID_PACK = List.of(TRUNK_SHUT.at(0.36), GRAB_1.at(0.42), GRAB_2.at(1.18), GRAB_4.at(1.95), GRAB_3.at(2.78),
            GRAB_5.at(3.58), GRAB_2.at(4.38));
    static final List<Cue> MID_PACK_SMALLER = List.of(TRUNK_SHUT.at(0.46), GRAB_1.at(0.52), GRAB_2.at(1.28), GRAB_4.at(2.12), GRAB_3.at(2.92),
            GRAB_5.at(3.68));
    static final List<Cue> MID_PACK_LEAN = List.of(TRUNK_SHUT.at(0.36), GRAB_1.at(0.42), GRAB_2.at(1.18), GRAB_4.at(2.02), GRAB_3.at(2.78),
            GRAB_5.at(3.58), GRAB_2.at(4.52));
    /** Deeds and map come off the barrel first. */
    static final List<Cue> MID_PACK_HANG = List.of(GRAB_2.at(0.33), GRAB_4.at(0.93), TRUNK_SHUT.at(1.76), GRAB_1.at(1.80), GRAB_3.at(3.45),
            GRAB_5.at(4.35), GRAB_2.at(5.22));

    /** This step's sounds; none where his pack stays on him ({@code layout} null). */
    public static List<Cue> of(MerchantKind kind, boolean unpack, String layout, String variant) {
        if (layout == null) return List.of();
        boolean smaller = layout.equals("smaller");
        return switch (kind) {
            case MINI -> unpack ? MINI_UNPACK : MINI_PACK;
            case LARGE -> unpack ? (smaller ? LARGE_UNPACK_SMALLER : LARGE_UNPACK) : (smaller ? LARGE_PACK_SMALLER : LARGE_PACK);
            case MID -> {
                boolean hang = "hang".equals(variant), lean = "lean".equals(variant);
                if (unpack) yield smaller ? MID_UNPACK_SMALLER : hang ? MID_UNPACK_HANG : lean ? MID_UNPACK_LEAN : MID_UNPACK;
                yield smaller ? MID_PACK_SMALLER : hang ? MID_PACK_HANG : lean ? MID_PACK_LEAN : MID_PACK;
            }
        };
    }

    private StallCues() {}
}
