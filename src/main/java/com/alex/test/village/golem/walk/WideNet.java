package com.alex.test.village.golem.walk;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongPredicate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * The ground of all patches together, which parts of it join, and the way from one place to another ({@link WidePatch}). From a place the body goes to the
 * four beside it: up a block at the most (it steps up), down three. Whatever lies between two places is covered by the two, so every step is one the whole
 * body fits through. Never changed once made. No Minecraft in here.
 */
public final class WideNet {

    static final double STEP_UP = 1.001, FALLS = 3.001, LEVEL = 0.2;
    private static final int[] DX = {1, -1, 0, 0}, DZ = {0, 0, 1, -1};
    /** The most places one search looks at. */
    private static final int LOOKS_AT = 80_000;
    /** An edge costs this much more than a plain place, a drop of more than a block this much. */
    private static final double EDGE = 1.5, DROP = 2, CLIMB = 0.5;

    /** One place to stand; {@code id} names it in this net. */
    public record Place(int x, int z, double stand, boolean edge, long id) {
        public double middleX() { return x + 1; }
        public double middleZ() { return z + 1; }
    }

    /** @param whole false: there is no way, this one ends at the nearest place that can be reached */
    public record Way(List<Place> places, boolean whole) {
        public Place end() { return places.get(places.size() - 1); }
    }

    private final Long2ObjectOpenHashMap<WidePatch> patches;
    private final Long2ObjectOpenHashMap<int[]> parts;
    /** How many places each part has. */
    private final IntArrayList sizes = new IntArrayList();
    private final double tall;

    WideNet(Long2ObjectMap<WidePatch> made, double tall) {
        this.patches = new Long2ObjectOpenHashMap<>(made);
        this.tall = tall;
        this.parts = new Long2ObjectOpenHashMap<>(made.size() * 2);
        for (var one : patches.long2ObjectEntrySet()) parts.put(one.getLongKey(), new int[one.getValue().size()]);
        join();
    }

    public int patches() { return patches.size(); }
    boolean has(int x, int z) { return patches.containsKey(WidePatch.key(x >> 4, z >> 4)); }

    // ---- places -----------------------------------------------------------------------------------------------------

    private static long id(int x, int z, int floor) { return (long) (x & 0x3FFFFFF) << 32 | (long) (z & 0x3FFFFFF) << 6 | floor; }
    private static int xOf(long id) { return (int) (id >> 32) << 6 >> 6; }
    private static int zOf(long id) { return (int) (id >> 6) << 6 >> 6; }
    private static int floorOf(long id) { return (int) id & 63; }
    /** The same for all floors of one spot, whatever net it is from. */
    static long spot(long id) { return id >> 6; }

    private Place place(WidePatch patch, int x, int z, int i, int first) {
        return new Place(x, z, patch.stand[i], patch.edge[i], id(x, z, i - first));
    }

    /** The place at {@code x, z} whose floor is nearest to {@code y}, at most {@code off} away; null: none. */
    public Place at(int x, int z, double y, double off) {
        WidePatch patch = patches.get(WidePatch.key(x >> 4, z >> 4));
        if (patch == null) return null;
        int c = WidePatch.column(x, z), best = -1;
        for (int i = patch.from[c]; i < patch.from[c + 1]; i++)
            if (Math.abs(patch.stand[i] - y) <= off && (best < 0 || Math.abs(patch.stand[i] - y) < Math.abs(patch.stand[best] - y))) best = i;
        return best < 0 ? null : place(patch, x, z, best, patch.from[c]);
    }

    /** The place whose middle is nearest to a spot in the world, at most {@code far} beside and {@code off} above or below it, among those that will do. */
    public Place nearest(double x, double y, double z, double far, double off, java.util.function.Predicate<Place> will) {
        Place best = null;
        double least = far * far + 1e-9;
        int r = (int) Math.ceil(far);
        int mx = (int) Math.round(x - 1), mz = (int) Math.round(z - 1);
        for (int px = mx - r; px <= mx + r; px++) for (int pz = mz - r; pz <= mz + r; pz++) {
            double dx = px + 1 - x, dz = pz + 1 - z, flat = dx * dx + dz * dz;
            if (flat > least) continue;
            Place one = at(px, pz, y, off);
            if (one == null) continue;
            double dy = one.stand - y, d = flat + dy * dy * 0.25;
            if (d < least && will.test(one)) {
                least = d;
                best = one;
            }
        }
        return best;
    }

    /** Level open ground for the straight line: no edge, no step. */
    public boolean open(int x, int z, double stand) {
        Place one = at(x, z, stand, LEVEL);
        return one != null && !one.edge;
    }

    /** The part of the ground it belongs to, and how big that is. */
    public int part(Place place) {
        WidePatch patch = patches.get(WidePatch.key(place.x >> 4, place.z >> 4));
        return parts.get(WidePatch.key(place.x >> 4, place.z >> 4))[patch.from[WidePatch.column(place.x, place.z)] + floorOf(place.id)];
    }

    public int sizeOf(int part) { return sizes.getInt(part - 1); }

    // ---- steps ------------------------------------------------------------------------------------------------------

    /** Whether the body gets from place {@code i} of {@code a} onto place {@code j} of {@code b} beside it. */
    private boolean steps(WidePatch a, int i, WidePatch b, int j) {
        double rise = b.stand[j] - a.stand[i];
        return rise >= 0 ? rise <= STEP_UP && a.room[i] >= tall + rise - 1e-3 : -rise <= FALLS && b.room[j] >= tall - rise - 1e-3;
    }

    /** Numbers the parts: everywhere in one of them can be walked to and back. */
    private void join() {
        LongArrayFIFOQueue open = new LongArrayFIFOQueue();
        for (var one : patches.long2ObjectEntrySet()) {
            int cx = (int) (one.getLongKey() >> 32), cz = (int) one.getLongKey();
            WidePatch patch = one.getValue();
            int[] mine = parts.get(one.getLongKey());
            for (int c = 0; c < 256; c++) for (int i = patch.from[c]; i < patch.from[c + 1]; i++) {
                if (mine[i] != 0) continue;
                int part = sizes.size() + 1, count = 0;
                mine[i] = part;
                open.enqueue(id((cx << 4) + (c >> 4), (cz << 4) + (c & 15), i - patch.from[c]));
                while (!open.isEmpty()) {
                    long at = open.dequeueLong();
                    count++;
                    int x = xOf(at), z = zOf(at);
                    WidePatch a = patches.get(WidePatch.key(x >> 4, z >> 4));
                    int ai = a.from[WidePatch.column(x, z)] + floorOf(at);
                    for (int d = 0; d < 4; d++) {
                        int nx = x + DX[d], nz = z + DZ[d];
                        long key = WidePatch.key(nx >> 4, nz >> 4);
                        WidePatch b = patches.get(key);
                        if (b == null) continue;
                        int[] theirs = parts.get(key);
                        int nc = WidePatch.column(nx, nz), first = b.from[nc];
                        for (int j = first; j < b.from[nc + 1]; j++) {
                            if (theirs[j] != 0 || !steps(a, ai, b, j) || !steps(b, j, a, ai)) continue;
                            theirs[j] = part;
                            open.enqueue(id(nx, nz, j - first));
                        }
                    }
                }
                sizes.add(count);
            }
        }
    }

    private record Open(long id, double cost, double sum) {}

    /**
     * The way from one place to another, over places {@code avoid} does not name; when there is none, to the nearest place it can get to. Null only when it
     * could look at nothing.
     */
    public Way find(Place from, Place to, LongPredicate avoid) {
        Long2LongOpenHashMap before = new Long2LongOpenHashMap();
        Long2ObjectOpenHashMap<Double> cost = new Long2ObjectOpenHashMap<>();
        PriorityQueue<Open> open = new PriorityQueue<>((p, q) -> p.sum != q.sum ? Double.compare(p.sum, q.sum) : Double.compare(q.cost, p.cost));
        cost.put(from.id, (Double) 0.0);
        open.add(new Open(from.id, 0, left(from.x, from.z, from.stand, to)));
        long nearest = from.id;
        double least = left(from.x, from.z, from.stand, to);
        int looked = 0;
        while (!open.isEmpty()) {
            Open now = open.poll();
            if (now.cost > cost.get(now.id)) continue;
            if (now.id == to.id) return new Way(back(before, from.id, now.id), true);
            if (++looked > LOOKS_AT) break;
            int x = xOf(now.id), z = zOf(now.id);
            WidePatch a = patches.get(WidePatch.key(x >> 4, z >> 4));
            int i = a.from[WidePatch.column(x, z)] + floorOf(now.id);
            double left = left(x, z, a.stand[i], to);
            if (left < least) {
                least = left;
                nearest = now.id;
            }
            for (int d = 0; d < 4; d++) {
                int nx = x + DX[d], nz = z + DZ[d];
                WidePatch b = patches.get(WidePatch.key(nx >> 4, nz >> 4));
                if (b == null) continue;
                int c = WidePatch.column(nx, nz), first = b.from[c];
                for (int j = first; j < b.from[c + 1]; j++) {
                    if (!steps(a, i, b, j)) continue;
                    long id = id(nx, nz, j - first);
                    if (id != to.id && avoid.test(id)) continue;
                    double rise = b.stand[j] - a.stand[i];
                    double sum = now.cost + 1 + (b.edge[j] ? EDGE : 0) + (rise > LEVEL ? CLIMB : rise < -STEP_UP ? DROP : 0);
                    Double known = cost.get(id);
                    if (known != null && known <= sum) continue;
                    cost.put(id, (Double) sum);
                    before.put(id, now.id);
                    open.add(new Open(id, sum, sum + left(nx, nz, b.stand[j], to)));
                }
            }
        }
        return new Way(back(before, from.id, nearest), false);
    }

    private static double left(int x, int z, double y, Place to) {
        return Math.abs(x - to.x) + Math.abs(z - to.z) + Math.max(0, Math.abs(y - to.stand) - 1) * 0.5;
    }

    private List<Place> back(Long2LongOpenHashMap before, long from, long end) {
        List<Place> way = new ArrayList<>();
        for (long id = end; ; id = before.get(id)) {
            int x = xOf(id), z = zOf(id);
            WidePatch patch = patches.get(WidePatch.key(x >> 4, z >> 4));
            int first = patch.from[WidePatch.column(x, z)];
            way.add(place(patch, x, z, first + floorOf(id), first));
            if (id == from) break;
        }
        Collections.reverse(way);
        return way;
    }
}
