package com.alex.test.village.raid;

/**
 * Raiders reach the village, round 1 (12-21, switch {@code raidwayin}): which of the ground raiders can
 * walk in from a raid uses. As nomads and merchants arrive: at the edge of the simulation distance, two
 * chunks to spare. Numbers only, no Minecraft, so it is unit tested; {@link RaidSpots} looks at the world.
 */
final class RaidSpotRules {

    /** The longest walk in, in blocks as a raider cuts the corners, and how much longer than straight it may be. */
    static final int WALK_MOST = 150;
    private static final double DETOUR_MOST = 2.0;
    private static final int DETOUR_SPARE = 16;

    /** Where the village map ends, that is its edge too, but only this many chunks from every player (80 blocks). */
    private static final int MAP_EDGE_RING = 5;

    private static final int FAIR = 100_000;
    private static final int OUTSIDE = 50_000;
    private static final int EDGE = 100;
    private static final int RING = 10;

    private RaidSpotRules() {}

    /**
     * Higher is better: a fair walk first, then ground outside the built-up part (never the middle of a big
     * village because the player stands at one end), then the edge, or as near it as there is, then the side
     * asked for.
     *
     * @param ring     chunks to the nearest player, the way the simulation distance counts them
     * @param mostRing the furthest ring used (simulation distance less the spare chunks)
     * @param mapEdge  the village map ends here: there is no walkable ground known further out
     * @param angleOff how far off the side asked for, in radians, either way round
     */
    static int rank(boolean fairWalk, boolean outside, int ring, int mostRing, boolean mapEdge, double angleOff) {
        boolean atEdge = ring >= mostRing - 1 || mapEdge && ring >= MAP_EDGE_RING;
        int edge = atEdge ? EDGE : Math.min(EDGE - 1, Math.max(0, ring));
        double off = Math.abs(angleOff) % (2 * Math.PI);
        if (off > Math.PI) off = 2 * Math.PI - off;
        int side = off <= Math.PI / 4 ? 2 : off <= Math.PI / 2 ? 1 : 0;
        return (fairWalk ? FAIR : 0) + (outside ? OUTSIDE : 0) + edge * RING + side;
    }

    /** A {@link #rank} without its side: spots of one tier are as good but for the direction. */
    static int tier(int rank) {
        return rank / RING;
    }

    /**
     * @param tiles  tiles to walk to the nearest door on foot; the map steps north, south, east and west only
     * @param dx     east-west blocks to the door nearest as the crow flies
     * @param dz     north-south blocks to it
     */
    static boolean fairWalk(int tiles, int dx, int dz) {
        int straight = Math.abs(dx) + Math.abs(dz);
        if (tiles > DETOUR_MOST * straight + DETOUR_SPARE) return false;
        // The same slant for the walk as for the line: a raider walks across the squares, not round them.
        double slant = straight == 0 ? 1.0 : Math.hypot(dx, dz) / straight;
        return tiles * slant <= WALK_MOST;
    }
}
