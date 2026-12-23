package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.NavGraph;
import com.alex.test.village.TableTops;
import com.alex.test.village.VillageChairs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * Which two tavern guests sit or stand so they can toast each other, and which cheers clip each plays
 * (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md, R4). Only exact places count: the clips
 * are made for chairs one block apart facing the same way, chairs facing each other in one line, or two
 * neighbouring tiles with both guests on the tile middle. Anything else is never paired, so no near misses.
 */
public final class TavernTables {

    /** Chairs facing each other may be this many blocks apart (1 = touching, a table usually stands between). */
    public static final int ACROSS_MAX_BLOCKS = 3;
    /** A standing guest counts as on its tile within this much of the middle (blocks). */
    static final double TILE_MIDDLE_SLACK = 0.2;

    private TavernTables() {}

    // ---- R6: bar counters -------------------------------------------------------------------------------

    /** A tile a standing guest may lean from: the counter is on its left as it faces {@code facing}. */
    public record CounterSpot(BlockPos tile, Direction counter, float yaw) {}

    private record Counters(long at, List<CounterSpot> spots) {}
    /** Per tavern (item frame id): its counter spots, worked out again every {@link TavernLifeBalance#COUNTER_REFRESH_TICKS}. */
    private static final Map<UUID, Counters> COUNTERS = new HashMap<>();

    /**
     * A bar counter: a block whose top is one block over the floor beside it, flat and full (a full block, a top slab,
     * an upside-down stair, a barrel), or a fence with a carpet or pressure plate on it; nothing standing on it, not even
     * a torch or a flower (a carpet or plate is fine). Not a chair. Its own walls never count: a wall has more wall above it.
     * A table too; as a bar to lean on, {@link #spotAt} leaves out the note blocks and jukeboxes.
     */
    static boolean isCounter(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.isAir() || s.getBlock() instanceof WoodenChairBlock) return false;
        VoxelShape shape = s.getShape(level, pos);
        if (shape.isEmpty()) return false;
        double top = shape.max(Direction.Axis.Y);
        if (top < 0.9 || top > 1.01) return false;
        BlockPos up = pos.above();
        BlockState above = level.getBlockState(up);
        boolean cover = above.getBlock() instanceof CarpetBlock || above.getBlock() instanceof BasePressurePlateBlock;
        if (!Block.isFaceFull(shape, Direction.UP) && !(s.getBlock() instanceof FenceBlock && cover)) return false;
        return cover || above.getShape(level, up).isEmpty();
    }

    /** The tavern's floor tiles with a counter beside them (one spot per tile: the first side found). */
    static List<CounterSpot> counterSpots(ServerLevel level, Building tavern) {
        long now = level.getGameTime();
        Counters c = COUNTERS.get(tavern.getItemFrameId());
        if (c != null && now - c.at() < TavernLifeBalance.COUNTER_REFRESH_TICKS && now >= c.at()) return c.spots();
        List<CounterSpot> spots = new ArrayList<>();
        for (BlockPos t : tavern.getNavMeshBlocks()) {
            CounterSpot s = spotAt(level, t);
            if (s != null) spots.add(s);
        }
        COUNTERS.put(tavern.getItemFrameId(), new Counters(now, spots));
        return spots;
    }

    /**
     * The counter spot at this tile, or null. The guest faces along the counter, the counter on its left. A note block or
     * jukebox is the stage, not a bar (12-21): nobody leans on it, and the band may stand beside it.
     */
    @Nullable
    static CounterSpot spotAt(ServerLevel level, BlockPos tile) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos at = tile.relative(d);
            if (TavernBuilding.isInstrument(level.getBlockState(at)) || !isCounter(level, at)) continue;
            Direction facing = d.getClockWise();   // its left (facing turned anticlockwise) is the counter
            return new CounterSpot(tile, d, facing.toYRot());
        }
        return null;
    }

    /** How a pair toasts: the clip for each, and whether they stand (they then turn to face each other first). */
    public record Match(VillagerAnimationState forA, VillagerAnimationState forB, boolean standing, float yawA, float yawB) {}

    /** The pair's cheers, or null when they are not placed exactly for one. */
    @Nullable
    public static Match match(ServerLevel level, NpcEntity a, NpcEntity b) {
        if (a.isChairSeated() && b.isChairSeated()) return seated(level, a.seatedChairPos(), b.seatedChairPos());
        if (!a.isChairSeated() && !b.isChairSeated()) return standing(a, b);
        return null;
    }

    @Nullable
    private static Match seated(ServerLevel level, @Nullable BlockPos ca, @Nullable BlockPos cb) {
        if (ca == null || cb == null || ca.getY() != cb.getY()) return null;
        Direction fa = facing(level, ca), fb = facing(level, cb);
        if (fa == null || fb == null) return null;
        if (fa == fb) {
            // side by side: the villager faces its chair's front, so its left is the front turned anticlockwise
            if (cb.equals(ca.relative(fa.getCounterClockWise())))
                return new Match(VillagerAnimationState.TAVERN_CHEERS_LEFT, VillagerAnimationState.TAVERN_CHEERS_RIGHT, false, 0, 0);
            if (cb.equals(ca.relative(fa.getClockWise())))
                return new Match(VillagerAnimationState.TAVERN_CHEERS_RIGHT, VillagerAnimationState.TAVERN_CHEERS_LEFT, false, 0, 0);
            return null;
        }
        if (fb != fa.getOpposite()) return null;
        for (int k = 1; k <= ACROSS_MAX_BLOCKS; k++) {
            BlockPos at = ca.relative(fa, k);
            if (cb.equals(at))
                return new Match(VillagerAnimationState.TAVERN_CHEERS_ACROSS, VillagerAnimationState.TAVERN_CHEERS_ACROSS, false, 0, 0);
            // a wall between them (one chair inside, one outside): they cannot see each other
            if (level.getBlockState(at.above()).isCollisionShapeFullBlock(level, at.above())) return null;
        }
        return null;
    }

    /** Standing guests from {@code open} floor tiles, with tonight's swing: within the min and max, never above the tiles. */
    static int standingPlaces(int open, int swing) {
        int places = open / TavernLifeBalance.STAND_TILES_PER_GUEST + swing;
        places = Math.max(TavernLifeBalance.STAND_MIN, Math.min(TavernLifeBalance.STAND_MAX, places));
        return Math.min(places, open);
    }

    /** What a tavern offers its guests, for the message when it registers (12-21). */
    public record Offer(int chairs, int barSpots, int standing, int guestBeds) {}

    /**
     * Counts what the tavern offers, the way its evenings count it: its chairs, the bar spots (a counter beside floor, not
     * on a table), standing room on an ordinary night (no night's swing; nothing cached, so tonight is not changed), and
     * its guest beds.
     */
    public static Offer offer(ServerLevel level, NavGraph graph, com.alex.test.village.building.TavernBuilding tavern) {
        List<VillageChairs.Chair> chairs = SocializeActivity.chairsInside(level, graph, tavern);
        int bar = barTiles(level, graph, tavern).size();
        int standing = tavern.getNavMeshBlocks().isEmpty() ? 0 : standingPlaces(openFloor(level, graph, tavern, chairs), 0);
        return new Offer(chairs.size(), bar, standing, tavern.guestBeds(level).size());
    }

    /**
     * The bar as the player means it, for the registration message and the Tavern window: floor tiles beside a counter, not
     * on a table. The note block or jukebox itself has a flat top too, so it alone is not called a bar (12-21).
     */
    static List<BlockPos> barTiles(ServerLevel level, @Nullable NavGraph graph, Building tavern) {
        List<BlockPos> bar = new ArrayList<>();
        for (BlockPos t : tavern.getNavMeshBlocks()) {
            if (TableTops.isTop(level, graph, t)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos at = t.relative(d);
                if (TavernBuilding.isInstrument(level.getBlockState(at)) || !isCounter(level, at)) continue;
                bar.add(t);
                break;
            }
        }
        return bar;
    }

    /** Server stopping: nothing of this world is kept for the next one. */
    static void clear() {
        COUNTERS.clear();
        STANDING.clear();
    }

    // ---- Standing guests plan R2: room to stand ---------------------------------------------------------

    /** Tonight's standing room per tavern (item frame id), worked out once a night: {day, places, open tiles}. */
    private static final Map<UUID, long[]> STANDING = new HashMap<>();

    /** A tile at the tavern's door: the door's own tile and the 8 round it, a block up or down. Kept free for coming and going. */
    static boolean byDoor(Building tavern, BlockPos tile) {
        BlockPos door = tavern.getDoorPos();
        return Math.abs(tile.getX() - door.getX()) <= 1 && Math.abs(tile.getZ() - door.getZ()) <= 1
                && Math.abs(tile.getY() - door.getY()) <= 1;
    }

    /**
     * Band spots plan R1 (12-21): a tile no bard plays from: by the door, at the bar, or on a seat (a stair set into the
     * floor). Table tops are the band's own check (a stage can be one).
     */
    public static boolean keptFromBand(ServerLevel level, Building tavern, BlockPos tile) {
        return byDoor(tavern, tile) || spotAt(level, tile) != null || TableTops.isSeat(level.getBlockState(tile.below()));
    }

    /** The tavern's open floor: its tiles less the ones by the door, the ones in front of its chairs and table tops. */
    static int openFloor(ServerLevel level, @Nullable NavGraph graph, Building tavern, Collection<VillageChairs.Chair> chairs) {
        return openTiles(level, graph, tavern, chairs).size();
    }

    /** The tiles {@link #openFloor} counts (the Tavern window shows them). */
    static List<BlockPos> openTiles(ServerLevel level, @Nullable NavGraph graph, Building tavern, Collection<VillageChairs.Chair> chairs) {
        java.util.Set<BlockPos> approaches = new java.util.HashSet<>();
        for (VillageChairs.Chair c : chairs) approaches.add(c.approach());
        List<BlockPos> open = new ArrayList<>();
        for (BlockPos t : tavern.getNavMeshBlocks()) {
            if (byDoor(tavern, t) || approaches.contains(t) || TableTops.isTop(level, graph, t)) continue;
            open.add(t);
        }
        return open;
    }

    /**
     * {places, open tiles} tonight: one place per {@link TavernLifeBalance#STAND_TILES_PER_GUEST} open tiles plus
     * {@code swing}, within {@link TavernLifeBalance#STAND_MIN}..{@link TavernLifeBalance#STAND_MAX} and never more than the
     * open tiles. Worked out once a night; {@code chairs} (the tavern's own) is only asked then. A tavern whose floor is not
     * mapped yet gets nothing and is asked again next time.
     */
    static int[] standingRoom(ServerLevel level, @Nullable NavGraph graph, Building tavern, long day,
                              java.util.function.Supplier<? extends Collection<VillageChairs.Chair>> chairs, int swing) {
        long[] c = STANDING.get(tavern.getItemFrameId());
        if (c == null || c[0] != day) {
            if (tavern.getNavMeshBlocks().isEmpty()) return new int[]{0, 0};
            int open = openFloor(level, graph, tavern, chairs.get());
            c = new long[]{day, standingPlaces(open, swing), open};
            STANDING.put(tavern.getItemFrameId(), c);
        }
        return new int[]{(int) c[1], (int) c[2]};
    }

    /**
     * What the tavern's own chairs and tables are placed for, whoever sits there now. {@code toastChairs}: chairs with a
     * partner to toast; {@code wrestleTables}: the block between two arm wrestlers; {@code diceBlocks}: the blocks of the
     * {@code diceTables} tables.
     */
    record Spots(List<BlockPos> chairs, int atTable, int sideBySide, int across, java.util.Set<BlockPos> toastChairs,
                 int wrestle, java.util.Set<BlockPos> wrestleTables, int diceTables, java.util.Set<BlockPos> diceBlocks) {}

    /** Chairs are looked for on and beside the tavern's floor tiles, a block up and down too. */
    static Spots spots(ServerLevel level, Building tavern) {
        java.util.Set<BlockPos> found = new java.util.LinkedHashSet<>();
        for (BlockPos t : tavern.getNavMeshBlocks()) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos c = t.offset(0, dy, 0);
                if (facing(level, c) != null) found.add(c.immutable());
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos n = c.relative(d);
                    if (facing(level, n) != null) found.add(n.immutable());
                }
            }
        }
        List<BlockPos> chairs = new ArrayList<>(found);
        Map<BlockPos, Integer> perTable = new HashMap<>();
        for (BlockPos c : chairs) {
            BlockPos front = c.relative(facing(level, c));
            if (isCounter(level, front)) perTable.merge(front.immutable(), 1, Integer::sum);
        }
        int atTable = perTable.values().stream().mapToInt(Integer::intValue).sum(), side = 0, across = 0, wrestle = 0;
        java.util.Set<BlockPos> toastChairs = new java.util.HashSet<>(), wrestleTables = new java.util.HashSet<>(), diceBlocks = new java.util.HashSet<>();
        for (int i = 0; i < chairs.size(); i++) {
            for (int j = i + 1; j < chairs.size(); j++) {
                BlockPos a = chairs.get(i), b = chairs.get(j);
                Match m = seated(level, a, b);
                if (m == null) continue;
                if (m.forA() == VillagerAnimationState.TAVERN_CHEERS_ACROSS) across++; else side++;
                toastChairs.add(a);
                toastChairs.add(b);
                Direction fa = facing(level, a);
                if (b.equals(a.relative(fa, 2)) && isCounter(level, a.relative(fa))) {
                    wrestle++;
                    wrestleTables.add(a.relative(fa));
                }
            }
        }
        // dice: a table block with its chairs, or it and a table beside it (1 x 2), with 2 or more chairs
        java.util.Set<String> diceTables = new java.util.HashSet<>();
        for (Map.Entry<BlockPos, Integer> e : perTable.entrySet()) {
            BlockPos t = e.getKey(), with = t;
            int best = e.getValue();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = t.relative(d);
                if (!isCounter(level, n)) continue;
                int both = e.getValue() + perTable.getOrDefault(n, 0);
                if (both > best) { best = both; with = n; }
            }
            if (best >= 2) {
                diceTables.add(t.asLong() < with.asLong() ? t.asLong() + ":" + with.asLong() : with.asLong() + ":" + t.asLong());
                diceBlocks.add(t);
                diceBlocks.add(with);
            }
        }
        return new Spots(chairs, atTable, side, across, toastChairs, wrestle, wrestleTables, diceTables.size(), diceBlocks);
    }

    /** 12-21 plan R1: {@link #spots} in words, for /vtest tavern info. */
    static List<String> layout(ServerLevel level, Building tavern) {
        Spots s = spots(level, tavern);
        List<BlockPos> chairs = s.chairs();
        int atTable = s.atTable(), side = s.sideBySide(), across = s.across(), wrestle = s.wrestle();
        int counters = counterSpots(level, tavern).size();
        return List.of(
                "Layout: " + chairs.size() + " chairs, " + atTable + " facing a bare table block; " + counters + " tiles to lean on the bar from"
                        + (counters == 0 ? " (none: a full block, or fence + carpet, beside the floor with nothing on top)" : ""),
                "Toast spots: " + side + " chair pairs side by side, " + across + " facing each other"
                        + (side + across == 0 ? " (none: chairs next to each other facing the same way, or facing each other up to 3 blocks apart)" : ""),
                "Arm wrestling spots: " + wrestle + (wrestle == 0 ? " (none: two chairs facing each other with exactly one bare table block between)" : ""),
                "Dice tables: " + s.diceTables() + (s.diceTables() == 0 ? " (none: a bare table block, or two side by side, with 2+ chairs facing it)" : ""));
    }

    /**
     * R7 arm wrestling: both seated on chairs facing each other with exactly one block between them, and that block a
     * table: a flat full-height top with nothing on it ({@link #isCounter}). The clips are made for exactly this
     * (the elbows on that top, the hands meeting over its middle); anything else is never picked.
     */
    public static boolean acrossTable(ServerLevel level, NpcEntity a, NpcEntity b) {
        if (!a.isChairSeated() || !b.isChairSeated()) return false;
        BlockPos ca = a.seatedChairPos(), cb = b.seatedChairPos();
        if (ca == null || cb == null || ca.getY() != cb.getY()) return false;
        Direction fa = facing(level, ca), fb = facing(level, cb);
        if (fa == null || fb != fa.getOpposite() || !cb.equals(ca.relative(fa, 2))) return false;
        return isCounter(level, ca.relative(fa));
    }

    /**
     * R8 dice: the seated guests among {@code among} round the same table as {@code seed} (itself included), clockwise, at most
     * {@link TavernLifeBalance#DICE_PLAYERS_MAX}. One table is the block in front of their chairs, flat, full height and bare
     * ({@link #isCounter}: the die lands exactly on that top), or that block and one like it beside it (a 1 x 2 table).
     * Empty when the seed sits at no such table.
     */
    static List<NpcEntity> roundTable(ServerLevel level, NpcEntity seed, Collection<NpcEntity> among) {
        BlockPos table = tableOf(level, seed);
        if (table == null) return List.of();
        List<NpcEntity> best = at(level, among, table, table);
        BlockPos second = table;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos beside = table.relative(d);
            if (!isCounter(level, beside)) continue;
            List<NpcEntity> both = at(level, among, table, beside);
            if (both.size() > best.size()) { best = both; second = beside; }
        }
        double cx = (table.getX() + second.getX()) / 2.0 + 0.5, cz = (table.getZ() + second.getZ()) / 2.0 + 0.5;
        best.sort(Comparator.comparingDouble(n -> Math.atan2(n.getZ() - cz, n.getX() - cx)));
        while (best.size() > TavernLifeBalance.DICE_PLAYERS_MAX) best.remove(best.get(0) == seed ? 1 : 0);
        return best;
    }

    private static List<NpcEntity> at(ServerLevel level, Collection<NpcEntity> among, BlockPos a, BlockPos b) {
        List<NpcEntity> out = new ArrayList<>();
        for (NpcEntity n : among) {
            BlockPos t = tableOf(level, n);
            if (a.equals(t) || b.equals(t)) out.add(n);
        }
        return out;
    }

    /** The bare full-height block right in front of its chair, or null. */
    @Nullable
    private static BlockPos tableOf(ServerLevel level, NpcEntity npc) {
        BlockPos chair = npc.isChairSeated() ? npc.seatedChairPos() : null;
        Direction front = chair == null ? null : facing(level, chair);
        return front != null && isCounter(level, chair.relative(front)) ? chair.relative(front) : null;
    }

    @Nullable
    private static Match standing(NpcEntity a, NpcEntity b) {
        BlockPos ta = a.blockPosition(), tb = b.blockPosition();
        if (ta.getY() != tb.getY() || !onMiddle(a) || !onMiddle(b)) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (tb.equals(ta.relative(d)))
                return new Match(VillagerAnimationState.TAVERN_CHEERS_STAND, VillagerAnimationState.TAVERN_CHEERS_STAND, true,
                        d.toYRot(), d.getOpposite().toYRot());
        }
        return null;
    }

    private static boolean onMiddle(NpcEntity npc) {
        BlockPos t = npc.blockPosition();
        return Math.abs(npc.getX() - (t.getX() + 0.5)) <= TILE_MIDDLE_SLACK && Math.abs(npc.getZ() - (t.getZ() + 0.5)) <= TILE_MIDDLE_SLACK;
    }

    @Nullable
    private static Direction facing(ServerLevel level, BlockPos chair) {
        BlockState state = level.getBlockState(chair);
        return state.getBlock() instanceof WoodenChairBlock ? state.getValue(WoodenChairBlock.FACING) : null;
    }
}
