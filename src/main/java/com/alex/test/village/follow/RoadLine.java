package com.alex.test.village.follow;

/**
 * Keeps a straightened walk on the road (Cartographer round 10). A route that follows a road round a bend is straightened
 * like any other, and the straight line would cut the bend across the grass; so a line may leave the road for no more
 * columns than the route itself did.
 *
 * <p>No Minecraft in it, so it can be tested without the game.
 */
public final class RoadLine {

    private RoadLine() {}

    /** Columns of the straight line from one column to another, the first left out, that are not road. */
    public static int offRoad(int ax, int az, int bx, int bz, RouteLine.Cells road) {
        int steps = Math.max(Math.abs(bx - ax), Math.abs(bz - az)), off = 0;
        for (int s = 1; s <= steps; s++) {
            if (!road.open(along(ax, bx, s, steps), along(az, bz, s, steps))) off++;
        }
        return off;
    }

    private static int along(int from, int to, int step, int steps) {
        return (int) Math.floor(from + (double) (to - from) * step / steps + 0.5);
    }

    /** How long a straight stretch takes, in blocks of ordinary walking, when a share of it is road. */
    public static double walked(int ax, int az, int bx, int bz, RouteLine.Cells road, double faster) {
        int steps = Math.max(Math.abs(bx - ax), Math.abs(bz - az));
        if (steps == 0) return 0.0;
        double onRoad = 1.0 - offRoad(ax, az, bx, bz, road) / (double) steps;
        return Math.hypot(bx - ax, bz - az) * (1.0 - onRoad * (1.0 - 1.0 / faster));
    }
}
