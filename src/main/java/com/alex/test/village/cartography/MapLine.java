package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A line drawn on the village map, corner to corner in blocks (x, z, x, z, ...). Never changes once made.
 * Minecraft-free (JUnit runs without the game).
 */
public final class MapLine {

    /** Corners a drawn line keeps at most: what a freehand drag comes down to. */
    public static final int MOST_CORNERS = 96;
    /** How far a corner may stand off the line that replaces it, in blocks. */
    private static final double SMOOTH = 1.5;

    private final int[] corners;

    private MapLine(int[] corners) {
        this.corners = corners;
    }

    /** The line through these places, or null with fewer than two different ones. */
    public static MapLine of(int[] places) {
        int[] kept = new int[places.length & ~1];
        int count = 0;
        for (int i = 0; i + 1 < places.length; i += 2) {
            if (count > 0 && kept[count - 2] == places[i] && kept[count - 1] == places[i + 1]) continue;
            kept[count++] = places[i];
            kept[count++] = places[i + 1];
        }
        return count < 4 ? null : new MapLine(Arrays.copyOf(kept, count));
    }

    /** A freehand drag as a line: the small wobbles go, the bends stay. Null for a drag that went nowhere. */
    public static MapLine drawn(int[] places) {
        MapLine line = of(places);
        if (line == null) return null;
        MapLine smooth = line.simplified(SMOOTH);
        for (double off = SMOOTH * 1.5; smooth.size() > MOST_CORNERS; off *= 1.5) smooth = line.simplified(off);
        return smooth;
    }

    public int size() { return corners.length / 2; }
    public int x(int corner) { return corners[corner * 2]; }
    public int z(int corner) { return corners[corner * 2 + 1]; }
    public int[] places() { return corners.clone(); }

    /** In blocks; a loop also counts the way back from the end to the start. */
    public double length(boolean loop) {
        double length = 0;
        for (int i = 1; i < size(); i++) length += Math.hypot(x(i) - x(i - 1), z(i) - z(i - 1));
        if (loop) length += Math.hypot(x(0) - x(size() - 1), z(0) - z(size() - 1));
        return length;
    }

    /**
     * Places along the line about {@code step} blocks apart, evenly spread (x, z, x, z, ...). An open line has one at
     * both ends; a loop starts at the line's start and does not name it twice.
     */
    public int[] along(double step, boolean loop) {
        double length = length(loop);
        int gaps = Math.max(1, (int) Math.round(length / step));
        int count = loop ? gaps : gaps + 1;
        int[] places = new int[count * 2];
        int corner = 0;
        double behind = 0;
        for (int i = 0; i < count; i++) {
            double at = length * i / gaps;
            double part = part(corner);
            while (corner < size() - (loop ? 1 : 2) && behind + part < at) {
                behind += part;
                part = part(++corner);
            }
            double share = part == 0 ? 0 : Math.min(1, (at - behind) / part);
            int next = (corner + 1) % size();
            places[i * 2] = (int) Math.round(x(corner) + (x(next) - x(corner)) * share);
            places[i * 2 + 1] = (int) Math.round(z(corner) + (z(next) - z(corner)) * share);
        }
        return places;
    }

    private double part(int corner) {
        int next = (corner + 1) % size();
        return Math.hypot(x(next) - x(corner), z(next) - z(corner));
    }

    /**
     * Every block of a strip {@code wide} blocks across along the line, from its start to its end, each once
     * (x, z, x, z, ...). Neighbours in the list are neighbours on the ground, so it can be walked in this order.
     */
    public int[] strip(int wide) {
        // An even strip has no middle row of blocks: the line then runs between two rows.
        double shift = wide % 2 == 0 ? 0.5 : 0, reach = wide / 2.0 - 0.25;
        int around = (int) Math.ceil(reach) + 1;
        java.util.LinkedHashSet<Long> blocks = new java.util.LinkedHashSet<>();
        for (int part = 0; part < size() - 1; part++) {
            double length = part(part);
            int steps = Math.max(1, (int) Math.ceil(length * 2));
            for (int step = 0; step <= steps; step++) {
                double share = step / (double) steps;
                double px = x(part) + (x(part + 1) - x(part)) * share + shift, pz = z(part) + (z(part + 1) - z(part)) * share + shift;
                int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
                for (int dx = -around; dx <= around; dx++) {
                    for (int dz = -around; dz <= around; dz++) {
                        if (Math.hypot(bx + dx - px, bz + dz - pz) <= Math.max(reach, 0.75)) blocks.add((long) (bx + dx) << 32 | bz + dz & 0xFFFFFFFFL);
                    }
                }
            }
        }
        int[] places = new int[blocks.size() * 2];
        int i = 0;
        for (long block : blocks) {
            places[i++] = (int) (block >> 32);
            places[i++] = (int) block;
        }
        return places;
    }

    /** How far a place is from the line. */
    public double distance(double x, double z, boolean loop) {
        double best = Double.MAX_VALUE;
        for (int i = 1; i < size(); i++) best = Math.min(best, distance(x, z, x(i - 1), z(i - 1), x(i), z(i)));
        if (loop) best = Math.min(best, distance(x, z, x(size() - 1), z(size() - 1), x(0), z(0)));
        return best;
    }

    private static double distance(double x, double z, double x1, double z1, double x2, double z2) {
        double dx = x2 - x1, dz = z2 - z1, square = dx * dx + dz * dz;
        double share = square == 0 ? 0 : Math.max(0, Math.min(1, ((x - x1) * dx + (z - z1) * dz) / square));
        return Math.hypot(x - x1 - dx * share, z - z1 - dz * share);
    }

    /** The same line without the corners that stand no further than {@code off} from it (Douglas-Peucker). */
    private MapLine simplified(double off) {
        boolean[] keep = new boolean[size()];
        keep[0] = keep[size() - 1] = true;
        List<int[]> open = new ArrayList<>(List.of(new int[] {0, size() - 1}));
        while (!open.isEmpty()) {
            int[] part = open.remove(open.size() - 1);
            int furthest = -1;
            double most = off;
            for (int i = part[0] + 1; i < part[1]; i++) {
                double away = distance(x(i), z(i), x(part[0]), z(part[0]), x(part[1]), z(part[1]));
                if (away > most) {
                    most = away;
                    furthest = i;
                }
            }
            if (furthest < 0) continue;
            keep[furthest] = true;
            open.add(new int[] {part[0], furthest});
            open.add(new int[] {furthest, part[1]});
        }
        int[] kept = new int[corners.length];
        int count = 0;
        for (int i = 0; i < size(); i++) {
            if (!keep[i]) continue;
            kept[count++] = x(i);
            kept[count++] = z(i);
        }
        return new MapLine(Arrays.copyOf(kept, count));
    }
}
