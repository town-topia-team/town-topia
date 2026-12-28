package com.alex.test.village.brain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The room over a bed. Getting up the usual way sits the villager up on the mattress; under a bunk, a slab or any
 * other block right above the bed its head would go through that block, so it rolls out lying instead
 * ({@link BedMoves.Wake#LOW}). Two block reads, asked once per wake-up.
 */
public final class BedRoom {

    private BedRoom() {}

    /**
     * False when the block right above the bed's head part or its foot part has a collision shape (something a
     * body would bump into: a block, a slab, the bed of a bunk; not a torch or a painting).
     * A place that is not a bed, or not loaded, counts as having room.
     */
    public static boolean hasHeadroom(Level level, BlockPos bedHead) {
        return free(level, bedHead, 1);
    }

    /** The same for the two blocks above each half: room for a child to bounce on the bed. */
    public static boolean hasRoomToBounce(Level level, BlockPos bedHead) {
        return free(level, bedHead, 2);
    }

    private static boolean free(Level level, BlockPos bedHead, int blocks) {
        if (level == null || bedHead == null || !level.isLoaded(bedHead)) return true;
        if (blocked(level, bedHead, blocks)) return false;
        BlockState bed = level.getBlockState(bedHead);
        if (!(bed.getBlock() instanceof BedBlock) || !bed.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                || !bed.hasProperty(BlockStateProperties.BED_PART)) {
            return true;
        }
        // A bed's facing points from its foot to its head.
        Direction facing = bed.getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos other = bed.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD
                ? bedHead.relative(facing.getOpposite())
                : bedHead.relative(facing);
        return !blocked(level, other, blocks);
    }

    private static boolean blocked(Level level, BlockPos bed, int blocks) {
        for (int up = 1; up <= blocks; up++) {
            BlockPos pos = bed.above(up);
            if (level.isLoaded(pos) && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }
}
