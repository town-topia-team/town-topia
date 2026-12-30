package com.alex.test.village.walk;

import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Small maps of the ground outside a village's own (golem walking, round 8; since 12-30 for every body of ours): five by five chunks round whoever asks, made a slice
 * a tick, shared by all there, made anew once a minute while used and forgotten a minute after the last one asked. They lie across the border too, so a body finds
 * its way both out and in. Only over loaded chunks. Ticked by the server ({@link WalkEvents}). Server thread only.
 */
public final class FieldMap {

    private static final int CHUNKS = 2, STEPS = 64;
    /** This far from its edge a golem needs another one. */
    private static final int EDGE = 14;
    private static final int SAME_GROUND = 6, BESIDE = 2, ASHORE = 14, KEPT = 1200, FRESH = 1200, AGAIN = 40, MOST = 8;
    private static final long NANOS_A_TICK = 1_500_000;

    private static final Map<ServerLevel, List<FieldMap>> ALL = new WeakHashMap<>();
    private static final Map<ServerLevel, Long> TICKED = new WeakHashMap<>();
    private static long nanos;

    private final int chunks;
    private int minX, maxX, minZ, maxZ;
    @Nullable private NavGraph graph;
    @Nullable private NavGraph.BuildTask making;
    private BlockPos origin;
    /** Where the golem stood it was begun for. */
    private BlockPos begunFor;
    private long madeAt, askedAt, triesAt;
    private boolean begunDry;

    private FieldMap(BlockPos golem, int chunks) {
        this.chunks = chunks;
        begunFor = golem;
        setOrigin(golem);
    }

    /** The map is made of the chunks round this one. */
    private void setOrigin(BlockPos golem) {
        origin = golem;
        minX = (golem.getX() >> 4) - chunks << 4;
        maxX = ((golem.getX() >> 4) + chunks + 1 << 4) - 1;
        minZ = (golem.getZ() >> 4) - chunks << 4;
        maxZ = ((golem.getZ() >> 4) + chunks + 1 << 4) - 1;
    }

    private boolean isWellInside(BlockPos at) {
        int edge = chunks == CHUNKS ? EDGE : EDGE / 2;
        return at.getX() >= minX + edge && at.getX() <= maxX - edge && at.getZ() >= minZ + edge && at.getZ() <= maxZ - edge;
    }

    /** The map round there; null: it is still being made, or the ground is not loaded. */
    @Nullable
    public static NavGraph round(ServerLevel level, BlockPos golem) {
        long now = level.getGameTime();
        List<FieldMap> maps = ALL.computeIfAbsent(level, l -> new ArrayList<>());
        FieldMap found = null;
        // A swimmer bobs right out of the water: what is under it counts as well.
        int near = level.getFluidState(golem).isEmpty() && level.getFluidState(golem.below()).isEmpty() ? BESIDE : ASHORE;
        // A map holds only the ground that joins where it was begun: one from over the river does not know this side.
        for (FieldMap one : maps) if (one.isWellInside(golem) && (found == null || found.graph == null)
                && (one.graph == null ? one.begunFor.closerThan(golem, SAME_GROUND) : one.graph.nearestRoutable(golem, near, near) != null)) found = one;
        // One was made from right here and has nothing here: there is nothing (in the middle of a lake). One begun in the water may be of the other bank, though.
        if (found == null) for (FieldMap one : maps) if (one.isWellInside(golem) && one.begunFor.closerThan(golem, SAME_GROUND) && (one.begunDry || near == ASHORE)) found = one;
        if (found != null) {
            found.askedAt = now;
            if (found.graph == null && found.making == null) {
                found.setOrigin(golem.immutable());
                found.begunFor = found.origin;
                found.begunDry = near == BESIDE;
            }
            return found.graph;
        }
        int chunks = isLoaded(level, golem, CHUNKS + 1) ? CHUNKS : isLoaded(level, golem, 2) ? 1 : 0;
        if (chunks == 0) return null;
        if (maps.size() >= MOST) {
            // The one nobody has asked for the longest makes room.
            FieldMap oldest = maps.stream().min(java.util.Comparator.comparingLong(one -> one.askedAt)).orElseThrow();
            if (now - oldest.askedAt < AGAIN) return null;
            maps.remove(oldest);
        }
        found = new FieldMap(golem.immutable(), chunks);
        found.askedAt = found.triesAt = now;
        found.begunDry = near == BESIDE;
        maps.add(found);
        return null;
    }

    private static boolean isLoaded(ServerLevel level, BlockPos at, int chunks) {
        for (int x = -chunks; x <= chunks; x++) for (int z = -chunks; z <= chunks; z++) if (!level.hasChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z)) return false;
        return true;
    }

    /** Somebody found no way on it: perhaps the ground has changed. */
    public static void doubt(ServerLevel level, NavGraph graph) {
        List<FieldMap> maps = ALL.get(level);
        if (maps != null) for (FieldMap one : maps) if (one.graph == graph) one.madeAt = Math.min(one.madeAt, level.getGameTime() - FRESH + 100);
    }

    /** Once a tick. */
    static void tick(ServerLevel level) {
        long now = level.getGameTime();
        List<FieldMap> maps = ALL.get(level);
        if (maps == null || maps.isEmpty()) return;
        Long last = TICKED.put(level, now);
        if (last != null && last == now) return;
        long began = System.nanoTime();
        for (Iterator<FieldMap> all = maps.iterator(); all.hasNext(); ) {
            FieldMap one = all.next();
            if (now - one.askedAt > KEPT || isKnownBy(maps, one)) all.remove();
            else if (System.nanoTime() - began < NANOS_A_TICK) one.make(level, now, began);
        }
        nanos += System.nanoTime() - began;
    }

    /** Many golems went out together, each asked for one: another has been made meanwhile that knows its ground. */
    private static boolean isKnownBy(List<FieldMap> maps, FieldMap one) {
        if (one.graph != null || one.making != null) return false;
        for (FieldMap other : maps) if (other.graph != null && other.isWellInside(one.begunFor) && other.graph.nearestRoutable(one.begunFor, BESIDE, BESIDE) != null) return true;
        return false;
    }

    private void make(ServerLevel level, long now, long began) {
        if (making == null) {
            boolean due = graph == null ? now >= triesAt : now - madeAt > FRESH && now - askedAt < AGAIN;
            if (!due || !isLoaded(level, origin, chunks + 1)) return;
            BlockPos seed = firmGround(level);
            if (!seed.equals(origin)) setOrigin(seed);
            making = NavGraph.startBuild(level, seed, chunks, 0);
        }
        // A golem on the move may leave chunks behind that unload: it is begun again.
        if (!isLoaded(level, origin, chunks + 1)) {
            making = null;
            return;
        }
        NavGraph done = null;
        while (done == null && System.nanoTime() - began < NANOS_A_TICK) done = making.advance(level, STEPS);
        if (done == null) return;
        making = null;
        madeAt = now;
        if (done.nearestRoutable(origin, 6, 6) == null) triesAt = now + AGAIN;
        else graph = done;
    }

    /** The map grows from here: the golem's own floor, or the nearest dry one of that chunk when it swims, stands on leaves or on magma (no map grows from there). */
    private BlockPos firmGround(ServerLevel level) {
        if (isFirm(level, origin)) return origin;
        BlockPos best = origin;
        double least = Double.MAX_VALUE;
        int x0 = origin.getX() >> 4 << 4, z0 = origin.getZ() >> 4 << 4, beside = chunks == CHUNKS ? 16 : 0;
        for (int x = x0 - beside; x < x0 + 16 + beside; x++) for (int z = z0 - beside; z < z0 + 16 + beside; z++) {
            BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            // Its own chunk first: the map lies round that one.
            double far = top.distSqr(origin) + (x >> 4 == origin.getX() >> 4 && z >> 4 == origin.getZ() >> 4 ? 0 : 10_000);
            if (far >= least || !isFirm(level, top)) continue;
            least = far;
            best = top;
        }
        return best;
    }

    static boolean isFirm(net.minecraft.world.level.Level level, BlockPos feet) {
        return level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP) && !NavGraph.isHazard(level.getBlockState(feet.below())) && !NavGraph.isHazard(level.getBlockState(feet))
                && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.below()).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }

    public static int count(ServerLevel level) {
        List<FieldMap> maps = ALL.get(level);
        return maps == null ? 0 : maps.size();
    }

    public static double millis() { return nanos / 1.0e6; }

    public static void forgetAll() {
        ALL.clear();
        TICKED.clear();
        nanos = 0;
    }
}
