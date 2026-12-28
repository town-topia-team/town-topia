package com.alex.test.village.golem.workshop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Finds the plinth of a golem workshop: 3 by 3 floor on one level with 4 blocks of air above all of it.
 * No Minecraft types, so it can be tested.
 */
public final class PlinthFinder {

    /** Blocks from the middle to the edge of the 3 by 3. */
    public static final int REACH = 1;
    /** Blocks of air a golem needs above the floor. */
    public static final int HEIGHT = 4;

    /** The air just above one block of floor. */
    public record Cell(int x, int y, int z) {
        Cell up(int by) { return new Cell(x, y + by, z); }
    }

    /** What stands in the world. */
    public interface World {
        /** Whether the block below this cell is a whole floor. */
        boolean floor(Cell cell);

        /** Whether this cell has nothing in it, or only what gives way (grass, snow). */
        boolean clear(Cell cell);
    }

    /**
     * @param middle  the plinth's middle, or null when there is none
     * @param blocked without a plinth: the block in the way of the best place, or null when no 3 by 3 floor is there at all
     */
    public record Result(Cell middle, Cell blocked) {}

    private PlinthFinder() {}

    /** The place with the lowest {@code cost} among the clear ones. {@code tiles}: where a villager can stand. */
    public static Result find(Collection<Cell> tiles, World world, ToDoubleFunction<Cell> cost) {
        Set<Cell> stands = new HashSet<>(tiles);
        Map<Cell, Cell> firstBlocked = new HashMap<>();
        Cell best = null, blocked = null;
        double bestCost = Double.MAX_VALUE, blockedCost = Double.MAX_VALUE;
        int fewest = Integer.MAX_VALUE;
        for (Cell middle : stands) {
            List<Cell> floor = square(middle);
            boolean whole = true;
            for (Cell cell : floor) {
                if (!stands.contains(cell) || !world.floor(cell)) {
                    whole = false;
                    break;
                }
            }
            if (!whole) continue;
            int columns = 0;
            Cell first = null;
            for (Cell cell : floor) {
                Cell hit = firstBlocked.computeIfAbsent(cell, at -> {
                    Cell found = firstBlocked(at, world);
                    return found == null ? at.up(-1) : found;
                });
                if (hit.y() < cell.y()) continue;
                columns++;
                if (first == null || hit.y() < first.y()) first = hit;
            }
            double price = cost.applyAsDouble(middle);
            if (columns == 0) {
                if (price < bestCost) {
                    bestCost = price;
                    best = middle;
                }
            } else if (columns < fewest || columns == fewest && price < blockedCost) {
                fewest = columns;
                blockedCost = price;
                blocked = first;
            }
        }
        return best != null ? new Result(best, null) : new Result(null, blocked);
    }

    /** What spoils a plinth that is known already: a block in its air, or a missing block of its floor. Null: it is fine. */
    public static Cell spoiledBy(Cell middle, World world) {
        for (Cell cell : square(middle)) {
            if (!world.floor(cell)) return cell.up(-1);
        }
        for (Cell cell : square(middle)) {
            Cell hit = firstBlocked(cell, world);
            if (hit != null) return hit;
        }
        return null;
    }

    /** Whether two plinths share a block of floor. */
    public static boolean overlap(Cell a, Cell b) {
        return Math.abs(a.x() - b.x()) <= 2 * REACH && Math.abs(a.z() - b.z()) <= 2 * REACH
                && Math.abs(a.y() - b.y()) < HEIGHT;
    }

    /** Whether a tile is one of the plinth's nine. */
    public static boolean covers(Cell middle, Cell tile) {
        return Math.abs(middle.x() - tile.x()) <= REACH && Math.abs(middle.z() - tile.z()) <= REACH;
    }

    private static Cell firstBlocked(Cell floor, World world) {
        for (int up = 0; up < HEIGHT; up++) {
            if (!world.clear(floor.up(up))) return floor.up(up);
        }
        return null;
    }

    private static List<Cell> square(Cell middle) {
        List<Cell> cells = new ArrayList<>(9);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) cells.add(new Cell(middle.x() + dx, middle.y(), middle.z() + dz));
        }
        return cells;
    }
}
