package com.alex.test.village.brain;

import com.alex.test.animation.StandStyle;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A guard or captain takes its armor off beside its bed and puts it on again in the morning
 * (docs/features/guard/2026-12-30-armor-off-in-bed.md): which piece comes when, and the ticks at which it changes place.
 *
 * <p>Drawing only: the armor never leaves its slots, so what protects the guard, what the smith counts and what is saved
 * stay as they were. The server keeps which pieces are off ({@code NpcEntity.armorOff}, one bit a piece) and sends it;
 * every client draws from that number and never works it out itself. No Minecraft types in here: unit tested.
 */
public final class ArmorDressing {

    private ArmorDressing() {}

    /**
     * The four pieces, named as Minecraft's armor slots. {@link #offAt}: the tick of the taking-off clip at which it
     * leaves the body for the hand. {@link #onAt}: the tick of the putting-on clip at which it goes from the hand onto the body.
     */
    public enum Piece {
        HEAD(10, 19), CHEST(13, 18), LEGS(12, 19), FEET(13, 17);

        public final int offAt, onAt;

        Piece(int offAt, int onAt) {
            this.offAt = offAt;
            this.onAt = onAt;
        }

        public int bit() {
            return 1 << ordinal();
        }
    }

    /** Every piece off: how a guard lies in its bed. */
    public static final int ALL = 15;

    /** Each move: the client eases into it over this many ticks, and only then its clip's own time begins. */
    public static final int BLEND = 6;
    /** Every clip's length, the same for all of them. */
    public static final int TICKS = 30;
    /** Taking off: the clip's tick at which the piece is laid aside and the hand is empty. */
    public static final int ASIDE = 23;
    /** Putting on: the clip's tick at which the piece is picked up. */
    public static final int PICKED_UP = 8;

    private static final List<Piece> OFF_ORDER = List.of(Piece.HEAD, Piece.CHEST, Piece.FEET, Piece.LEGS);
    private static final List<Piece> ON_ORDER = List.of(Piece.LEGS, Piece.FEET, Piece.CHEST, Piece.HEAD);

    /** One move from its first tick to its last, as the server waits it out. */
    public static int moveTicks() {
        return BLEND + TICKS;
    }

    /** The tick of a move, blend included, at which the piece changes between the body and the hand. */
    public static int changesAt(Piece piece, boolean takesOff) {
        return BLEND + (takesOff ? piece.offAt : piece.onAt);
    }

    /**
     * The next piece to take off or to put on; null: done.
     *
     * @param worn bits of the slots that have a piece in them
     * @param off  bits of the pieces that are off now
     */
    public static Piece next(int worn, int off, boolean takesOff) {
        for (Piece piece : takesOff ? OFF_ORDER : ON_ORDER) {
            if ((worn & piece.bit()) != 0 && ((off & piece.bit()) == 0) == takesOff) return piece;
        }
        return null;
    }

    /**
     * Whether the piece of the move shown now is drawn in the hand. Never while it is on the body ({@code off} says so),
     * so it is never seen twice.
     *
     * @param ticks since the move began, blend included, by the client's own count
     */
    public static boolean inHand(Piece piece, boolean takesOff, int ticks, int off) {
        if ((off & piece.bit()) == 0) return false;
        return takesOff ? ticks < BLEND + ASIDE : ticks >= BLEND + PICKED_UP;
    }

    /** The clip of a move (animations/bed.animation.json, made by tools/bed). */
    public static String clip(Piece piece, boolean takesOff) {
        return (takesOff ? "bed_armor_off_" : "bed_armor_on_") + piece.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The other way of the same move: as long, and the piece changes place on the same ticks. */
    public static String otherClip(Piece piece, boolean takesOff) {
        return clip(piece, takesOff) + "_b";
    }

    private static final long SALT = 0x5EED_BED0_0400L;

    /** Whether this villager does it the other way tonight. Each client reads it off the id and the night, so all see the same ({@link BedWays}). */
    public static boolean otherWay(UUID who, long dayTime, Piece piece, boolean takesOff) {
        return StandStyle.turn(who.getMostSignificantBits() ^ who.getLeastSignificantBits(),
                SALT + piece.ordinal() * 2L + (takesOff ? 0 : 1), BedWays.night(dayTime), 2) == 1;
    }

    /** Adds every clip with its ticks. */
    static void clipTicks(Map<String, Integer> to) {
        for (Piece piece : Piece.values()) {
            for (boolean takesOff : new boolean[]{true, false}) {
                to.put(clip(piece, takesOff), TICKS);
                to.put(otherClip(piece, takesOff), TICKS);
            }
        }
    }
}
