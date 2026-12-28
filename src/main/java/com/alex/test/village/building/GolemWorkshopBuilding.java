package com.alex.test.village.building;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.chat.RegistrationFailure;
import com.alex.test.village.golem.CopperBlocks;
import com.alex.test.village.golem.workshop.GolemWorkshop;
import com.alex.test.village.golem.workshop.PlinthFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Golem Workshop, where a Golem Sculptor makes and mends iron golems. Two shapes, like the Merchant Stall:
 *
 * <ul>
 *   <li><b>Yard</b>: the {@value #YARD_SIZE}x{@value #YARD_SIZE} square in front of a token on a wall or post.
 *       No door and no walls; {@code doorPos} is the block the token hangs on.</li>
 *   <li><b>Hall</b>: a closed room behind a door, found like every other room.</li>
 * </ul>
 *
 * <p>Both need a stonecutter and the plinth: 3 by 3 clear floor with 4 blocks of air. Unlike a kitchen without a
 * stove, a workshop without one of them is no workshop: it counts as broken until it is back, and {@link #trouble()}
 * says what is missing and where. The blocks of a golem that is being made never count as in the way.
 */
public final class GolemWorkshopBuilding extends Building {

    /** Written into saves; never rename. */
    public static final String SAVED_TYPE = "golem_workshop";
    public static final String YARD_SAVED_TYPE = "golem_yard";
    /** Side of the square a yard's token marks. */
    public static final int YARD_SIZE = 7;
    /** Ground a yard needs: the plinth and somewhere to stand and work beside it. */
    public static final int MIN_YARD_TILES = 16;
    private static final int YARD_REACH = YARD_SIZE / 2;

    /** What is missing, where, and the numbers its help text needs. */
    public record Trouble(RegistrationFailure reason, BlockPos at, int count, int required) {
        public Trouble(RegistrationFailure reason, BlockPos at) { this(reason, at, 0, 0); }
    }

    private final boolean yard;
    @Nullable private final BlockPos villageOrigin;
    /** The middle of the plinth; kept while something stands in its way, so it comes back at the same place. */
    @Nullable private BlockPos plinth;
    @Nullable private BlockPos stonecutter;
    @Nullable private BlockPos anvil;
    @Nullable private Trouble trouble;

    private GolemWorkshopBuilding(UUID itemFrameId, BlockPos doorPos, BlockPos itemFramePos, Direction direction,
                                  Set<BlockPos> tiles, boolean yard, @Nullable BlockPos villageOrigin) {
        super(itemFrameId, doorPos, itemFramePos, direction, tiles);
        this.yard = yard;
        this.villageOrigin = villageOrigin;
    }

    /** A closed room behind a door. */
    public static GolemWorkshopBuilding hall(UUID itemFrameId, BlockPos doorPos, BlockPos itemFramePos,
                                             Direction interiorDirection, Set<BlockPos> tiles) {
        return new GolemWorkshopBuilding(itemFrameId, doorPos, itemFramePos, interiorDirection, tiles, false, null);
    }

    /** The square in front of a token. {@code anchor}: the block it hangs on, {@code facing}: the way it looks. */
    public static GolemWorkshopBuilding yard(UUID itemFrameId, BlockPos anchor, BlockPos itemFramePos, Direction facing,
                                             Set<BlockPos> tiles, BlockPos villageOrigin) {
        return new GolemWorkshopBuilding(itemFrameId, anchor, itemFramePos, facing, tiles, true, villageOrigin.immutable());
    }

    public boolean isYard() { return yard; }

    // =========================================================================
    // The yard's square
    // =========================================================================

    private static BlockPos yardMiddle(BlockPos framePos, Direction facing) {
        return framePos.relative(facing, YARD_REACH);
    }

    /** The ground of the square in front of a token, whether villagers get to it or not. */
    public static Set<BlockPos> yardTiles(NavGraph graph, BlockPos framePos, Direction facing) {
        Set<BlockPos> tiles = new LinkedHashSet<>();
        if (graph == null || !facing.getAxis().isHorizontal()) return tiles;
        BlockPos middle = yardMiddle(framePos, facing);
        for (int dx = -YARD_REACH; dx <= YARD_REACH; dx++) {
            for (int dz = -YARD_REACH; dz <= YARD_REACH; dz++) {
                BlockPos tile = ground(graph, middle.getX() + dx, framePos.getY(), middle.getZ() + dz);
                if (tile != null) tiles.add(tile);
            }
        }
        return tiles;
    }

    /** A token hangs at head height as often as at the feet: the ground below it first, then one step up. */
    @Nullable
    private static BlockPos ground(NavGraph graph, int x, int frameY, int z) {
        for (int y = frameY; y >= frameY - 3; y--) {
            NavNode node = graph.nodeAt(x, y, z);
            if (BuildingAccess.isUsableNode(node)) return node.feetPos();
        }
        NavNode above = graph.nodeAt(x, frameY + 1, z);
        return BuildingAccess.isUsableNode(above) ? above.feetPos() : null;
    }

    /** Whether a statue whose lowest block is here stands on this workshop's floor. */
    public boolean holds(BlockPos base) {
        // The work floor itself always: an iron statue's arms can part a narrow hall for the room's own scan.
        if (plinth != null && base.getY() == plinth.getY() && PlinthFinder.covers(cell(plinth), cell(base))) return true;
        if (!yard) return isInRoom(base);
        BlockPos middle = yardMiddle(itemFramePos, interiorDirection);
        return Math.abs(base.getX() - middle.getX()) <= YARD_REACH && Math.abs(base.getZ() - middle.getZ()) <= YARD_REACH && base.getY() >= minY && base.getY() <= maxY;
    }

    /** The whole square counts, also where nobody can stand now: clearing it there can mend the yard. */
    @Override
    public boolean mayAffectRoom(BlockPos pos) {
        if (!yard) return super.mayAffectRoom(pos);
        BlockPos middle = yardMiddle(itemFramePos, interiorDirection);
        return Math.abs(pos.getX() - middle.getX()) <= YARD_REACH + 1
                && Math.abs(pos.getZ() - middle.getZ()) <= YARD_REACH + 1
                && pos.getY() >= itemFramePos.getY() - 4 && pos.getY() <= itemFramePos.getY() + 1 + PlinthFinder.HEIGHT;
    }

    // =========================================================================
    // Scanning
    // =========================================================================

    @Override
    protected Set<BlockPos> scanRoomBlocks(ServerLevel level, NavGraph navGraph, Collection<BlockPos> rivalEntries) {
        if (!yard) return super.scanRoomBlocks(level, navGraph, rivalEntries);
        Set<BlockPos> ground = yardTiles(navGraph, itemFramePos, interiorDirection);
        Set<BlockPos> reached = BuildingAccess.connectedStallTiles(navGraph, villageOrigin, ground);
        // Cut off as a whole: the yard is still there, only the way to it is lost, and the access check says that.
        return reached.isEmpty() ? ground : reached;
    }

    @Override
    protected boolean scanFunctionalBlocks(ServerLevel level) {
        if (navMeshBlocks.isEmpty()) {
            // Its walls or its ground are gone. What stood inside says nothing now.
            stonecutter = null;
            anvil = null;
            trouble = yard ? new Trouble(RegistrationFailure.GOLEM_YARD_TOO_FEW, itemFramePos, 0, MIN_YARD_TILES) : null;
            return false;
        }
        List<BlockPos> cutters = new ArrayList<>(), anvils = new ArrayList<>(), boxedIn = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 2, maxZ + 1)) {
            BlockState state = level.getBlockState(pos);
            boolean cutter = state.is(Blocks.STONECUTTER);
            if (!cutter && !state.is(BlockTags.ANVIL)) continue;
            BlockPos at = pos.immutable();
            if (isFunctionalBlockAccessibleFromRoom(at)) (cutter ? cutters : anvils).add(at);
            else if (cutter) boxedIn.add(at);
        }
        trouble = findPlinth(level, cutters);
        BlockPos near = plinth != null ? plinth : yard ? yardMiddle(itemFramePos, interiorDirection) : entryTile();
        stonecutter = nearest(cutters, near);
        anvil = nearest(anvils, near);
        if (stonecutter != null) functionalBlocks.add(stonecutter);
        if (anvil != null) functionalBlocks.add(anvil);
        if (trouble == null && stonecutter == null) {
            trouble = boxedIn.isEmpty() ? new Trouble(RegistrationFailure.GOLEM_NO_STONECUTTER, near)
                    : new Trouble(RegistrationFailure.GOLEM_STONECUTTER_BOXED_IN, nearest(boxedIn, near));
        }
        return trouble == null;
    }

    /** Keeps the plinth it has while that one is good, or looks for a new one. Returns what is wrong when there is none. */
    @Nullable
    private Trouble findPlinth(ServerLevel level, List<BlockPos> cutters) {
        PlinthFinder.Cell spoiled = plinth == null ? null
                : PlinthFinder.spoiledBy(cell(plinth), new PlinthBlocks(level, true));
        if (plinth != null && spoiled == null) return null;

        List<PlinthFinder.Cell> tiles = new ArrayList<>();
        for (BlockPos tile : navMeshBlocks) tiles.add(cell(tile));
        PlinthFinder.Result found = PlinthFinder.find(tiles, new PlinthBlocks(level, false), middle -> cost(middle, cutters));
        if (found.middle() != null) {
            plinth = pos(found.middle());
            return null;
        }
        // Said about the place it had, when it had one: that is where the player just changed something.
        PlinthFinder.Cell blocked = spoiled != null ? spoiled : found.blocked();
        if (blocked != null) {
            boolean hole = spoiled != null && spoiled.y() < plinth.getY();
            return new Trouble(hole ? RegistrationFailure.GOLEM_PLINTH_HOLE : RegistrationFailure.GOLEM_PLINTH_BLOCKED,
                    pos(blocked));
        }
        return new Trouble(RegistrationFailure.GOLEM_NO_PLINTH,
                yard ? yardMiddle(itemFramePos, interiorDirection) : entryTile());
    }

    /** Nearest the middle, but the stonecutter keeps a free spot to work at and the way in stays free. */
    private double cost(PlinthFinder.Cell middle, List<BlockPos> cutters) {
        double midX = (minX + maxX) / 2.0, midZ = (minZ + maxZ) / 2.0;
        double cost = (middle.x() - midX) * (middle.x() - midX) + (middle.z() - midZ) * (middle.z() - midZ);
        if (!yard && PlinthFinder.covers(middle, cell(entryTile()))) cost += 1_000;
        boolean room = cutters.isEmpty();
        for (BlockPos cutter : cutters) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos stand = cutter.relative(side);
                if (navMeshBlocks.contains(stand) && !PlinthFinder.covers(middle, cell(stand))) room = true;
            }
        }
        return room ? cost : cost + 10_000;
    }

    /** The world as the plinth sees it. {@code statue}: the blocks of a golem being made are not in the way. */
    private record PlinthBlocks(ServerLevel level, boolean statue) implements PlinthFinder.World {
        @Override
        public boolean floor(PlinthFinder.Cell cell) {
            BlockPos below = pos(cell).below();
            return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
        }

        @Override
        public boolean clear(PlinthFinder.Cell cell) {
            BlockState state = level.getBlockState(pos(cell));
            if (state.isAir()) return true;
            if (statue && isGolemBlock(state)) return true;
            return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE);
        }
    }

    /** What a golem is built from. */
    public static boolean isGolemBlock(BlockState state) {
        return state.is(Blocks.IRON_BLOCK) || state.is(Blocks.SNOW_BLOCK) || CopperBlocks.isOne(state) || state.is(Blocks.CARVED_PUMPKIN) || state.is(Blocks.JACK_O_LANTERN);
    }

    @Nullable
    private static BlockPos nearest(List<BlockPos> blocks, BlockPos to) {
        BlockPos best = null;
        for (BlockPos block : blocks) {
            if (best == null || block.distSqr(to) < best.distSqr(to)) best = block;
        }
        return best;
    }

    private static PlinthFinder.Cell cell(BlockPos pos) {
        return new PlinthFinder.Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    private static BlockPos pos(PlinthFinder.Cell cell) {
        return new BlockPos(cell.x(), cell.y(), cell.z());
    }

    // =========================================================================
    // What it has
    // =========================================================================

    /** What keeps it from working, or null when it has all it needs. */
    @Nullable
    public Trouble trouble() { return trouble; }

    @Override
    public boolean isValid() { return super.isValid() && trouble == null; }

    @Override
    public boolean isShapeValid() { return super.isShapeValid() && trouble == null; }

    /** The middle of the clear floor golems are made on: the air just above it. */
    @Nullable
    public BlockPos plinth() { return plinth; }

    /** The plinth it had when it was saved, so a golem half made stays on it. Before the first scan. */
    public void rememberPlinth(@Nullable BlockPos saved) { plinth = saved == null ? null : saved.immutable(); }

    @Nullable
    public BlockPos stonecutter() { return stonecutter; }

    @Nullable
    public BlockPos anvil() { return anvil; }

    /** The nine blocks of the plinth's floor. */
    public List<BlockPos> plinthTiles() {
        List<BlockPos> tiles = new ArrayList<>(9);
        if (plinth == null) return tiles;
        for (BlockPos tile : BlockPos.betweenClosed(plinth.offset(-1, 0, -1), plinth.offset(1, 0, 1))) tiles.add(tile.immutable());
        return tiles;
    }

    /** Whether the two would make golems on the same floor. */
    public boolean sharesPlinthWith(GolemWorkshopBuilding other) {
        return plinth != null && other.plinth != null && PlinthFinder.overlap(cell(plinth), cell(other.plinth));
    }

    /** For everybody who only wants to know where golems are made; null while it is not finished. */
    @Nullable
    public GolemWorkshop workshop() {
        if (!isValid() || plinth == null || stonecutter == null) return null;
        return new GolemWorkshop(itemFramePos, plinth, interiorDirection, stonecutter, anvil);
    }

    /** Where a villager works at the stonecutter: off the plinth when there is such a place. */
    @Nullable
    public BlockPos standAtStonecutter(NavGraph graph, BlockPos from) {
        if (stonecutter == null) return null;
        BlockPos beside = plinth == null ? null : getWalkTargetBesideAny(Set.of(stonecutter), graph, from,
                tile -> !PlinthFinder.covers(cell(plinth), cell(tile)));
        return beside != null ? beside : getWalkTargetBeside(stonecutter, graph, from);
    }

    /** What the player hears about when it changes: the anvil in a workshop that works, what is wrong in a broken one. */
    public String summaryKey() { return trouble != null ? trouble.reason().name() : anvil == null ? "" : "anvil"; }
}
