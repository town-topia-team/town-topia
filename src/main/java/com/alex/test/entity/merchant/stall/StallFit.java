package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.stall.StallFrame.Dir;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Picks where a merchant stands at a stall and the biggest of his layouts that fits there
 * (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md, Goals 2, 3 and 5). He stands behind the counter
 * facing the customers, else beside it facing across it; each spot tries every layout before the next spot, since
 * facing the customers matters more than the size. A layout fits when all its tiles are free floor, none is on the
 * door's inside tile, the customer tile or the counter, and customers can still walk in to the customer tile.
 */
public final class StallFit {

    private StallFit() {}

    /** The plan, or null when the stall has no floor at all. */
    public static StallPlan fit(StallSpace s, MerchantKind kind) {
        Dir side = customerSide(s);
        Tile customer = side == null ? null : s.counter().plus(side.dx(), side.dz());
        Set<Tile> keepClear = new LinkedHashSet<>();
        if (s.doorInside() != null) keepClear.add(s.doorInside());
        if (customer != null && s.floor().contains(customer)) keepClear.add(customer);
        if (s.floor().contains(s.counter())) keepClear.add(s.counter());

        List<StallFrame> candidates = new ArrayList<>();
        if (side != null)
            for (Dir f : List.of(side, side.clockwise(), side.clockwise().opposite())) {
                Tile stand = s.counter().plus(-f.dx(), -f.dz());
                if (s.floor().contains(stand) && !keepClear.contains(stand)) candidates.add(new StallFrame(stand, f));
            }

        List<String> why = new ArrayList<>();
        for (StallFrame frame : candidates) {
            String where = frame.forward() == side ? "behind" : "beside";
            for (StallLayout layout : StallLayouts.of(kind)) {
                if (layout.needsBarrel() && !s.hasBarrel()) {
                    why.add(layout.name() + " " + where + ": no barrel");
                    continue;
                }
                String bad = misfit(s, layout, frame, keepClear, customer);
                if (bad != null) {
                    why.add(layout.name() + " " + where + ": " + bad);
                    continue;
                }
                String variant = layout.variants().isEmpty() ? null
                        : s.walls().contains(frame.toWorld(0, -1)) ? layout.variants().get(0) : layout.variants().get(1);
                why.add(layout.name() + " " + where + ": fits");
                return new StallPlan(frame, layout, variant, goods(layout, frame), keepClear, why);
            }
        }
        if (!candidates.isEmpty()) {
            why.add("pack_down: nothing fits");
            return new StallPlan(candidates.get(0), StallLayouts.FALLBACK, null, Set.of(), keepClear, why);
        }
        Tile near = null;
        for (Tile t : s.floor())
            if (!keepClear.contains(t) && (near == null || dist2(t, s.counter()) < dist2(near, s.counter()))) near = t;
        if (near == null) return null;
        why.add("pack_down: no place behind or beside the counter");
        return new StallPlan(new StallFrame(near, toward(near, s.counter())), StallLayouts.FALLBACK, null, Set.of(),
                keepClear, why);
    }

    /** The side of the counter customers stand on, or null when none can be found. */
    static Dir customerSide(StallSpace s) {
        if (!s.room()) return s.openFacing();
        Tile c = s.counter();
        for (Dir d : Dir.values())                           // a barrel set in the wall: customers in the street
            if (s.outside().contains(c.plus(d.dx(), d.dz()))) return d;
        // the side the customers reach first from where they come in (the door, or the floor beside a door a step up)
        Map<Tile, Integer> fromDoor = steps(s.floor(), s.entries(), Set.of());
        Dir best = null;
        int bestSteps = Integer.MAX_VALUE;
        for (Dir d : Dir.values()) {
            Integer n = fromDoor.get(c.plus(d.dx(), d.dz()));
            if (n != null && n < bestSteps) { bestSteps = n; best = d; }
        }
        return best;
    }

    private static String misfit(StallSpace s, StallLayout layout, StallFrame frame, Set<Tile> keepClear, Tile customer) {
        Set<Tile> covered = new LinkedHashSet<>();
        for (int[] rf : layout.tiles()) {
            Tile t = frame.toWorld(rf[0], rf[1]);
            if (!s.floor().contains(t)) return name(rf) + " off the floor";
            if (keepClear.contains(t)) return name(rf) + " on the way in";
            covered.add(t);
        }
        if (customer != null && s.floor().contains(customer)) {
            Set<Tile> from = new LinkedHashSet<>(s.entries());
            from.removeAll(covered);
            if (!steps(s.floor(), from, covered).containsKey(customer)) return "blocks the way in";
        }
        return null;
    }

    private static Set<Tile> goods(StallLayout layout, StallFrame frame) {
        Set<Tile> g = new LinkedHashSet<>();
        for (int[] rf : layout.tiles()) if (rf[0] != 0 || rf[1] != 0) g.add(frame.toWorld(rf[0], rf[1]));
        return g;
    }

    /** Walking steps from the nearest start tile to every floor tile reachable around {@code blocked}. */
    static Map<Tile, Integer> steps(Set<Tile> floor, Set<Tile> starts, Set<Tile> blocked) {
        Map<Tile, Integer> seen = new HashMap<>();
        ArrayDeque<Tile> queue = new ArrayDeque<>();
        for (Tile t : starts) if (floor.contains(t) && !blocked.contains(t)) { seen.put(t, 0); queue.add(t); }
        while (!queue.isEmpty()) {
            Tile t = queue.poll();
            for (Dir d : Dir.values()) {
                Tile n = t.plus(d.dx(), d.dz());
                if (floor.contains(n) && !blocked.contains(n) && !seen.containsKey(n)) {
                    seen.put(n, seen.get(t) + 1);
                    queue.add(n);
                }
            }
        }
        return seen;
    }

    private static String name(int[] rf) {
        String n = switch (rf[0] + "," + rf[1]) {
            case "0,0" -> "S";
            case "-1,1" -> "L1";
            case "1,1" -> "R1";
            case "-1,0" -> "L0";
            case "1,0" -> "R0";
            case "0,-1" -> "K";
            default -> null;
        };
        return n != null ? n : "(" + rf[0] + "," + rf[1] + ")";
    }

    private static int dist2(Tile a, Tile b) {
        int dx = a.x() - b.x(), dz = a.z() - b.z();
        return dx * dx + dz * dz;
    }

    private static Dir toward(Tile from, Tile to) {
        int dx = to.x() - from.x(), dz = to.z() - from.z();
        return Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Dir.EAST : Dir.WEST) : (dz >= 0 ? Dir.SOUTH : Dir.NORTH);
    }
}
