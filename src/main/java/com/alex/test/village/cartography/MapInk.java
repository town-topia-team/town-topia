package com.alex.test.village.cartography;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import javax.annotation.Nullable;

/**
 * Reads one loaded chunk the way Minecraft's own maps draw it at their closest scale: the top block's map
 * colour, lighter or darker by the slope from the north, water by its depth. One byte per block.
 */
public final class MapInk {

    /** Under a roof of bedrock (the Nether) the look starts this far above the Town Hall. */
    private static final int UNDER_ROOF = 24;

    private MapInk() {}

    /** {@code north} is the chunk north of it, for the shade of the first row; without it that row is flat. */
    public static byte[] read(ServerLevel level, LevelChunk chunk, @Nullable LevelChunk north, int townHallY) {
        byte[] ink = new byte[VillageMap.CELLS];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] above = new int[16];
        for (int x = 0; x < 16; x++) {
            above[x] = north == null ? Integer.MIN_VALUE : top(level, north, x, 15, townHallY, pos);
        }
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int y = top(level, chunk, x, z, townHallY, pos);
                ink[z << 4 | x] = ink(level, chunk, x, y, z, above[x] == Integer.MIN_VALUE ? y : above[x], pos);
                above[x] = y;
            }
        }
        return ink;
    }

    private static byte ink(ServerLevel level, LevelChunk chunk, int x, int y, int z, int northY, BlockPos.MutableBlockPos pos) {
        int bottom = level.getMinBuildHeight();
        if (y < bottom) return MapColor.NONE.getPackedId(MapColor.Brightness.NORMAL);
        at(chunk, x, y, z, pos);
        BlockState state = chunk.getBlockState(pos);
        int deep = 0;
        if (!state.getFluidState().isEmpty()) {
            int down = y;
            BlockState under;
            do {
                at(chunk, x, --down, z, pos);
                under = chunk.getBlockState(pos);
                deep++;
            } while (down > bottom && !under.getFluidState().isEmpty());
            at(chunk, x, y, z, pos);
            // Water in a block (a waterlogged slab) shows as water, unless the block closes its top.
            if (!state.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) state = state.getFluidState().createLegacyBlock();
        }
        MapColor colour = state.getMapColor(level, pos);
        int checker = x + z & 1;
        MapColor.Brightness shade;
        if (colour == MapColor.WATER) {
            double depth = deep * 0.1 + checker * 0.2;
            shade = depth < 0.5 ? MapColor.Brightness.HIGH : depth > 0.9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        } else {
            double slope = (y - northY) * 4.0 / 5.0 + (checker - 0.5) * 0.4;
            shade = slope > 0.6 ? MapColor.Brightness.HIGH : slope < -0.6 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
        }
        return colour.getPackedId(shade);
    }

    /** The highest block with a colour of its own (glass has none), or below the world when there is none. */
    private static int top(ServerLevel level, LevelChunk chunk, int x, int z, int townHallY, BlockPos.MutableBlockPos pos) {
        int bottom = level.getMinBuildHeight();
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        if (level.dimensionType().hasCeiling()) {
            y = Math.min(y, townHallY + UNDER_ROOF);
            // Inside a wall of rock: down to the first open space, then to its floor.
            while (y > bottom) {
                at(chunk, x, y, z, pos);
                if (chunk.getBlockState(pos).isAir()) break;
                y--;
            }
        }
        while (y >= bottom) {
            at(chunk, x, y, z, pos);
            if (chunk.getBlockState(pos).getMapColor(level, pos) != MapColor.NONE) return y;
            y--;
        }
        return bottom - 1;
    }

    private static void at(LevelChunk chunk, int x, int y, int z, BlockPos.MutableBlockPos pos) {
        pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
    }
}
