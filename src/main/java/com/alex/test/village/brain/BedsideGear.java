package com.alex.test.village.brain;

import com.alex.test.animation.StandStyle;

import java.util.Map;
import java.util.UUID;

/**
 * What a sleeper has taken off stays beside its bed all night: a guard's shield and sword against the wall and its armor
 * on the floor, anybody else's tool against the wall (docs/features/guard/2026-12-30-gear-beside-bed.md).
 *
 * <p>Drawing only, like {@link ArmorDressing}: nothing leaves a slot, no item and no block is placed. The server picks the
 * place ({@link #choose}) and sends it as a tile and a number ({@link Spot#code}); every client draws from those two
 * ({@code client/BedsideGearView}). Everything is told from the tile the villager stands on beside its bed, as it gets
 * out onto the same one. No Minecraft types in here: unit tested. The ways are Minecraft's: 0 south, 1 west, 2 north, 3 east.
 */
public final class BedsideGear {

    private BedsideGear() {}

    /** Where the shield and the sword (or the tool) go, seen from the tile it stands on. */
    public enum Kind {
        /** Against the wall of its own tile. */
        WALL,
        /** Against the wall at the far side of the next tile: a long reach. */
        FAR,
        /** No wall: flat on the floor of the next tile. */
        FLOOR
    }

    /** Where the armor lies. */
    public enum Pile {
        NONE,
        /** On the tile at its right hand as it faces the bed, in two rows. */
        BESIDE,
        /** That tile is taken, by a block or by somebody else's things: in two small heaps at the right edge of its own. */
        CLOSE
    }

    /** One wall-side thing each, as bits of {@link Spot#code}. */
    public static final int SHIELD = 1, WEAPON = 2;

    /** Each move: eased into over this many ticks, then its clip. */
    public static final int BLEND = 6;
    public static final int TICKS = 40;
    /** Putting down: the clip's ticks at which the shield, then the sword is let go of. */
    public static final int SHIELD_DOWN = 15, WEAPON_DOWN = 27;
    /** Taking up: the clip's ticks at which the sword, then the shield is taken. */
    public static final int WEAPON_UP = 12, SHIELD_UP = 24;
    /** Ticks a thing takes from the hand to its place, or from there into the hand (drawn only). */
    public static final int GLIDE = 5;

    public static int moveTicks() {
        return BLEND + TICKS;
    }

    /** What changes place at this tick of a move, blend included: {@link #SHIELD}, {@link #WEAPON} or 0. */
    public static int changesAt(int tick, boolean putsDown) {
        int at = tick - BLEND;
        if (at == (putsDown ? SHIELD_DOWN : SHIELD_UP)) return SHIELD;
        return at == (putsDown ? WEAPON_DOWN : WEAPON_UP) ? WEAPON : 0;
    }

    /** The clip of a move (animations/bed.animation.json, made by tools/bed). */
    public static String clip(Kind kind, boolean putsDown) {
        return (putsDown ? "bed_gear_down_" : "bed_gear_up_") + kind.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** The other way of the same move, as long and with the same ticks. */
    public static String otherClip(Kind kind, boolean putsDown) {
        return clip(kind, putsDown) + "_b";
    }

    private static final long SALT = 0x5EED_BED0_0500L;

    /** Whether it does it the other way tonight; every client works out the same. */
    public static boolean otherWay(UUID who, long dayTime, Kind kind, boolean putsDown) {
        return StandStyle.turn(who.getMostSignificantBits() ^ who.getLeastSignificantBits(),
                SALT + kind.ordinal() * 2L + (putsDown ? 0 : 1), BedWays.night(dayTime), 2) == 1;
    }

    static void clipTicks(Map<String, Integer> to) {
        for (Kind kind : Kind.values()) {
            for (boolean down : new boolean[]{true, false}) {
                to.put(clip(kind, down), TICKS);
                to.put(otherClip(kind, down), TICKS);
            }
        }
    }

    // ------------------------------------------------------------------ the place

    private static final int[] STEP_X = {0, -1, 0, 1}, STEP_Z = {1, 0, -1, 0};

    public static int stepX(int way) {
        return STEP_X[way & 3];
    }

    public static int stepZ(int way) {
        return STEP_Z[way & 3];
    }

    /** The way of one step, or -1. */
    public static int wayOf(int stepX, int stepZ) {
        for (int way = 0; way < 4; way++) if (STEP_X[way] == stepX && STEP_Z[way] == stepZ) return way;
        return -1;
    }

    /** What the rules ask about the room; all tiles are at the height of the bed. */
    public interface Room {
        /** Nothing there but perhaps a carpet, a floor under it, no door beside it. */
        boolean free(int x, int z);

        /** Two whole blocks above each other at this tile, nothing one uses (no chest, no furnace). */
        boolean wall(int x, int z, int way);

        /** Somebody else's things are there: shield, sword, a tool or armor. */
        boolean taken(int x, int z);

        boolean carpet(int x, int z);
    }

    /**
     * The place: {@code way} is where it looks putting the things down, {@code toBed} the way to its bed.
     * {@code kind} null: no place for shield and sword.
     */
    public record Spot(int x, int z, Kind kind, int way, int toBed, Pile pile, boolean carpet, boolean pileCarpet) {

        /** The tile the shield and the sword are on. */
        public int gearX() {
            return kind == null || kind == Kind.WALL ? x : x + stepX(way);
        }

        public int gearZ() {
            return kind == null || kind == Kind.WALL ? z : z + stepZ(way);
        }

        /** The tile the armor is on. */
        public int pileX() {
            return pile == Pile.BESIDE ? x + stepX(toBed + 1) : x;
        }

        public int pileZ() {
            return pile == Pile.BESIDE ? z + stepZ(toBed + 1) : z;
        }

        /** Every tile some of it is on, as x and z. A shield flat on the floor reaches back over the tile one stands on. */
        public java.util.List<int[]> tiles() {
            java.util.List<int[]> tiles = new java.util.ArrayList<>(3);
            if (kind != null) tiles.add(new int[]{gearX(), gearZ()});
            if (kind == Kind.FLOOR) tiles.add(new int[]{x, z});
            if (pile != Pile.NONE) tiles.add(new int[]{pileX(), pileZ()});
            return tiles;
        }

        /** As sent to the clients, with nothing put down yet; never 0. */
        public int code() {
            return 4 | (kind == null ? 0 : kind.ordinal() + 1) << 3 | way << 5 | toBed << 7 | pile.ordinal() << 9
                    | (carpet ? 1 << 11 : 0) | (pileCarpet ? 1 << 12 : 0);
        }

        /** Null: there is none. */
        public static Spot of(int x, int z, int code) {
            if ((code & 4) == 0) return null;
            int kind = code >> 3 & 3;
            return new Spot(x, z, kind == 0 ? null : Kind.values()[kind - 1], code >> 5 & 3, code >> 7 & 3,
                    Pile.values()[code >> 9 & 3], (code >> 11 & 1) != 0, (code >> 12 & 1) != 0);
        }
    }

    /**
     * The place for somebody standing at {@code x z}. First the wall behind the pillow a tile further, where nothing is in the
     * way of its arms; then a wall of its own tile, then any other a tile further; the floor where there is none.
     *
     * @param wants what it has to put against the wall (any of {@link #SHIELD}, {@link #WEAPON}); 0: nothing
     * @param armor whether it has armor to lay down
     * @param floorToo whether the floor will do for the things
     * @return null: nothing of it has a place
     */
    public static Spot choose(Room room, int x, int z, int toBed, int toPillow, int wants, boolean armor, boolean floorToo) {
        Kind kind = null;
        int way = toBed;
        int[] ways = ways(toBed, toPillow);
        int right = toBed + 1 & 3;
        if (wants != 0 && toPillow != toBed && fits(room, Kind.FAR, x, z, toPillow)) {
            kind = Kind.FAR;
            way = toPillow;
        } else if (wants != 0) {
            // A wall that leaves room for the armor before one that does not; the floor only where there is no wall at all.
            boolean roomForArmor = false;
            for (Kind one : Kind.values()) {
                if (one == Kind.FLOOR && (!floorToo || kind != null)) continue;
                for (int to : ways) {
                    if (roomForArmor || !fits(room, one, x, z, to)) continue;
                    // On the floor at its right the armor lies.
                    if (one == Kind.FLOOR && to == right && armor) continue;
                    boolean leaves = !armor || pile(room, x, z, right, toBed, one, to) != Pile.NONE;
                    if (kind != null && !leaves) continue;
                    kind = one;
                    way = to;
                    roomForArmor = leaves;
                }
            }
        }
        Pile pile = !armor ? Pile.NONE : pile(room, x, z, right, toBed, kind, way);
        if (kind == null && pile == Pile.NONE) return null;
        Spot spot = new Spot(x, z, kind, way, toBed, pile, false, false);
        return new Spot(x, z, kind, way, toBed, pile, kind != null && room.carpet(spot.gearX(), spot.gearZ()),
                pile != Pile.NONE && room.carpet(spot.pileX(), spot.pileZ()));
    }

    /** Whether shield, sword and armor still can be where they are (a wall was taken away, a chest put there). */
    public static boolean stillFits(Room room, Spot spot) {
        if (spot.kind() != null && !fits(room, spot.kind(), spot.x(), spot.z(), spot.way())) return false;
        return spot.pile() == Pile.NONE || isOpen(room, spot.pileX(), spot.pileZ());
    }

    private static Pile pile(Room room, int x, int z, int right, int toBed, Kind kind, int way) {
        if (isOpen(room, x + stepX(right), z + stepZ(right))) return Pile.BESIDE;
        // Its own tile: not under what leans there at its right or behind it, nor under a shield that lies behind it.
        if (kind == Kind.WALL && way == right || (kind == Kind.WALL || kind == Kind.FLOOR) && way == (toBed + 2 & 3)) return Pile.NONE;
        return isOpen(room, x, z) ? Pile.CLOSE : Pile.NONE;
    }

    /** Free, and nobody else's things on it. */
    private static boolean isOpen(Room room, int x, int z) {
        return room.free(x, z) && !room.taken(x, z);
    }

    private static boolean fits(Room room, Kind kind, int x, int z, int way) {
        int nextX = x + stepX(way), nextZ = z + stepZ(way);
        return switch (kind) {
            case WALL -> isOpen(room, x, z) && room.wall(nextX, nextZ, way);
            case FAR -> isOpen(room, nextX, nextZ) && room.wall(nextX + stepX(way), nextZ + stepZ(way), way);
            case FLOOR -> isOpen(room, nextX, nextZ) && !room.taken(x, z);
        };
    }

    /** Every way but the bed's: towards the pillow, to the sides, towards the foot end. */
    private static int[] ways(int toBed, int toPillow) {
        int[] all = {toPillow, toPillow + 1 & 3, toPillow + 3 & 3, toPillow + 2 & 3}, ways = new int[3];
        int n = 0;
        for (int way : all) if (way != toBed && n < 3) ways[n++] = way;
        return ways;
    }

    // ------------------------------------------------------------------ how it lies there (px; 16 = a block)

    /**
     * Where a thing's middle is and how it is turned. {@code ahead}: from the middle of the standing tile along the way it
     * looks; {@code right}: to that one's right; {@code up} over the floor; {@code lean}: its top this far back (degrees), 90
     * lying on its back; {@code roll}: turned in its own picture, clockwise as one looks at it.
     */
    public record Place(double ahead, double right, double up, double lean, double roll) {}

    /** Half the shield's height, and half a sword or tool from end to end at a player's size (.85 x .9375 of 16 px, corner to corner). */
    private static final double SHIELD_HALF = 11, TOOL_HALF = 9;
    private static final double LEAN = 10, TOOL_LEAN = 8;
    /** Turns a picture that runs from the lower left to the upper right upright: its upper end up, or down. */
    private static final double UPRIGHT = -45, POINT_DOWN = 135;

    public static Place shield(Kind kind) {
        if (kind == Kind.FLOOR) return new Place(14, -2.6, .7, 90, 4);
        double out = SHIELD_HALF * Math.sin(Math.toRadians(LEAN)) + .8;
        return new Place(wallAhead(kind) - out, -2.6, SHIELD_HALF * Math.cos(Math.toRadians(LEAN)), LEAN, 0);
    }

    /** {@code alone}: no shield beside it. {@code sword}: point down; anything else stands on its handle. On the floor the handle is the near end. */
    public static Place tool(Kind kind, boolean alone, boolean sword) {
        double right = alone ? 1 : 7;
        if (kind == Kind.FLOOR) return new Place(14, right, .5, 90, UPRIGHT + 5);
        double out = TOOL_HALF * Math.sin(Math.toRadians(TOOL_LEAN)) + .6;
        return new Place(wallAhead(kind) - out, right, TOOL_HALF * Math.cos(Math.toRadians(TOOL_LEAN)), TOOL_LEAN,
                (sword ? POINT_DOWN : UPRIGHT) + 4);
    }

    private static double wallAhead(Kind kind) {
        return kind == Kind.WALL ? 8 : 24;
    }

    /** A piece of armor on the floor, told as {@link Place} for somebody who looks at the bed; {@code off}: the pieces off now. */
    public static Place armor(Pile pile, ArmorDressing.Piece piece, int off) {
        double turn = switch (piece) {
            case HEAD -> -8;
            case CHEST -> 6;
            case LEGS -> 11;
            case FEET -> -5;
        };
        if (pile == Pile.BESIDE) {
            boolean far = piece == ArmorDressing.Piece.CHEST || piece == ArmorDressing.Piece.LEGS;
            boolean front = piece == ArmorDressing.Piece.CHEST || piece == ArmorDressing.Piece.HEAD;
            return new Place(front ? 4.2 : -4.2, far ? 20 : 12, .4, 90, turn);
        }
        // Two heaps; what was taken off last lies on top and is taken up first.
        ArmorDressing.Piece under = piece == ArmorDressing.Piece.LEGS ? ArmorDressing.Piece.HEAD
                : piece == ArmorDressing.Piece.FEET ? ArmorDressing.Piece.CHEST : null;
        boolean front = piece == ArmorDressing.Piece.HEAD || piece == ArmorDressing.Piece.LEGS;
        return new Place(front ? 4.2 : -4.2, 5, under != null && (off & under.bit()) != 0 ? 1 : .4, 90, turn);
    }
}
