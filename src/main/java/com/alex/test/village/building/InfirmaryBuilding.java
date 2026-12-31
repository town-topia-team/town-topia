package com.alex.test.village.building;

import com.alex.test.block.DiscardBinBlock;
import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Infirmary: the clerics' room. They brew at its brewing stands, one cleric
 * each; the badly hurt lie in its beds; finished potions go into its chest or
 * barrel, the shelf.
 *
 * <p>Like every room it registers on its room alone. The beds are kept apart
 * from the furniture, as the Mage Tower's: they are nobody's home, so
 * {@code VillageBeds} never gives them out and they count as no housing.
 */
public final class InfirmaryBuilding extends Building {

    /** Written into saves; never rename. */
    public static final String SAVED_TYPE = "infirmary";
    /** Patients at one time; extra beds stay empty. */
    public static final int CAPACITY = 6;

    private final Set<BlockPos> stands = new LinkedHashSet<>();
    private final Set<BlockPos> shelves = new LinkedHashSet<>();
    private final Set<BlockPos> beds = new LinkedHashSet<>();

    public InfirmaryBuilding(UUID itemFrameId, BlockPos doorPos, BlockPos itemFramePos,
                             Direction interiorDirection, Set<BlockPos> initialNavMeshBlocks) {
        super(itemFrameId, doorPos, itemFramePos, interiorDirection, initialNavMeshBlocks);
    }

    @Override
    protected boolean scanFunctionalBlocks(ServerLevel level) {
        stands.clear();
        shelves.clear();
        beds.clear();
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int y = minY - 1; y <= maxY + 2; y++) {
                for (int z = minZ - 1; z <= maxZ + 1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (state.getBlock() instanceof BedBlock) {
                        scanBed(level, pos, state);
                    } else if (state.getBlock() instanceof BrewingStandBlock) {
                        // On the floor, or one up on a table or shelf: a cleric works at both.
                        if (!isFunctionalBlockAccessibleFromRoom(pos) && !isFunctionalBlockAccessibleFromRoom(pos.below())) continue;
                        stands.add(pos);
                        functionalBlocks.add(pos);
                    } else if (state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock
                            // A chest of another mod that a storage room takes as well.
                            || !DiscardBinBlock.isBin(state) && StorageContainers.isStorageContainer(level, pos)) {
                        // One up on another chest or a table is reached as well: of two barrels on top of each other only the lower one counted.
                        if (!isFunctionalBlockAccessibleFromRoom(pos) && !isFunctionalBlockAccessibleFromRoom(pos.below())) continue;
                        shelves.add(pos);
                        functionalBlocks.add(pos);
                    }
                }
            }
        }
        return !stands.isEmpty() && !beds.isEmpty();
    }

    /** A whole bed, either half reachable from the room: recorded by its head, as the Mage Tower does. */
    private void scanBed(ServerLevel level, BlockPos head, BlockState state) {
        if (state.getValue(BlockStateProperties.BED_PART) != BedPart.HEAD) return;
        BlockPos foot = head.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        if (!level.isLoaded(foot)) return;
        BlockState footState = level.getBlockState(foot);
        if (!(footState.getBlock() instanceof BedBlock)
                || footState.getValue(BlockStateProperties.BED_PART) != BedPart.FOOT) return;
        if (isFunctionalBlockAccessibleFromRoom(head) || isFunctionalBlockAccessibleFromRoom(foot)) beds.add(head.immutable());
    }

    /** The brewing stands, as of the last scan. */
    public List<BlockPos> getStands() {
        return List.copyOf(stands);
    }

    /** Chests and barrels: where finished potions go. */
    public List<BlockPos> getShelves() {
        return List.copyOf(shelves);
    }

    /** Every bed found, by its head, in scan order. */
    public List<BlockPos> getBeds() {
        return List.copyOf(beds);
    }

    /** The beds patients may lie in: the first {@value #CAPACITY}. */
    public List<BlockPos> getPatientBeds() {
        return beds.stream().limit(CAPACITY).toList();
    }

    /** The room tile beside a bed nearest to {@code from} that {@code usable} takes, or null. */
    @Nullable
    public BlockPos getWalkTargetBesideBed(ServerLevel level, BlockPos head, NavGraph graph, BlockPos from,
                                           Predicate<BlockPos> usable) {
        if (!beds.contains(head) || !level.isLoaded(head)) return null;
        BlockState state = level.getBlockState(head);
        if (!(state.getBlock() instanceof BedBlock)) return null;
        BlockPos foot = head.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        return getWalkTargetBesideAny(Set.of(head, foot), graph, from, usable);
    }

    /** Villagers inside can feel crowded; see {@link BuildingSpace}. */
    @Override
    public boolean countsCrowding() {
        return true;
    }
}
