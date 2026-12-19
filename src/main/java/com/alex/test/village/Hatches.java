package com.alex.test.village;

import com.alex.test.mixin.TrapDoorBlockAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

/**
 * Hatches: a trapdoor closing the way over a ladder, or in the floor over a staircase. A villager's
 * route goes through one like through a door, open or shut: {@link RouteDoorHandler} opens it only
 * when the route passes through it and shuts it again behind the villager. Every other trapdoor
 * (a table top, a railing, a shutter) is left alone, as before.
 *
 * <p>An iron one is redstone's: a way through only while it stands open. Off with
 * {@link WalkFeel#hatches}; the map keeps what it read until the land is read again.
 */
public final class Hatches {

    private Hatches() {}

    /** A trapdoor a villager goes through: over a ladder, or over a staircase. */
    static boolean isHatch(BlockGetter level, BlockPos pos, BlockState state) {
        return usable(state) && (ladderUnder(level, pos) || stairsUnder(level, pos));
    }

    static boolean isHatch(BlockGetter level, BlockPos pos) {
        return isHatch(level, pos, level.getBlockState(pos));
    }

    /** A trapdoor straight above a ladder: the next rung up, climbed through. */
    public static boolean isOverLadder(BlockGetter level, BlockPos pos) {
        return usable(level.getBlockState(pos)) && ladderUnder(level, pos);
    }

    /** True for a trapdoor a hand opens (every kind but iron). */
    static boolean handOpens(BlockState state) {
        return state.getBlock() instanceof TrapDoorBlock
                && ((TrapDoorBlockAccessor) state.getBlock()).towntopia$type().canOpenByHand();
    }

    /** The side of the cell the plate stands on once open: opposite the way it faces. */
    static Direction openPlateSide(BlockState state) {
        return state.getValue(TrapDoorBlock.FACING).getOpposite();
    }

    private static boolean usable(BlockState state) {
        return WalkFeel.hatches && state.getBlock() instanceof TrapDoorBlock && state.getFluidState().isEmpty()
                && (state.getValue(TrapDoorBlock.OPEN) || handOpens(state));
    }

    private static boolean ladderUnder(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(Blocks.LADDER);
    }

    /** A staircase needs its floor opening three steps long: one lower and the head meets the floor. */
    private static final int STEPS_UNDER_HATCH = 3;

    /**
     * Over one of the top three steps of a staircase, the steps going up one by one to the step right
     * under the floor. One stair on its own (a chair, a counter) is no staircase.
     */
    private static boolean stairsUnder(BlockGetter level, BlockPos pos) {
        for (int deep = 1; deep <= STEPS_UNDER_HATCH; deep++) {
            BlockPos at = pos.below(deep);
            BlockState state = level.getBlockState(at);
            if (state.isAir()) continue;
            if (!isStep(state)) return false;
            Direction up = state.getValue(StairBlock.FACING);
            if (deep == 1) return isStepUp(level.getBlockState(at.relative(up.getOpposite()).below()), up);
            for (int i = 1; i < deep; i++) {
                if (!isStepUp(level.getBlockState(at.relative(up, i).above(i)), up)) return false;
            }
            return true;
        }
        return false;
    }

    private static boolean isStep(BlockState state) {
        return state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM;
    }

    private static boolean isStepUp(BlockState state, Direction up) {
        return isStep(state) && state.getValue(StairBlock.FACING) == up;
    }
}
