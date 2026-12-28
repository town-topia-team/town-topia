package com.alex.test.village;

import com.alex.test.village.follow.PassBy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoublePredicate;

/**
 * The villagers walking at leisure right now, on a coarse grid, so that two who meet find each other without the game
 * searching for entities ({@link PassBy}, 2026-12-26). Whoever walks says so itself, every tick; whoever stopped saying
 * so is not there. Server thread only.
 */
final class Walkers {

    /** Wider than two look for each other. */
    private static final int CELL = 6;
    /** Not heard of for so many ticks: gone, or standing. */
    private static final int GONE = 2;
    /** Where they meet, somebody else this near, or two of them this near: a crowd. There they would only weave. */
    private static final double ONE_MORE = 1.3, TWO_MORE = 3.0;
    /** They pass within so many ticks, or something else came up. */
    static final int PASS_MOST = 50;

    /** One of them. */
    static final class One {
        private ServerLevel level;
        private long cell, tick;
        double x, y, z;
        /** Which way it goes, and how far its way is straight and plain from here; looked at now and then. */
        double dx, dz, straight;
        /** Whether it has the room to go so far to its right. */
        private final DoublePredicate room;
        /** Whom it is passing, how far to its own right for that, and until when at the most. */
        @Nullable One with;
        double shift;
        long until;

        One(DoublePredicate room) { this.room = room; }

        void part() {
            with = null;
            shift = 0.0;
        }
    }

    private static final Map<ServerLevel, Map<Long, List<One>>> GRIDS = new HashMap<>();

    private Walkers() {}

    /** It walks, and is here now. */
    static void here(ServerLevel level, One one, PathfinderMob npc) {
        long cell = cell(npc.getX(), npc.getZ());
        if (one.level != level || one.cell != cell || level.getGameTime() - one.tick > GONE) {
            // Only another square of the grid: whom it is passing stays.
            offGrid(one);
            one.level = level;
            one.cell = cell;
            GRIDS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(cell, c -> new ArrayList<>(4)).add(one);
        }
        one.tick = level.getGameTime();
        one.x = npc.getX();
        one.y = npc.getY();
        one.z = npc.getZ();
    }

    /** It walks no more, or has no time for anybody. */
    static void leave(One one) {
        one.part();
        offGrid(one);
    }

    private static void offGrid(One one) {
        if (one.level == null) return;
        Map<Long, List<One>> grid = GRIDS.get(one.level);
        List<One> there = grid == null ? null : grid.get(one.cell);
        if (there != null) {
            there.remove(one);
            if (there.isEmpty()) grid.remove(one.cell);
        }
        one.level = null;
    }

    /** The server stops: nothing of its worlds is kept. */
    static void clear() {
        GRIDS.clear();
    }

    /** Looks for somebody coming towards it, and if both have the room, agrees with them on how far each goes aside. */
    static void look(One me) {
        Map<Long, List<One>> grid = GRIDS.get(me.level);
        if (grid == null || me.with != null) return;
        long now = me.tick;
        List<One> near = new ArrayList<>();
        int cx = Math.floorDiv((int) Math.floor(me.x), CELL), cz = Math.floorDiv((int) Math.floor(me.z), CELL);
        for (int gx = cx - 1; gx <= cx + 1; gx++) for (int gz = cz - 1; gz <= cz + 1; gz++) {
            List<One> there = grid.get(key(gx, gz));
            if (there == null) continue;
            for (int i = there.size() - 1; i >= 0; i--) {
                One o = there.get(i);
                if (now - o.tick > GONE) {
                    // Stopped without a word (its walk was thrown away).
                    there.remove(i);
                    o.level = null;
                    o.part();
                } else if (o != me && Math.abs(o.y - me.y) < 0.6) {
                    near.add(o);
                }
            }
        }
        for (One o : near) {
            if (o.with != null) continue;
            double shift = PassBy.shift(me.x, me.z, me.dx, me.dz, o.x, o.z, o.dx, o.dz);
            if (shift == 0.0) continue;
            // They meet half way; both have to go straight on until then, and a little.
            double half = Math.hypot(o.x - me.x, o.z - me.z) / 2.0 + 0.5;
            if (me.straight < half || o.straight < half || crowd(me, o, near)) continue;
            if (!me.room.test(shift) || !o.room.test(shift)) continue;
            me.with = o;
            o.with = me;
            me.shift = o.shift = shift;
            me.until = o.until = now + PASS_MOST;
            return;
        }
    }

    /** Whether the two still have to do with each other. */
    static boolean passing(One me) {
        One o = me.with;
        if (o == null) return false;
        if (o.with == me && me.tick - o.tick <= GONE && me.tick < me.until
                && !PassBy.passed(me.x, me.z, me.dx, me.dz, o.x, o.z)) return true;
        me.part();
        return false;
    }

    private static boolean crowd(One me, One o, List<One> near) {
        double x = (me.x + o.x) / 2.0, z = (me.z + o.z) / 2.0;
        int others = 0;
        for (One other : near) {
            if (other == o) continue;
            double off = Math.hypot(other.x - x, other.z - z);
            if (off < ONE_MORE || off < TWO_MORE && ++others == 2) return true;
        }
        return false;
    }

    private static long cell(double x, double z) {
        return key(Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL));
    }

    private static long key(int x, int z) {
        return (long) x << 32 ^ z & 0xFFFFFFFFL;
    }
}
