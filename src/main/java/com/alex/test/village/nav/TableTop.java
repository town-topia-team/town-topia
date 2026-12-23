package com.alex.test.village.nav;

/**
 * Off the tables (12-21, walking plan): whether a raised map tile is the top of a table, a counter or a bench, so
 * standing spots skip it and routes go round it.
 *
 * <p>Raised and narrow: along x or along z, the run of level table-top tiles through it is at most {@link #MAX_ACROSS}
 * long, and past each end of that run lies floor about one block lower or a seat (a chair, a stair used as one), or
 * nothing to stand on (a wall, or only a deeper drop), with floor or a seat at one end at least. A long table against a
 * wall has chairs or floor in front and the wall behind. Not a top: a stage or
 * a raised floor three or more across, a half step, or anything with a higher tile right beside it (a step of a
 * staircase or a terrace, even one standing free in a room with floor on both sides).
 *
 * <p>Heights are the real standing heights, not block rows: a carpet on a fence stands a block and a sixteenth over the
 * floor though its tile is two rows up. The caller says which tiles stand on a flat full top (not a stair or a slab),
 * checks that for the tile itself, and that it is no door.
 *
 * <p>No Minecraft here (unit-testable): the caller answers {@link Tiles}.
 */
public final class TableTop {

    /** A table is at most this many tiles across. */
    public static final int MAX_ACROSS = 2;
    /** Two tiles stand level within this much (blocks). */
    private static final double LEVEL = 0.25;
    /** Floor beside a table stands this much lower (blocks): a block, give or take a carpet or a slab's difference. */
    private static final double FLOOR_MIN = 0.75;
    private static final double FLOOR_MAX = 1.3;

    /** What the caller's map and world say. */
    public interface Tiles {
        /** The standing height of the routable map tile with its feet at (x, y, z), or NaN when there is none. */
        double stand(int x, int y, int z);
        /** That tile stands on a flat full top, as a table's does (a carpet on a fence too). */
        boolean top(int x, int y, int z);
        /** The block at (x, y, z) is a seat: a chair, a bench, a stair right way up. */
        boolean seat(int x, int y, int z);
    }

    private enum End { FLOOR, SEAT, WALL, OTHER }

    /** With only a seat beside it, a top still needs floor a block lower this near (tiles, any way): the floor before the chairs. */
    private static final int LOWER_NEAR = 3;

    private TableTop() {}

    /** Whether the tile with its feet at (x, y, z) is raised and narrow, as the class says. */
    public static boolean narrowRaised(int x, int y, int z, Tiles tiles) {
        double h = tiles.stand(x, y, z);
        if (Double.isNaN(h)) return false;
        if (higherBeside(x, y, z, h, tiles)) return false;
        return across(x, y, z, h, 1, 0, tiles) || across(x, y, z, h, 0, 1, tiles);
    }

    /**
     * A tile one step higher right beside (x, y, z), any of the four ways: a staircase or a terrace, not a table. Only a
     * step's height: the floor above a low room (two blocks of headroom) is no step.
     */
    private static boolean higherBeside(int x, int y, int z, double h, Tiles tiles) {
        int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] w : ways) {
            for (int fy = y; fy <= y + 2; fy++) {
                double s = tiles.stand(x + w[0], fy, z + w[1]);
                if (!Double.isNaN(s) && s - h >= FLOOR_MIN && s - h <= FLOOR_MAX) return true;
            }
        }
        return false;
    }

    private static boolean across(int x, int y, int z, double h, int dx, int dz, Tiles tiles) {
        int plus = run(x, y, z, h, dx, dz, tiles);
        int minus = run(x, y, z, h, -dx, -dz, tiles);
        if (plus + minus + 1 > MAX_ACROSS) return false;
        End a = end(x + dx * (plus + 1), y, z + dz * (plus + 1), h, tiles);
        End b = end(x - dx * (minus + 1), y, z - dz * (minus + 1), h, tiles);
        if (a == End.OTHER || b == End.OTHER) return false;
        if (a == End.FLOOR || b == End.FLOOR) return true;
        // Only a seat: a stair set into a floor beside a hallway looks the same, so the tile must stand over some floor.
        return (a == End.SEAT || b == End.SEAT) && lowerNear(x, y, z, h, tiles);
    }

    /** Floor about a block lower within {@link #LOWER_NEAR} tiles of (x, y, z). */
    private static boolean lowerNear(int x, int y, int z, double h, Tiles tiles) {
        for (int dx = -LOWER_NEAR; dx <= LOWER_NEAR; dx++) {
            for (int dz = -LOWER_NEAR; dz <= LOWER_NEAR; dz++) {
                for (int fy = y - 2; fy <= y - 1; fy++) {
                    double s = tiles.stand(x + dx, fy, z + dz);
                    if (!Double.isNaN(s) && h - s >= FLOOR_MIN && h - s <= FLOOR_MAX) return true;
                }
            }
        }
        return false;
    }

    /** Level table-top tiles past (x, y, z) one way, counted up to {@link #MAX_ACROSS} (any more is too wide anyway). */
    private static int run(int x, int y, int z, double h, int dx, int dz, Tiles tiles) {
        int n = 0;
        while (n < MAX_ACROSS) {
            int nx = x + dx * (n + 1), nz = z + dz * (n + 1);
            double s = tiles.stand(nx, y, nz);
            if (Double.isNaN(s) || Math.abs(s - h) > LEVEL || !tiles.top(nx, y, nz)) break;
            n++;
        }
        return n;
    }

    /**
     * What lies in the column just past a run's end, looking from two rows down to one row up. A seat a row or two down
     * (beside the table's block: a chair, or a stair the map reads as level with the top) counts as the floor side.
     */
    private static End end(int x, int y, int z, double h, Tiles tiles) {
        if (tiles.seat(x, y - 1, z) || tiles.seat(x, y - 2, z)) return End.SEAT;
        boolean floor = false;
        for (int fy = y - 2; fy <= y + 1; fy++) {
            double s = tiles.stand(x, fy, z);
            if (Double.isNaN(s)) continue;
            double drop = h - s;
            if (drop < FLOOR_MIN) return End.OTHER;   // level, a half step down or higher: not a table's side
            if (drop <= FLOOR_MAX) floor = true;      // a deeper drop counts as nothing to stand on
        }
        return floor ? End.FLOOR : End.WALL;
    }
}
