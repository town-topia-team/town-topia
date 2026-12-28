package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.List;

/**
 * Over the bed's edge: out of bed by sitting up, swinging the legs over and standing up from the edge, and into it the
 * same way round. Which edge, from which tile, and how far what is drawn has to be carried so that no picture jumps
 * (docs/features/sleep/2026-12-24-bedtime-and-morning.md). The clips are played standing, by a villager whose place is
 * already the tile beside the bed: the clip holds the body over the mattress, so sitting up in the bed (lying frame)
 * and the first picture on the tile are the same picture in the same place. No Minecraft types in here: unit tested.
 */
public enum BedEdge {
    /** Over the long side on the left of somebody sitting up in the bed and looking at its foot end. */
    LEFT("bed_off_l", "bed_on_l", "bed_off_low_l", "bed_on_low_l"),
    /** Over the long side on that one's right. */
    RIGHT("bed_off_r", "bed_on_r", "bed_off_low_r", "bed_on_low_r"),
    /** Over the foot end. */
    FOOT("bed_off_f", "bed_on_f", null, null);

    /** Out over this edge, and in over it (animations/bed.animation.json). */
    public final String offClip, onClip;
    /** The same with a block right above the bed, sliding out and in flat; null: not over this edge ({@link #low}). */
    public final String offLowClip, onLowClip;

    BedEdge(String offClip, String onClip, String offLowClip, String onLowClip) {
        this.offClip = offClip;
        this.onClip = onClip;
        this.offLowClip = offLowClip;
        this.onLowClip = onLowClip;
    }

    /** One can get out and in over this edge under a block right above the bed: sideways only. */
    public boolean low() {
        return offLowClip != null;
    }

    /**
     * A tile to get out onto.
     *
     * @param pillow beside the pillow half: the clips are made for the foot half, so the body is carried one block
     *               along the bed while the legs swing
     */
    public record Spot(int x, int z, BedEdge edge, boolean pillow) {}

    /**
     * The edge a tile lies at; null for the tile past the pillow and for every place not beside the bed. The bed is
     * given as {@link BedMoves#tile} takes it: its head block and the way from its foot to its head.
     */
    public static BedEdge at(int headX, int headZ, int towardX, int towardZ, int x, int z) {
        return switch (BedMoves.tile(headX, headZ, towardX, towardZ, x, z)) {
            case FOOT -> FOOT;
            // Looking along the foot end's way (-toward), the left hand is at (-towardZ, towardX).
            case SIDE_FOOT, SIDE_HEAD -> (x - headX) * -towardZ + (z - headZ) * towardX > 0 ? LEFT : RIGHT;
            case HEAD, ELSEWHERE -> null;
        };
    }

    /** The way (x or z, one step) from the bed out over this edge: the way a villager sitting on it looks. */
    public int[] out(int towardX, int towardZ) {
        return switch (this) {
            case LEFT -> new int[]{-towardZ, towardX};
            case RIGHT -> new int[]{towardZ, -towardX};
            case FOOT -> new int[]{-towardX, -towardZ};
        };
    }

    /**
     * The tiles a villager may get out onto, best first: beside the foot half, past the foot end, and only then beside
     * the pillow. The edge it got in over ({@code came}, null: not known) goes first: it came from there, so there is a
     * way to walk away from it.
     */
    public static List<Spot> exits(int headX, int headZ, int towardX, int towardZ, BedEdge came) {
        List<Spot> spots = new ArrayList<>(5);
        BedEdge[] order = came == FOOT ? new BedEdge[]{FOOT, LEFT, RIGHT}
                : came == RIGHT ? new BedEdge[]{RIGHT, FOOT, LEFT}
                : came == LEFT ? new BedEdge[]{LEFT, FOOT, RIGHT} : new BedEdge[]{LEFT, RIGHT, FOOT};
        for (BedEdge edge : order) spots.add(edge.spot(headX, headZ, towardX, towardZ, false));
        for (BedEdge edge : order) if (edge != FOOT) spots.add(edge.spot(headX, headZ, towardX, towardZ, true));
        return spots;
    }

    private Spot spot(int headX, int headZ, int towardX, int towardZ, boolean pillow) {
        int[] out = out(towardX, towardZ);
        int along = this == FOOT || !pillow ? 1 : 0;
        return new Spot(headX - towardX * along + out[0], headZ - towardZ * along + out[1], this, pillow);
    }

    /** How big a child is drawn (client/NpcGeoRenderer.CHILD_SCALE). Its clips over the edge are its own ({@link BedWays.Way#KID}): the bed is hip high to it. */
    public static final double CHILD_SIZE = 0.6;

    // What is drawn is carried (client, animation/BedCarry). All in blocks, x y z; the bed's y is its block's bottom.

    /**
     * From where a villager stands to the middle of the tile the clips are made for: beside the foot half, or past
     * the foot end, on the floor the bed stands on.
     */
    public double[] gap(int headX, int bedY, int headZ, int towardX, int towardZ, double x, double y, double z) {
        Spot made = spot(headX, headZ, towardX, towardZ, false);
        return new double[]{made.x + 0.5 - x, bedY - y, made.z + 0.5 - z};
    }

    /** How the game draws a sleeper (tools/bed/CLAUDE.md): its feet this far from the head block's middle, in px, before its size. */
    private static final double FEET = 24.24;
    /** The place the body is hung on in the pose a lying clip ends or begins with (px: up the body, behind the back), and in the standing one that meets it (px: over the floor, behind the back). */
    private static final double[] HOP = {14.5, -3, 14, 0}, LOW = {9.1, -1, 5.3, 4.2};

    /**
     * From where a body standing at {@code x y z}, turned the way the bed's foot end points, is drawn to where the same
     * body is drawn lying in the bed, for the moves that meet in the air (the hop; tools/bed/clips/Poses HOP_TILE and
     * HOP_BED) or, {@code low}, half slid out of a bed with a block above it.
     *
     * @param size how big it is drawn: 1, a child 0.6
     */
    public static double[] hop(int headX, int bedY, int headZ, int towardX, int towardZ, double x, double y, double z,
                               double size, boolean low) {
        double[] p = low ? LOW : HOP;
        double alongBed = size * (FEET - p[0]) / 16, overBed = (11 - size * p[1]) / 16;
        double ahead = -size * p[3] / 16, over = size * p[2] / 16;
        return new double[]{headX + 0.5 - towardX * alongBed - (x - towardX * ahead), bedY + overBed - (y + over),
                headZ + 0.5 - towardZ * alongBed - (z - towardZ * ahead)};
    }
}
