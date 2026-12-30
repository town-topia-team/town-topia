package com.alex.test.village.golem.walk;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Keeps the {@link WideNet} of one map up to date: where a big golem fits, read from the map's floors and the blocks over them, a little each tick and
 * only while a big golem walks there. A chunk whose tiles changed is read again. The net itself is put together on a worker.
 *
 * <p>Doors, gates and trapdoors are walls here: through doors a golem goes by {@code GolemDoorCrossing}. Server thread only.
 */
public final class WideGround {

    /** Half the width and the height of an iron golem, and of a Colossus. */
    private static final double HALF = 0.7, HALF_BIG = 0.875, TALL = 2.7, TALL_BIG = 3.375;
    /** Room is measured up to this far over the head: for the steps down from there. */
    private static final double ROOM_OVER = 3;
    private static final long NANOS_A_TICK = 900_000;
    /** After the first this long between two nets, so that a builder at work does not keep the worker busy. */
    private static final int NET_EVERY = 40, LOOKS_EVERY = 20;
    private static final int HAZARD_DOWN = 3;
    private static final double EPS = 1.0e-3;

    private static final Map<NavGraph, WideGround[]> ALL = new WeakHashMap<>();

    private final java.lang.ref.WeakReference<NavGraph> of;
    private final double half, tall;
    private final Long2ObjectOpenHashMap<WidePatch> patches = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Long> readAt = new Long2ObjectOpenHashMap<>();
    /** Chunks still to be read, the nearest to a golem first. */
    private final List<Long> toRead = new ArrayList<>();
    private final LongOpenHashSet listed = new LongOpenHashSet();
    @Nullable private WideNet net;
    @Nullable private CompletableFuture<WideNet> joining;
    private boolean changed;
    private long netAt = Long.MIN_VALUE / 2, tickedAt = -1;
    private int lookAt;
    /** The chunks golems stand in, each since when last. */
    private final Long2ObjectOpenHashMap<Long> standing = new Long2ObjectOpenHashMap<>();
    private long nanos;

    // The chunk being read.
    private boolean reading;
    private long key;
    private long version;
    private WidePatch.Maker maker;
    @SuppressWarnings("unchecked") private final List<NavNode>[] columns = new List[17 * 17];

    private WideGround(NavGraph graph, boolean big) {
        of = new java.lang.ref.WeakReference<>(graph);
        half = big ? HALF_BIG : HALF;
        tall = big ? TALL_BIG : TALL;
    }

    /** The ground of that map for a golem so big. */
    public static WideGround of(NavGraph graph, double scale) {
        WideGround[] both = ALL.computeIfAbsent(graph, g -> new WideGround[2]);
        int big = scale > 1.01 ? 1 : 0;
        if (both[big] == null) both[big] = new WideGround(graph, big == 1);
        return both[big];
    }

    /** What is known now; null: nothing yet. */
    @Nullable public WideNet net() { return net; }
    /** Whether every chunk of the map has been read. */
    public boolean isWhole() { return net != null && toRead.isEmpty() && !reading && !changed && joining == null; }
    public double millis() { return nanos / 1.0e6; }

    /** Once a tick, whoever of the golems comes first: reads on, round {@code golem} first. */
    public void tick(ServerLevel level, BlockPos golem) {
        long now = level.getGameTime();
        NavGraph graph = of.get();
        standing.put(WidePatch.key(golem.getX() >> 4, golem.getZ() >> 4), (Long) now);
        if (tickedAt == now || graph == null) return;
        tickedAt = now;
        long began = System.nanoTime();
        if (joining != null && joining.isDone()) {
            CompletableFuture<WideNet> done = joining;
            joining = null;
            if (!done.isCompletedExceptionally()) net = done.getNow(null);
        }
        if (patches.isEmpty() && toRead.isEmpty() && !reading) listAll(graph);
        if (now % LOOKS_EVERY == 0) {
            standing.values().removeIf(at -> now - at > 2 * LOOKS_EVERY);
            lookForChanges(graph);
            toRead.sort(java.util.Comparator.comparingLong(k -> -far(k)));
        }
        do {
            if (!reading && !next(level, graph)) break;
            read(level, graph);
        } while (System.nanoTime() - began < NANOS_A_TICK);
        if (changed && joining == null && (net == null ? patches.size() >= 9 || toRead.isEmpty() : now - netAt >= NET_EVERY)) {
            changed = false;
            netAt = now;
            Long2ObjectOpenHashMap<WidePatch> known = new Long2ObjectOpenHashMap<>(patches);
            double height = tall;
            joining = CompletableFuture.supplyAsync(() -> new WideNet(known, height));
        }
        nanos += System.nanoTime() - began;
    }

    /** From the nearest golem. */
    private long far(long key) {
        long least = Long.MAX_VALUE;
        for (long one : standing.keySet()) {
            long dx = (key >> 32) - (one >> 32), dz = (int) key - (int) one;
            least = Math.min(least, dx * dx + dz * dz);
        }
        return least;
    }

    private void listAll(NavGraph graph) {
        for (int cx = graph.getBoundsMinX() >> 4; cx <= graph.getBoundsMaxX() >> 4; cx++)
            for (int cz = graph.getBoundsMinZ() >> 4; cz <= graph.getBoundsMaxZ() >> 4; cz++) list(WidePatch.key(cx, cz));
    }

    private void list(long key) {
        if (listed.add(key)) toRead.add(key);
    }

    /** The chunks round the golem, and in turn all the others. */
    private void lookForChanges(NavGraph graph) {
        for (long one : standing.keySet())
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) look(graph, WidePatch.key((int) (one >> 32) + dx, (int) one + dz));
        int wide = (graph.getBoundsMaxX() >> 4) - (graph.getBoundsMinX() >> 4) + 1, deep = (graph.getBoundsMaxZ() >> 4) - (graph.getBoundsMinZ() >> 4) + 1;
        for (int i = 0; i < 12; i++) {
            lookAt = (lookAt + 1) % (wide * deep);
            look(graph, WidePatch.key((graph.getBoundsMinX() >> 4) + lookAt % wide, (graph.getBoundsMinZ() >> 4) + lookAt / wide));
        }
    }

    private void look(NavGraph graph, long key) {
        Long at = readAt.get(key);
        if (at == null || graph.changedSince(at, new BlockPos((int) (key >> 32) * 16 + 8, (graph.getBoundsMinY() + graph.getBoundsMaxY()) / 2, (int) key * 16 + 8), 9,
                (graph.getBoundsMaxY() - graph.getBoundsMinY()) / 2 + 4)) if (isInside(graph, key)) list(key);
    }

    private static boolean isInside(NavGraph graph, long key) {
        int cx = (int) (key >> 32), cz = (int) key;
        return cx >= graph.getBoundsMinX() >> 4 && cx <= graph.getBoundsMaxX() >> 4 && cz >= graph.getBoundsMinZ() >> 4 && cz <= graph.getBoundsMaxZ() >> 4;
    }

    /** A golem got stuck there: read it again at once, whatever the map says. */
    void reread(BlockPos at) {
        // What stops it may stand over the edge of the next chunk.
        for (int cx = at.getX() - NEXT_TO_IT >> 4; cx <= at.getX() + NEXT_TO_IT >> 4; cx++) for (int cz = at.getZ() - NEXT_TO_IT >> 4; cz <= at.getZ() + NEXT_TO_IT >> 4; cz++) {
            long key = WidePatch.key(cx, cz);
                if (listed.add(key)) toRead.add(key);
                else if (toRead.remove(key)) toRead.add(key);
        }
    }

    private static final int NEXT_TO_IT = 3;

    // ---- reading ----------------------------------------------------------------------------------------------------

    private boolean next(ServerLevel level, NavGraph graph) {
        while (!toRead.isEmpty()) {
            long one = toRead.remove(toRead.size() - 1);
            listed.remove(one);
            int cx = (int) (one >> 32), cz = (int) one;
            // Never loads a chunk; it is looked at again in its turn.
            if (!isLoaded(level, cx, cz)) continue;
            key = one;
            version = graph.version();
            maker = new WidePatch.Maker();
            java.util.Arrays.fill(columns, null);
            int x0 = cx << 4, z0 = cz << 4;
            graph.forEachNodeInBox(new BlockPos(x0 + 8, 0, z0 + 8), 9, 4096, node -> {
                int x = node.x - x0, z = node.z - z0;
                if (x < 0 || z < 0 || x > 16 || z > 16 || !node.isRoutable() || node.climb || node.portal || node.openTrapdoor) return;
                int c = x * 17 + z;
                if (columns[c] == null) columns[c] = new ArrayList<>(2);
                columns[c].add(node);
            });
            reading = true;
            return true;
        }
        return false;
    }

    private static boolean isLoaded(ServerLevel level, int cx, int cz) {
        return level.hasChunk(cx, cz) && level.hasChunk(cx + 1, cz) && level.hasChunk(cx, cz + 1) && level.hasChunk(cx + 1, cz + 1);
    }

    /** One row of 16 columns. */
    private void read(ServerLevel level, NavGraph graph) {
        // Gone since it was begun: in its turn again.
        if (!isLoaded(level, (int) (key >> 32), (int) key)) {
            reading = false;
            return;
        }
        int x0 = (int) (key >> 32) << 4, z0 = (int) key << 4;
        for (int n = 0; n < 16; n++) {
            int x = maker.column() >> 4, z = maker.column() & 15;
            places(level, x0 + x, z0 + z, x, z);
            maker.nextColumn();
        }
        if (maker.column() < 256) return;
        reading = false;
        patches.put(key, maker.done());
        readAt.put(key, (Long) version);
        changed = true;
    }

    private final double[] floors = new double[48];

    private void places(ServerLevel level, int wx, int wz, int x, int z) {
        int n = 0;
        for (int c = 0; c < 4; c++) {
            List<NavNode> column = columns[(x + (c >> 1)) * 17 + z + (c & 1)];
            if (column == null) continue;
            for (NavNode node : column) {
                boolean known = false;
                for (int i = 0; i < n && !known; i++) known = Math.abs(floors[i] - node.standY) < 0.01;
                if (!known && n < floors.length) floors[n++] = node.standY;
            }
        }
        java.util.Arrays.sort(floors, 0, n);
        int kept = 0;
        for (int i = 0; i < n && kept < 60; i++) {
            double floor = floors[i], room = tall + ROOM_OVER;
            boolean edge = false;
            for (int c = 0; c < 4 && room >= tall - EPS; c++) {
                int dx = c >> 1, dz = c & 1;
                room = Math.min(room, room(level, wx + dx, wz + dz, dx == 1, dz == 1, floor));
                if (room < tall - EPS || hasFloor(columns[(x + dx) * 17 + z + dz], floor)) continue;
                edge = true;
                if (isDeadly(level, wx + dx, wz + dz, floor)) room = 0;
            }
            if (room < tall - EPS) continue;
            maker.add(floor, room, edge);
            kept++;
        }
    }

    private static boolean hasFloor(@Nullable List<NavNode> column, double floor) {
        if (column != null) for (NavNode node : column) if (node.standY <= floor + EPS && node.standY >= floor - 1 - EPS) return true;
        return false;
    }

    /** How much room there is over that height in the part of the block the body is in: its far or its near part. */
    private double room(ServerLevel level, int x, int z, boolean farX, boolean farZ, double floor) {
        double loX = farX ? 0 : 1 - half, hiX = farX ? half : 1, loZ = farZ ? 0 : 1 - half, hiZ = farZ ? half : 1, most = tall + ROOM_OVER;
        LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int from = (int) Math.floor(floor + EPS) - 1, to = (int) Math.floor(floor + most - EPS);
        for (int y = from; y <= to; y++) {
            BlockState state = chunk.getBlockState(pos.set(x, y, z));
            if (state.isAir()) continue;
            if (y > from && (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof TrapDoorBlock && !lies(state, y, floor))
                    || y > from && (state.getFluidState().is(FluidTags.LAVA) || NavGraph.isHazard(state) || hurtsOrHolds(state))) return Math.max(0, y - floor);
            VoxelShape shape = state.getCollisionShape(level, pos, CollisionContext.empty());
            if (shape.isEmpty()) continue;
            double least = Double.MAX_VALUE;
            for (AABB box : shape.toAabbs())
                if (y + box.maxY > floor + EPS && box.maxX > loX + EPS && box.minX < hiX - EPS && box.maxZ > loZ + EPS && box.minZ < hiZ - EPS)
                    least = Math.min(least, Math.max(0, y + box.minY - floor));
            if (least < Double.MAX_VALUE) return Math.min(least, most);
        }
        return most;
    }

    /** Nothing a body has to go round by the map of tiles, but this one would stand in it with one side. */
    private static boolean hurtsOrHolds(BlockState state) {
        return state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POWDER_SNOW);
    }

    /** A shut trapdoor that is the floor itself. */
    private static boolean lies(BlockState state, int y, double floor) {
        return !state.getValue(TrapDoorBlock.OPEN) && y < floor;
    }

    private static boolean isDeadly(ServerLevel level, int x, int z, double floor) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(floor + EPS), down = 0; down <= HAZARD_DOWN; y--, down++) {
            BlockState state = level.getBlockState(pos.set(x, y, z));
            if (state.getFluidState().is(FluidTags.LAVA) || NavGraph.isHazard(state)) return true;
            if (state.isFaceSturdy(level, pos, Direction.UP)) return false;
        }
        return false;
    }

    public static void forgetAll() { ALL.clear(); }
}
