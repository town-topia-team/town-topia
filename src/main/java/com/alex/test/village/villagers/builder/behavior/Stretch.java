package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.animation.BuilderMove;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Which cell of a layer the Builder does next, and where he goes for the ones after it (round 22 of the 12-28 plan): all he
 * gets at from where he is, then the spot that costs him the least walking and kneeling for each block done from there.
 * Plain numbers only, no Minecraft classes: unit tested. {@link BuildSiteWork} says which cells are open.
 */
final class Stretch {
    private Stretch() {}

    /** An open cell; {@code index}: its place in the order of the phase; {@code kneel}: down on his knee, unless it is above his feet. */
    record Cell(int index, int x, int y, int z, boolean placing, boolean kneel) {
        boolean low(int fy) {
            return kneel && y <= fy;
        }
    }

    /** A place to stand, and the blocks of walking to it. */
    record Tile(int x, int y, int z, double steps) {}

    /** What no hand gets at he heaves up from one spot this far to each side, and this far up. */
    static final int HEAVE_SIDE = 4, HEAVE_UP = 8;
    /** Eyes to the middle of a cell, as in {@link BuildSiteWork}. */
    private static final double REACH_SQ = 5.0 * 5.0;
    /** Ticks: a block of walking, setting off and arriving, going down on the knee and getting up from it. */
    private static final double PER_BLOCK = 6.1, SET_OFF = 10, KNEEL = 30;
    /** A far spot is dearer than its walk alone: what he leaves behind he has to come back for. */
    private static final double STAY_NEAR = 4;
    /** More cells than this make a spot no better. */
    private static final int ENOUGH = 9;

    /** With his hands, or the tool in them, from the tile {@code fx, fy, fz}; never the cell he is in, nor the floor under him. */
    static boolean byHand(int fx, int fy, int fz, Cell cell) {
        int dx = cell.x - fx, dy = cell.y - fy, dz = cell.z - fz;
        if (dx == 0 && dz == 0 && dy >= -1 && dy <= 1) return false;
        double up = dy + 0.5 - 1.6;
        return (cell.placing ? BuilderMove.byHand(dx, dy, dz) : BuilderMove.byHandToDig(dx, dy, dz))
                && dx * dx + dz * dz + up * up <= REACH_SQ;
    }

    /** Too high for his hands, near enough for one good heave. */
    static boolean heaves(int fx, int fy, int fz, Cell cell) {
        int side = Math.max(Math.abs(cell.x - fx), Math.abs(cell.z - fz)), up = cell.y - fy;
        return cell.placing && up >= 3 && up <= HEAVE_UP && side >= 1 && side <= HEAVE_SIDE;
    }

    /**
     * Of the cells he gets at from here, the next: those that leave him on his knee (or his feet) first, then the end of the
     * row nearest to the way he faces. From there he works along to the other end.
     */
    @Nullable
    static Cell next(int fx, int fy, int fz, List<Cell> here, float yaw, boolean kneeling) {
        List<Cell> row = new ArrayList<>();
        for (Cell cell : here) if (cell.low(fy) == kneeling) row.add(cell);
        if (row.isEmpty()) row.addAll(here);
        if (row.isEmpty()) return null;
        row.sort(Comparator.<Cell>comparingDouble(cell -> around(angle(fx, fz, cell, yaw))).thenComparingInt(Cell::index));
        // The widest gap in the circle round him is where the row ends.
        Cell one = row.get(0), other = one;
        double widest = -1;
        for (int i = 0; i < row.size(); i++) {
            Cell a = row.get(i), b = row.get((i + 1) % row.size());
            double gap = row.size() == 1 ? 360 : around(angle(fx, fz, b, yaw) - angle(fx, fz, a, yaw));
            if (gap <= widest + 1e-6) continue;
            widest = gap;
            one = a;
            other = b;
        }
        return turn(yaw, angle(fx, fz, one, yaw)) <= turn(yaw, angle(fx, fz, other, yaw)) ? one : other;
    }

    /** Those of {@code open} he gets at by hand from none of {@code tiles}. */
    static List<Cell> outOfHand(List<Tile> tiles, List<Cell> open) {
        Map<Long, Cell> left = new HashMap<>();
        for (Cell cell : open) left.put(key(cell.x, cell.z), cell);
        for (Tile tile : tiles) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            long key = key(tile.x + dx, tile.z + dz);
            Cell cell = left.get(key);
            if (cell != null && byHand(tile.x, tile.y, tile.z, cell)) left.remove(key);
        }
        List<Cell> out = new ArrayList<>();
        for (Cell cell : open) if (left.containsKey(key(cell.x, cell.z))) out.add(cell);
        return out;
    }

    /** The best of {@code tiles} to do some of {@code open} from, by hand or heaving; null when none is any good. */
    @Nullable
    static Tile spot(List<Tile> tiles, List<Cell> open, boolean heaving) {
        // One layer: no two cells above each other.
        Map<Long, Cell> at = new HashMap<>();
        for (Cell cell : open) at.put(key(cell.x, cell.z), cell);
        Tile best = null;
        double least = 0;
        int side = heaving ? HEAVE_SIDE : 2;
        for (Tile tile : tiles) {
            int count = 0;
            boolean low = false;
            for (int dx = -side; dx <= side; dx++) for (int dz = -side; dz <= side; dz++) {
                Cell cell = at.get(key(tile.x + dx, tile.z + dz));
                if (cell == null || !(heaving ? heaves(tile.x, tile.y, tile.z, cell) : byHand(tile.x, tile.y, tile.z, cell))) continue;
                count++;
                low |= cell.low(tile.y);
            }
            if (count == 0) continue;
            double walk = tile.steps == 0 ? 0 : tile.steps * PER_BLOCK + SET_OFF;
            double cost = (walk + (low ? KNEEL : 0)) / Math.min(count, ENOUGH) + STAY_NEAR * tile.steps;
            if (best == null || cost < least - 1e-9) {
                best = tile;
                least = cost;
            }
        }
        return best;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static double angle(int fx, int fz, Cell cell, float yaw) {
        return cell.x == fx && cell.z == fz ? yaw : BuilderMove.yawTo(cell.x - fx, cell.z - fz);
    }

    /** 0 to 360. */
    private static double around(double angle) {
        return ((angle % 360) + 360) % 360;
    }

    private static double turn(double from, double to) {
        double d = around(to - from);
        return d > 180 ? 360 - d : d;
    }
}
