package com.alex.test.village.building;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BlastFurnaceBlock;
import net.minecraft.world.level.block.SmithingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Forge: a walled room with an anvil and a furnace. Created by hanging a Forge
 * token in an item frame beside the room's door.
 *
 * <p>The blacksmith works here: smelting raw ore at the furnace and crafting
 * tools at the anvil. {@code functionalBlocks} holds the anvils (the primary
 * work station); furnaces are tracked separately.
 */
public final class ForgeBuilding extends Building {

    public static final int REQUIRED_ANVILS = 1;
    public static final int REQUIRED_FURNACES = 1;

    private final Set<BlockPos> furnaceBlocks = new LinkedHashSet<>();
    /** Optional: where the smith does netherite upgrades. */
    private final Set<BlockPos> smithingTables = new LinkedHashSet<>();
    private final Set<BlockPos> blastFurnaces = new LinkedHashSet<>();

    public ForgeBuilding(UUID itemFrameId, BlockPos doorPos, BlockPos itemFramePos,
                         Direction interiorDirection, Set<BlockPos> initialNavMeshBlocks) {
        super(itemFrameId, doorPos, itemFramePos, interiorDirection, initialNavMeshBlocks);
    }

    @Override
    protected boolean scanFunctionalBlocks(ServerLevel level) {
        furnaceBlocks.clear();
        smithingTables.clear();
        blastFurnaces.clear();
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int y = minY - 1; y <= maxY + 2; y++) {
                for (int z = minZ - 1; z <= maxZ + 1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!isFunctionalBlockAccessibleFromRoom(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.getBlock() instanceof AnvilBlock) {
                        functionalBlocks.add(pos);
                    } else if (state.getBlock() instanceof AbstractFurnaceBlock) {
                        furnaceBlocks.add(pos);
                        if (state.getBlock() instanceof BlastFurnaceBlock) blastFurnaces.add(pos);
                    } else if (state.getBlock() instanceof SmithingTableBlock) {
                        smithingTables.add(pos);
                    }
                }
            }
        }
        return functionalBlocks.size() >= REQUIRED_ANVILS
                && furnaceBlocks.size() >= REQUIRED_FURNACES;
    }

    @Nullable
    public BlockPos getAnvilPos() {
        return functionalBlocks.isEmpty() ? null : functionalBlocks.iterator().next();
    }

    @Nullable
    public BlockPos getFurnacePos() {
        return furnaceBlocks.isEmpty() ? null : furnaceBlocks.iterator().next();
    }

    /** A blast furnace when the forge has one (it smelts twice as fast), else any furnace. */
    @Nullable
    public BlockPos getBestFurnacePos() {
        return blastFurnaces.isEmpty() ? getFurnacePos() : blastFurnaces.iterator().next();
    }

    @Nullable
    public BlockPos getSmithingTablePos() {
        return smithingTables.isEmpty() ? null : smithingTables.iterator().next();
    }

    /** Every anvil, {@link #getAnvilPos} first. */
    public List<BlockPos> getAnvils() {
        return List.copyOf(functionalBlocks);
    }

    /** Every furnace, {@link #getBestFurnacePos} first: the blast furnaces, then the others. */
    public List<BlockPos> getFurnaces() {
        Set<BlockPos> all = new LinkedHashSet<>(blastFurnaces);
        all.addAll(furnaceBlocks);
        return List.copyOf(all);
    }

    /** Whether the furnace there smelts twice as fast. */
    public boolean isBlastFurnace(BlockPos furnace) {
        return blastFurnaces.contains(furnace);
    }

    /** Whether a smith works at such a block. */
    public static boolean isStation(BlockState state) {
        return state.getBlock() instanceof AnvilBlock || state.getBlock() instanceof AbstractFurnaceBlock
                || state.getBlock() instanceof SmithingTableBlock;
    }

    /** Every smithing table, {@link #getSmithingTablePos} first. */
    public List<BlockPos> getSmithingTables() {
        return List.copyOf(smithingTables);
    }

    /**
     * The room tile to work {@code station} from, nearest to {@code from} first. At an anvil one of the two
     * tiles along its long top when either can be stood on (his clips lay the bar along it; vanilla's
     * top runs along FACING's axis, so those tiles are on the other axis). At a furnace the tile before its mouth, since
     * he throws the ore in there and takes the ingots out (as {@link KitchenBuilding#getStandBeside}). Else any side.
     */
    @Nullable
    public BlockPos getStandBeside(ServerLevel level, BlockPos station, NavGraph graph, BlockPos from) {
        return getStandBeside(level, station, graph, from, tile -> true);
    }

    /**
     * As above, only a tile {@code free} accepts (no other smith has it). Null too when the right tiles are there
     * but taken: he waits for one, he never works from a worse side.
     */
    @Nullable
    public BlockPos getStandBeside(ServerLevel level, BlockPos station, NavGraph graph, BlockPos from,
                                   Predicate<BlockPos> free) {
        BlockState state = level.getBlockState(station);
        if (state.getBlock() instanceof AnvilBlock) {
            Direction.Axis along = state.getValue(AnvilBlock.FACING).getAxis();
            Predicate<BlockPos> longSide =
                    tile -> tile.getX() == station.getX() ? along == Direction.Axis.X : along == Direction.Axis.Z;
            BlockPos side = getWalkTargetBesideAny(Set.of(station), graph, from, longSide.and(free));
            if (side != null || getWalkTargetBesideAny(Set.of(station), graph, from, longSide) != null) return side;
        } else if (state.getBlock() instanceof AbstractFurnaceBlock) {
            BlockPos mouth = station.relative(state.getValue(AbstractFurnaceBlock.FACING));
            // Routable: the tile may be the top of a chest set before a raised furnace, which no walk ends on.
            NavNode front = graph == null ? null : graph.nodeAt(mouth.getX(), mouth.getY(), mouth.getZ());
            if (front != null && front.isRoutable()
                    && getWalkTargetBesideAny(Set.of(station), graph, from, mouth::equals) != null) {
                return free.test(mouth) ? mouth : null;
            }
        }
        return getWalkTargetBesideAny(Set.of(station), graph, from, free);
    }

    /**
     * Where a smith waits for a busy {@code station}: the room tile nearest to it that {@code free} accepts, beside no
     * anvil, furnace or smithing table (someone works there) and not at the door. Null in a forge too small for one.
     */
    @Nullable
    public BlockPos getWaitingTile(BlockPos station, NavGraph graph, BlockPos from, Predicate<BlockPos> free) {
        if (graph == null) return null;
        List<BlockPos> stations = new ArrayList<>(functionalBlocks);
        stations.addAll(furnaceBlocks);
        stations.addAll(smithingTables);
        BlockPos best = null;
        for (BlockPos tile : navMeshBlocks) {
            if (tile.distManhattan(doorPos) <= 1 || !free.test(tile)) continue;
            boolean besideOne = false;
            for (BlockPos pos : stations) {
                if (Math.abs(pos.getX() - tile.getX()) + Math.abs(pos.getZ() - tile.getZ()) <= 1
                        && Math.abs(pos.getY() - tile.getY()) <= 1) besideOne = true;
            }
            if (besideOne) continue;
            NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node == null || !node.isRoutable()) continue;
            if (best == null || tile.distSqr(station) < best.distSqr(station)
                    || tile.distSqr(station) == best.distSqr(station) && tile.distSqr(from) < best.distSqr(from)) {
                best = tile;
            }
        }
        return best;
    }

    /** Villagers inside can feel crowded; see {@link BuildingSpace}. */
    @Override
    public boolean countsCrowding() {
        return true;
    }
}
