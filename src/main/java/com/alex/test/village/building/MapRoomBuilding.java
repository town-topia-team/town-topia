package com.alex.test.village.building;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Map Room: a walled room with a door and at least one cartography table,
 * where the Cartographers draw the village's map. One works per table.
 *
 * <p>The map itself belongs to the village, not to this room: taking the room
 * away only stops new drawing (docs/features/cartographer).
 */
public final class MapRoomBuilding extends Building {

    /** Written into saves; never rename. */
    public static final String SAVED_TYPE = "map_room";
    public static final int REQUIRED_TABLES = 1;

    public MapRoomBuilding(UUID itemFrameId, BlockPos doorPos, BlockPos itemFramePos,
                           Direction interiorDirection, Set<BlockPos> initialNavMeshBlocks) {
        super(itemFrameId, doorPos, itemFramePos, interiorDirection, initialNavMeshBlocks);
    }

    @Override
    protected boolean scanFunctionalBlocks(ServerLevel level) {
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int y = minY - 1; y <= maxY + 2; y++) {
                for (int z = minZ - 1; z <= maxZ + 1; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!level.getBlockState(pos).is(Blocks.CARTOGRAPHY_TABLE)) continue;
                    if (isFunctionalBlockAccessibleFromRoom(pos)) functionalBlocks.add(pos);
                }
            }
        }
        return functionalBlocks.size() >= REQUIRED_TABLES;
    }

    /** Every cartography table a Cartographer can stand beside, as of the last scan. */
    public List<BlockPos> getTables() {
        return List.copyOf(functionalBlocks);
    }

    /** Villagers inside can feel crowded; see {@link BuildingSpace}. */
    @Override
    public boolean countsCrowding() {
        return true;
    }
}
