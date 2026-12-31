package com.alex.test.village.villagers.builder.copy;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * How high the land lies around a copy that has no door the village knows (a building without a token, a box), so a
 * placed copy stands as deep in the ground as the building it was taken from.
 */
final class CopyGround {
    private CopyGround() {}

    /** A block of the world by its place; null where nothing is loaded. */
    interface Cells {
        @Nullable BlockState at(int x, int y, int z);
    }

    static final int UNKNOWN = Integer.MIN_VALUE;
    /** How far outside the box the land is looked at, and how far above and below it. */
    private static final int BESIDE = 2, ABOVE = 3, BELOW = 4;
    /** Fewer places than this with land to see say nothing. */
    private static final int FEWEST = 4;
    /** The land counts as being in front of a door this near to it. */
    private static final int AT_THE_DOOR = 4;

    /**
     * The height of the land round the box (both corners inclusive): the middle one of all the places along its sides.
     * With {@code doors} (their lower halves) rather the floor under a door that has land that high in front of it: on a
     * slope that is where one walks in. {@link #UNKNOWN} over water, or where no land is near.
     *
     * @param own the building's own blocks: a floor right on the land looks like paving there
     */
    static int around(Cells cells, LongPredicate own, int x0, int y0, int z0, int x1, int y1, int z1, List<BlockPos> doors) {
        List<Integer> heights = new ArrayList<>();
        List<BlockPos> seen = new ArrayList<>();
        for (int x = x0 - BESIDE; x <= x1 + BESIDE; x++) {
            for (int z = z0 - BESIDE; z <= z1 + BESIDE; z++) {
                if (x > x0 && x < x1 && z > z0 && z < z1) continue;
                int y = land(cells, x, z, y1 + ABOVE, y0 - BELOW);
                if (y == UNKNOWN || own.test(BlockPos.asLong(x, y, z))) continue;
                heights.add(y);
                seen.add(new BlockPos(x, y, z));
            }
        }
        if (heights.size() < FEWEST) return UNKNOWN;
        Collections.sort(heights);
        int middle = heights.get((heights.size() - 1) / 2), best = UNKNOWN;
        for (BlockPos door : doors) {
            int floor = door.getY() - 1;
            if (best != UNKNOWN && Math.abs(floor - middle) >= Math.abs(best - middle)) continue;
            for (BlockPos land : seen) {
                if (land.getY() == floor && Math.abs(land.getX() - door.getX()) <= AT_THE_DOOR
                        && Math.abs(land.getZ() - door.getZ()) <= AT_THE_DOOR) {
                    best = floor;
                    break;
                }
            }
        }
        return best == UNKNOWN ? middle : best;
    }

    /** The land's top block in this column, or paving one block thick on it. {@link #UNKNOWN} under a wall or a floor, and over water. */
    private static int land(Cells cells, int x, int z, int top, int bottom) {
        boolean covered = false;
        for (int y = top; y >= bottom; y--) {
            BlockState state = cells.at(x, y, z);
            if (state == null || state.getBlock() instanceof LiquidBlock) return UNKNOWN;
            if (NaturalBlocks.isLand(state)) return covered ? UNKNOWN : y;
            boolean full = !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
                    && Block.isShapeFullBlock(state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
            if (full && !covered) {
                BlockState under = cells.at(x, y - 1, z);
                if (under != null && NaturalBlocks.isLand(under)) return y;
            }
            covered = full;
        }
        return UNKNOWN;
    }
}
