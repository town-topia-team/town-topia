package com.alex.test.village.brain;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.TableTops;
import com.alex.test.village.building.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a house has for its villagers' evening ({@link HomeMoments}): bookshelves, fires to warm the hands at, windows
 * to look out of, each fire and window with the floor tile to stand on.
 *
 * <p>Looked up at most once per house per day, the first time one of its villagers asks in the evening, and kept: the
 * list is thrown away when the day changes or the building is removed ({@link #forget}). So a campfire put down or a
 * window cut during an evening counts from the next day on. What the list holds is checked again where it is used
 * ({@link #burns}, {@link #isWindow}, {@link #isBooks}, {@link #standable}): a fire that went out, a pane that was
 * broken or a tile that got a block on it is skipped at once, and a furnace that was lit later counts.
 *
 * <p>The look is one pass over the house's floor tiles, at most {@link #MAX_TILES} of them: for each tile its four
 * straight neighbours at feet height, head height and one above, so 12 blocks a tile and at most
 * {@value #MAX_TILES} x 12 = 4,800 block reads for the biggest house (a 5 x 5 room: 300). Blocks in chunks that are
 * not loaded read as nothing; no chunk is ever loaded for this.
 */
public final class HomeThings {

    /** A tile to stand on and the block it is for; the villager on {@code tile} looks straight at {@code thing}. */
    public record Spot(BlockPos tile, BlockPos thing) {}

    /** Floor tiles looked at in one house; a house with more is looked through that far. */
    public static final int MAX_TILES = 400;
    /** Places kept per kind, and bookshelves kept. */
    private static final int MAX_SPOTS = 24, MAX_SHELVES = 8;

    private static final Map<UUID, HomeThings> KNOWN = new HashMap<>();

    private final long day;
    private final WeakReference<ServerLevel> level;
    private final List<BlockPos> shelves;
    private final List<Spot> fires;
    private final List<Spot> windows;

    private HomeThings(long day, ServerLevel level, List<BlockPos> shelves, List<Spot> fires, List<Spot> windows) {
        this.day = day;
        this.level = new WeakReference<>(level);
        this.shelves = List.copyOf(shelves);
        this.fires = List.copyOf(fires);
        this.windows = List.copyOf(windows);
    }

    /** What {@code house} has today. Never null; a house whose floor is not known yet has nothing and is looked at again. */
    public static HomeThings of(ServerLevel level, @Nullable NavGraph graph, Building house) {
        long day = EveningSchedule.dayIndex(level.getDayTime());
        UUID id = house.getItemFrameId();
        HomeThings known = KNOWN.get(id);
        if (known != null && known.day == day && known.level.get() == level) return known;
        HomeThings found = look(level, graph, house, day);
        if (graph == null || house.getNavMeshBlocks().isEmpty()) return found;
        if (KNOWN.size() > 256) KNOWN.values().removeIf(things -> things.day != day || things.level.get() == null);
        KNOWN.put(id, found);
        return found;
    }

    /** The building is gone (or changed hands): its list with it. */
    public static void forget(UUID houseId) {
        KNOWN.remove(houseId);
    }

    /** Every house's list (the server stops, a test wants a fresh look). */
    public static void forgetAll() {
        KNOWN.clear();
    }

    /** Bookshelves seen in the house; check each with {@link #isBooks}. */
    public List<BlockPos> shelves() { return shelves; }

    /** Tiles beside a campfire or in front of a furnace, lit or not when looked at; check each with {@link #burns}. */
    public List<Spot> fires() { return fires; }

    /** Tiles right inside a window; check each with {@link #isWindow}. */
    public List<Spot> windows() { return windows; }

    /** Whether one of the bookshelves seen is still there. */
    public boolean hasBooks(ServerLevel level) {
        for (BlockPos shelf : shelves) if (isBooks(level, shelf)) return true;
        return false;
    }

    // -------------------------------------------------------------------------
    // What counts
    // -------------------------------------------------------------------------

    /** A bookshelf, or a chiseled bookshelf with at least one book in it. */
    public static boolean isBooks(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && isBooks(level.getBlockState(pos));
    }

    private static boolean isBooks(BlockState state) {
        if (state.is(Blocks.BOOKSHELF)) return true;
        if (!state.is(Blocks.CHISELED_BOOKSHELF)) return false;
        for (BooleanProperty slot : ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES) if (state.getValue(slot)) return true;
        return false;
    }

    /** A campfire or soul campfire (not the travellers' own), or a furnace, smoker or blast furnace: lit or not. */
    private static boolean isHearth(BlockState state) {
        return state.is(net.minecraft.tags.BlockTags.CAMPFIRES)
                && !(state.getBlock() instanceof com.alex.test.block.TravelerCampfireBlock)
                || state.getBlock() instanceof AbstractFurnaceBlock;
    }

    /** Whether {@code pos} is a fire to warm the hands at right now: a lit campfire, or a lit furnace, smoker or blast furnace. */
    public static boolean burns(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof AbstractFurnaceBlock) return state.getValue(AbstractFurnaceBlock.LIT);
        return VillageCampfires.isLit(level, pos);
    }

    /** Glass or a glass pane, of any colour. */
    public static boolean isWindow(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && isGlass(level.getBlockState(pos));
    }

    private static boolean isGlass(BlockState state) {
        return state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES);
    }

    /**
     * Whether a villager can stand on the house's floor tile {@code tile} (feet position) for a while: a plain floor
     * tile of the walking map (no ladder, no doorway to another map, nothing villagers keep off), nothing that hurts
     * in it or under it, no table top, and not the doorway or the tile just inside it (others come and go there).
     */
    public static boolean standable(ServerLevel level, @Nullable NavGraph graph, Building house, BlockPos tile) {
        if (graph == null || !house.getNavMeshBlocks().contains(tile) || !level.isLoaded(tile)) return false;
        NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        if (node == null || node.climb || node.portal || !node.isRoutable()) return false;
        if (NavGraph.isHazard(level.getBlockState(tile)) || NavGraph.isHazard(level.getBlockState(tile.below()))) return false;
        BlockPos door = house.getDoorPos();
        if (door != null) {
            if (sameColumn(tile, door)) return false;
            Direction in = house.getInteriorDirection();
            if (in != null && sameColumn(tile, door.relative(in))) return false;
        }
        return !TableTops.isTop(level, graph, tile);
    }

    private static boolean sameColumn(BlockPos tile, BlockPos other) {
        return tile.getX() == other.getX() && tile.getZ() == other.getZ() && Math.abs(tile.getY() - other.getY()) <= 1;
    }

    // -------------------------------------------------------------------------
    // The look
    // -------------------------------------------------------------------------

    private static HomeThings look(ServerLevel level, @Nullable NavGraph graph, Building house, long day) {
        Set<BlockPos> floor = house.getNavMeshBlocks();
        List<BlockPos> shelves = new ArrayList<>();
        List<Spot> fires = new ArrayList<>(), sides = new ArrayList<>(), windows = new ArrayList<>();
        Set<BlockPos> shelfSeen = new HashSet<>(), fronted = new HashSet<>();
        if (graph == null) return new HomeThings(day, level, shelves, fires, windows);
        HomeMoments.Floor isFloor = (x, y, z) -> floor.contains(new BlockPos(x, y, z));
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int tiles = 0;
        for (BlockPos tile : floor) {
            if (++tiles > MAX_TILES) break;
            if (!level.isLoaded(tile)) continue;
            // Asked only when a fire or a window turns up beside this tile: 0 not asked, 1 yes, 2 no.
            int stand = 0;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int up = 0; up <= 2; up++) {
                    at.set(tile.getX() + side.getStepX(), tile.getY() + up, tile.getZ() + side.getStepZ());
                    if (!level.isLoaded(at)) break;
                    BlockState state = level.getBlockState(at);
                    if (state.isAir()) continue;
                    if (isBooks(state)) {
                        if (shelves.size() < MAX_SHELVES && shelfSeen.add(at.immutable())) shelves.add(at.immutable());
                        continue;
                    }
                    boolean hearth = up == 0 && isHearth(state);
                    boolean glass = up == 1 && isGlass(state);
                    if (!hearth && !glass) continue;
                    if (stand == 0) stand = standable(level, graph, house, tile) ? 1 : 2;
                    if (stand != 1) continue;
                    if (glass) {
                        if (windows.size() < MAX_SPOTS && HomeMoments.inOuterWall(tile.getX(), tile.getY(), tile.getZ(),
                                side.getStepX(), side.getStepZ(), isFloor)) {
                            windows.add(new Spot(tile.immutable(), at.immutable()));
                        }
                    } else if (state.getBlock() instanceof AbstractFurnaceBlock
                            && state.getValue(AbstractFurnaceBlock.FACING) != side.getOpposite()) {
                        // Beside or behind a furnace: only used when nobody can stand in front of its mouth.
                        if (sides.size() < MAX_SPOTS) sides.add(new Spot(tile.immutable(), at.immutable()));
                    } else if (fires.size() < MAX_SPOTS) {
                        fires.add(new Spot(tile.immutable(), at.immutable()));
                        fronted.add(at.immutable());
                    }
                }
            }
        }
        for (Spot side : sides) {
            if (fires.size() >= MAX_SPOTS) break;
            if (!fronted.contains(side.thing())) fires.add(side);
        }
        return new HomeThings(day, level, shelves, fires, windows);
    }
}
