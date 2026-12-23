package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.stall.StallFrame.Dir;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Where a merchant strolls while nobody is at his stall (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md,
 * Goal 1): short walks to free floor within 3 blocks of his stand, over floor tiles only, never across his goods, a
 * pause between; in a room every 4th stroll goes to the door's inside tile to peek out.
 */
public final class StallWander {

    /** A walk: the tiles to step through (not the one he is on; empty = stay), whether it ends peeking out, the pause. */
    public record Stroll(List<Tile> path, boolean peek, int pauseTicks) {}

    static final int REACH = 3, PEEK_EVERY = 4, PAUSE_MIN = 60, PAUSE_MAX = 140;

    private final StallPlan plan;
    private final Set<Tile> walkable;
    private final Tile door;
    private final Random random;
    private Tile at;
    private int strolls;

    /** {@code doorInside} is the room's door inside tile, null for an open stall (no peeking). */
    public StallWander(StallPlan plan, Set<Tile> floor, Tile doorInside, long seed) {
        this.plan = plan;
        this.walkable = new LinkedHashSet<>(floor);
        this.walkable.removeAll(plan.goods());
        this.door = doorInside;
        this.random = new Random(seed);
        this.at = plan.frame().stand();
    }

    /** The next stroll, from where the last one ended. */
    public Stroll next() {
        int pause = PAUSE_MIN + random.nextInt(PAUSE_MAX - PAUSE_MIN + 1);
        Map<Tile, Tile> from = routes(at);
        boolean peekDue = door != null && ++strolls % PEEK_EVERY == 0;
        if (door == null) strolls++;
        if (peekDue && from.containsKey(door) && !door.equals(at)) return go(from, door, true, pause);
        Tile stand = plan.frame().stand();
        List<Tile> targets = new ArrayList<>();
        for (Tile t : from.keySet())
            if (t.chebyshev(stand) <= REACH && !t.equals(stand) && !t.equals(at) && !plan.keepClear().contains(t))
                targets.add(t);
        if (targets.isEmpty()) return new Stroll(List.of(), false, pause);
        return go(from, targets.get(random.nextInt(targets.size())), false, pause);
    }

    /** The way back to his stand from {@code from} over the same tiles (empty when he is there or cannot get there). */
    public List<Tile> pathHome(Tile from) {
        at = from;
        Map<Tile, Tile> routes = routes(from);
        Tile stand = plan.frame().stand();
        if (from.equals(stand) || !routes.containsKey(stand)) return List.of();
        at = stand;
        return path(routes, stand);
    }

    /** Whether any of the positions (block x, z) is within {@code within} blocks of the stand's middle. */
    public static boolean someoneNear(Tile stand, List<double[]> xz, double within) {
        for (double[] p : xz) {
            double dx = p[0] - (stand.x() + 0.5), dz = p[1] - (stand.z() + 0.5);
            if (dx * dx + dz * dz < within * within) return true;
        }
        return false;
    }

    private Stroll go(Map<Tile, Tile> from, Tile to, boolean peek, int pause) {
        at = to;
        return new Stroll(path(from, to), peek, pause);
    }

    /** Breadth-first routes from {@code start}: each reachable tile mapped to the tile it is reached from. */
    private Map<Tile, Tile> routes(Tile start) {
        Map<Tile, Tile> parent = new HashMap<>();
        parent.put(start, start);
        ArrayDeque<Tile> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            Tile t = queue.poll();
            for (Dir d : Dir.values()) {
                Tile n = t.plus(d.dx(), d.dz());
                if (walkable.contains(n) && !parent.containsKey(n)) {
                    parent.put(n, t);
                    queue.add(n);
                }
            }
        }
        return parent;
    }

    private static List<Tile> path(Map<Tile, Tile> parent, Tile to) {
        List<Tile> path = new ArrayList<>();
        for (Tile t = to; !parent.get(t).equals(t); t = parent.get(t)) path.add(0, t);
        return path;
    }
}
