package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The areas drawn on a village's map: where lumberjacks cut, where they never cut, and ground nobody plants or
 * tills. Every one is a box of whole blocks, from the bottom of the world to its top. Minecraft-free.
 *
 * <p>With no areas at all every answer is the village's old behaviour.
 */
public final class MapAreas {

    /** At most this many areas a village. */
    public static final int MOST = 64;
    /** A box thinner than this is a slip of the mouse. */
    public static final int SMALLEST = 2;

    public enum Kind {
        /** Lumberjacks cut only in these, once there is one. */
        CUT,
        /** Trees here are left alone; wins over {@link #CUT}. */
        NEVER_CUT,
        /** No new fields, bushes, cane or saplings, no traveller camps. What is there stays and is looked after. */
        KEEP_CLEAR
    }

    /** One area in blocks, both ends included. */
    public record Area(int id, Kind kind, int minX, int minZ, int maxX, int maxZ) {
        public boolean holds(int x, int z) { return x >= minX && x <= maxX && z >= minZ && z <= maxZ; }
        public int width() { return maxX - minX + 1; }
        public int depth() { return maxZ - minZ + 1; }

        boolean covers(Area other) {
            return minX <= other.minX && minZ <= other.minZ && maxX >= other.maxX && maxZ >= other.maxZ;
        }
    }

    private final List<Area> areas = new ArrayList<>();
    private int nextId = 1;
    private boolean cutsSomewhere, keepsSomewhere;
    /** The village's land in blocks {minX, minZ, maxX, maxZ}; null until it is known. */
    private int[] land;
    private int version, clearVersion = 1;

    public List<Area> all() { return List.copyOf(areas); }
    public boolean isEmpty() { return areas.isEmpty(); }
    /** Moves with every area drawn or rubbed out, and when the land changes. */
    public int version() { return version; }
    /** Moves only when it may matter to ground marked "Keep clear". */
    public int clearVersion() { return clearVersion; }

    /**
     * The village's land in chunks {minX, minZ, maxX, maxZ}. An area left wholly outside it (a smaller border, a Town
     * Hall moved away) is kept but says nothing: nobody could see it on the map to rub it out, and one lumber area out
     * there would stop all cutting inside.
     */
    public void setLand(int[] chunks) {
        int[] next = chunks == null ? null : new int[] {chunks[0] << 4, chunks[1] << 4, (chunks[2] << 4) + 15, (chunks[3] << 4) + 15};
        if (java.util.Arrays.equals(land, next)) return;
        land = next;
        count();
    }

    private boolean onLand(Area area) {
        return land == null || area.maxX >= land[0] && area.maxZ >= land[1] && area.minX <= land[2] && area.minZ <= land[3];
    }

    /** Whether lumberjacks may fell a tree whose foot stands here. */
    public boolean mayCut(int x, int z) {
        boolean inside = !cutsSomewhere;
        for (Area area : areas) {
            if (area.kind == Kind.KEEP_CLEAR || !area.holds(x, z)) continue;
            if (area.kind == Kind.NEVER_CUT) return false;
            inside = true;
        }
        return inside;
    }

    /**
     * Whether a tree with these feet (x, z, x, z, ...) may be felled. Trees that touch come down together, so all their
     * feet count: none in a "Never cut" area, and at least one in a "Cut here" area once there is one.
     */
    public boolean mayCut(int[] feet) {
        boolean inside = !cutsSomewhere;
        for (int i = 0; i + 1 < feet.length; i += 2) {
            for (Area area : areas) {
                if (area.kind == Kind.KEEP_CLEAR || !area.holds(feet[i], feet[i + 1])) continue;
                if (area.kind == Kind.NEVER_CUT) return false;
                inside = true;
            }
        }
        return inside;
    }

    /** A quick look before the tree itself is known: false when a tree with a foot here and the others at most {@code reach} away can't be felled. */
    public boolean mayCutNear(int x, int z, int reach) {
        boolean near = !cutsSomewhere;
        for (Area area : areas) {
            if (area.kind == Kind.NEVER_CUT && area.holds(x, z)) return false;
            if (!near && area.kind == Kind.CUT) {
                near = x >= area.minX - reach && x <= area.maxX + reach && z >= area.minZ - reach && z <= area.maxZ + reach;
            }
        }
        return near;
    }

    /** Whether any area says something about trees. */
    public boolean limitsCutting() {
        for (Area area : areas) if (area.kind != Kind.KEEP_CLEAR && onLand(area)) return true;
        return false;
    }

    /** Whether nobody may plant, till or camp here. */
    public boolean keepsClear(int x, int z) {
        if (!keepsSomewhere) return false;
        for (Area area : areas) if (area.kind == Kind.KEEP_CLEAR && area.holds(x, z)) return true;
        return false;
    }

    public boolean isFull() { return areas.size() >= MOST; }

    /**
     * Draws a box between two corners. Areas of its kind lying wholly inside it are swallowed; one that already
     * covers it is handed back and nothing changes. Null when there are {@value #MOST} areas already.
     */
    public Area add(Kind kind, int x1, int z1, int x2, int z2) {
        Area next = new Area(nextId, kind, Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2));
        for (Area area : areas) if (area.kind == kind && area.covers(next)) return area;
        areas.removeIf(area -> area.kind == kind && next.covers(area));
        if (isFull()) return null;
        areas.add(next);
        nextId++;
        count();
        return next;
    }

    /** Rubs one area out; the one it was, or null when there is none with this number. */
    public Area remove(int id) {
        for (Iterator<Area> it = areas.iterator(); it.hasNext(); ) {
            Area area = it.next();
            if (area.id != id) continue;
            it.remove();
            count();
            return area;
        }
        return null;
    }

    /** Puts back what a save held. */
    void restore(List<Area> saved) {
        areas.clear();
        nextId = 1;
        for (Area area : saved) {
            if (isFull()) break;
            areas.add(area);
            nextId = Math.max(nextId, area.id + 1);
        }
        count();
    }

    private void count() {
        cutsSomewhere = false;
        keepsSomewhere = false;
        for (Area area : areas) {
            if (!onLand(area)) continue;
            cutsSomewhere |= area.kind == Kind.CUT;
            keepsSomewhere |= area.kind == Kind.KEEP_CLEAR;
        }
        version++;
        int clear = 1;
        for (Area area : areas) if (area.kind == Kind.KEEP_CLEAR) clear = clear * 31 + area.hashCode();
        clearVersion = clear;
    }
}
