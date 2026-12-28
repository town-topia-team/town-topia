package com.alex.test.animation;

import javax.annotation.Nullable;

/**
 * Which side of a chair somebody sits down from or gets up to, with the clip for it (tools/everyday, folders c1, n1, n2)
 * and the place on the floor that clip starts or ends on. Both sides use it: the server to know how long it takes, the
 * clients to draw it ({@link ChairArrival}, {@link ChairRise}). No Minecraft types in here: it is unit tested (ChairWayTest).
 *
 * <p>Places are in blocks from the sitter: {@code right} along its right hand, {@code front} the way it looks. A sitter is
 * {@link #FORWARD} (a child {@link #FORWARD_CHILD}) before the middle of the chair's block (ChairSeatEntity).
 */
public enum ChairWay {
    /** 13 px before the seat; the only side of a chair that stands free, and never one of a chair tucked in at a table. */
    FRONT("", "_f", 0, 13 / 16.0, 0, 28, 32, 28),
    RIGHT("_r", "_r", 1, 0, 90, 32, 32, 28),
    LEFT("_l", "_l", -1, 0, -90, 32, 32, 28),
    /** From the tile behind, round the backrest on its right or left. */
    BACK_RIGHT("_br", "_br", 0, -1, 0, 40, 40, 36),
    BACK_LEFT("_bl", "_bl", 0, -1, 0, 40, 40, 36);

    /** How it does it. Only grown-ups at the front have more than the plain one. All of one side are as long. */
    public enum Style { PLAIN, TIRED, BRISK }

    static final double FORWARD = 1 / 16.0, FORWARD_CHILD = 0.6 / 16.0;
    /** The limbs' blend into a clip, before its own time begins. */
    public static final int BLEND = 4;
    /** Further than this from a way's place, in blocks, nobody was standing there. */
    static final double REACH = 0.8;
    /** One in so many who are not weary does it briskly. */
    static final int BRISK_ONE_IN = 3;

    private static final ChairWay[] ALL = values();

    private final String grown, kid;
    private final double right, front;
    /** The way the figure faces on that place, in degrees clockwise from the chair's front. */
    public final float faces;
    private final int down, downKid, up;

    ChairWay(String grown, String kid, double right, double front, float faces, int down, int downKid, int up) {
        this.grown = grown;
        this.kid = kid;
        this.right = right;
        this.front = front;
        this.faces = faces;
        this.down = down;
        this.downKid = downKid;
        this.up = up;
    }

    /** The way the figure faces as its way down begins, as {@link #faces}: a child climbs on, with its face to the chair. */
    public float facesDown(boolean child) {
        return !child || this == BACK_RIGHT || this == BACK_LEFT ? faces : faces > 0 ? faces - 180 : faces + 180;
    }

    public double right() {
        return right;
    }

    public double front(boolean child) {
        return this == FRONT ? front : front - (child ? FORWARD_CHILD : FORWARD);
    }

    public String downClip(boolean child, Style style) {
        return child ? "chair_kid_down" + kid : "chair_down" + styled(style);
    }

    public String upClip(boolean child, Style style) {
        return child ? "chair_kid_up" + kid : "chair_up" + styled(style);
    }

    private String styled(Style style) {
        return this != FRONT || style == Style.PLAIN ? grown : style == Style.TIRED ? "_tired" : "_brisk";
    }

    /** The clip's own length. */
    public int downTicks(boolean child) {
        return child ? downKid : down;
    }

    public int upTicks() {
        return up;
    }

    /**
     * The side somebody is on, {@code right} and {@code front} blocks from the sitter's place; null: on none of them.
     *
     * @param rightFree whether one can pass beside the backrest on the sitter's right (behind the chair only)
     */
    @Nullable
    public static ChairWay from(double right, double front, boolean child, boolean rightFree, boolean leftFree) {
        ChairWay best = null;
        double near = REACH;
        for (ChairWay way : ALL) {
            if (way == BACK_LEFT) continue;
            double far = Math.hypot(right - way.right, front - way.front(child));
            if (far < near) {
                near = far;
                best = way;
            }
        }
        if (best != BACK_RIGHT) return best;
        if (rightFree != leftFree) return rightFree ? BACK_RIGHT : BACK_LEFT;
        return right >= 0 ? BACK_RIGHT : BACK_LEFT;
    }

    public static Style style(boolean weary, long roll) {
        if (weary) return Style.TIRED;
        return Math.floorMod(roll, BRISK_ONE_IN) == 0 ? Style.BRISK : Style.PLAIN;
    }

    /** One number for the clients, never 0 (which says: not getting up). */
    public byte code(Style style) {
        return (byte) (1 + ordinal() + ALL.length * style.ordinal());
    }

    @Nullable
    public static ChairWay of(byte code) {
        return code <= 0 ? null : ALL[(code - 1) % ALL.length];
    }

    public static Style styleOf(byte code) {
        return code <= 0 ? Style.PLAIN : Style.values()[Math.min(Style.values().length - 1, (code - 1) / ALL.length)];
    }
}
