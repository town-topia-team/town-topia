package com.alex.test.village.nav;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Raiders reach the village, round 1 (12-21): one flood from the village's doors outward, every step
 * taken backwards, so each tile it reaches is one a body can really walk in from. It knows how many
 * tiles that walk is and which door it ends at.
 *
 * <p>A village can be in several parts (a hut across a river, a room behind a door the dead cannot
 * open). The flood runs for the part most doors belong to; doors outside it have no {@link #doorTile}.
 *
 * <p>Knows nothing of Minecraft (see {@link TileAdapter}). Tiles are told apart by identity. Reads the
 * tiles only through {@link Ground}, so it may run on a worker thread.
 */
public final class WalkInFlood<T> {

    /** The ground as one kind of body walks it. */
    public interface Ground<T> {
        /** Every tile stored beside {@code tile}, whether or not it can be walked to. */
        T[] beside(T tile);

        /** A body on {@code from} can step onto {@code to}, and may stand on both. */
        boolean canWalk(T from, T to);
    }

    private final List<T> tiles;
    private final int[] steps;
    private final int[] door;
    private final List<T> doorTiles;

    private WalkInFlood(List<T> tiles, int[] steps, int[] door, List<T> doorTiles) {
        this.tiles = tiles;
        this.steps = steps;
        this.door = door;
        this.doorTiles = doorTiles;
    }

    /**
     * @param doors     per door the tiles a body may stand on to be at it (none: it cannot get near), the doors that
     *                  matter most first
     * @param mostTiles looking for the main part stops after this many tiles; the best part so far is used
     * @return null when no door has a tile
     */
    @Nullable
    public static <T> WalkInFlood<T> of(List<List<T>> doors, Ground<T> ground, int mostTiles) {
        Set<T> main = mainPart(doors, ground, mostTiles);
        if (main == null) return null;
        List<T> order = new ArrayList<>(main.size());
        IdentityHashMap<T, Integer> index = new IdentityHashMap<>(main.size());
        int[] steps = new int[Math.max(16, main.size())];
        int[] door = new int[steps.length];
        List<T> doorTiles = new ArrayList<>(Collections.nCopies(doors.size(), null));
        for (int d = 0; d < doors.size(); d++) {
            for (T tile : doors.get(d)) {
                if (!main.contains(tile)) continue;
                if (doorTiles.get(d) == null) doorTiles.set(d, tile);
                if (index.putIfAbsent(tile, order.size()) != null) continue;
                if (order.size() == door.length) {
                    steps = Arrays.copyOf(steps, steps.length * 2);
                    door = Arrays.copyOf(door, door.length * 2);
                }
                door[order.size()] = d;
                order.add(tile);
            }
        }
        for (int i = 0; i < order.size(); i++) {
            T at = order.get(i);
            for (T from : ground.beside(at)) {
                if (from == null || index.containsKey(from) || !ground.canWalk(from, at)) continue;
                int next = order.size();
                if (next == steps.length) {
                    steps = Arrays.copyOf(steps, steps.length * 2);
                    door = Arrays.copyOf(door, door.length * 2);
                }
                steps[next] = steps[i] + 1;
                door[next] = door[i];
                index.put(from, next);
                order.add(from);
            }
        }
        return new WalkInFlood<>(Collections.unmodifiableList(order), Arrays.copyOf(steps, order.size()),
                Arrays.copyOf(door, order.size()), Collections.unmodifiableList(doorTiles));
    }

    /** All tiles that lead to the part of the village with the most doors, or null with no door tile at all. */
    @Nullable
    private static <T> Set<T> mainPart(List<List<T>> doors, Ground<T> ground, int mostTiles) {
        List<Set<T>> parts = new ArrayList<>();
        Set<T> best = null;
        int bestDoors = 0;
        int spent = 0;
        for (List<T> door : doors) {
            for (T tile : door) {
                boolean known = false;
                for (Set<T> part : parts) known |= part.contains(tile);
                if (known) continue;
                Set<T> part = leadingTo(tile, ground);
                parts.add(part);
                spent += part.size();
                int count = 0;
                for (List<T> other : doors) {
                    for (T t : other) {
                        if (part.contains(t)) {
                            count++;
                            break;
                        }
                    }
                }
                if (best == null || count > bestDoors || count == bestDoors && part.size() > best.size()) {
                    best = part;
                    bestDoors = count;
                }
                if (spent >= mostTiles) return best;
            }
            // More than half the doors: no other part has more. Asked once both sides of this door were looked at:
            // with one door, the room behind it and the street in front of it lead to as many.
            if (bestDoors * 2 > doors.size()) return best;
        }
        return best;
    }

    private static <T> Set<T> leadingTo(T goal, Ground<T> ground) {
        Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<T> queue = new ArrayList<>();
        seen.add(goal);
        queue.add(goal);
        for (int i = 0; i < queue.size(); i++) {
            T at = queue.get(i);
            for (T from : ground.beside(at)) {
                if (from != null && !seen.contains(from) && ground.canWalk(from, at)) {
                    seen.add(from);
                    queue.add(from);
                }
            }
        }
        return seen;
    }

    /** Every tile that leads in, nearest first. */
    public List<T> tiles() { return tiles; }

    /** Tiles to walk from tile {@code index} of {@link #tiles} to its door. */
    public int steps(int index) { return steps[index]; }

    /** The door (as listed) the walk from tile {@code index} ends at. */
    public int door(int index) { return door[index]; }

    /** Where a body stands to be at door {@code door}; null for one outside the main part. */
    @Nullable
    public T doorTile(int door) { return doorTiles.get(door); }
}
