package com.alex.test.village.villagers.builder.copy;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BambooSaplingBlock;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TwistingVinesBlock;
import net.minecraft.world.level.block.TwistingVinesPlantBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.LongPredicate;

/**
 * The plants on the outside of a building: flowers in a window box, vines on a wall, azalea on a ledge, berries hanging
 * from the eaves. A plant belongs to the building when the block that holds it was placed and is part of the copy; what
 * grows on the land beside the house has the ground under it and stays out. Snow on the roof is weather, no plant.
 */
final class WallPlants {
    private WallPlants() {}

    /**
     * The plants held by blocks of the copy, and what stands on or hangs from those (a tall flower, a long vine).
     *
     * @param copy   the copy's blocks
     * @param placed whether somebody put this block of the copy there (not the land under it)
     * @param mayGo  whether the copy may reach there
     */
    static LongOpenHashSet find(CopyGround.Cells cells, LongOpenHashSet copy, LongPredicate placed, LongPredicate mayGo) {
        LongOpenHashSet found = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        for (long holder : copy) {
            for (Direction out : Direction.values()) {
                long at = BlockPos.offset(holder, out);
                if (copy.contains(at) || found.contains(at)) continue;
                BlockState state = state(cells, at);
                if (state == null || !isPlant(state) || !isHeldFrom(state, out.getOpposite())) continue;
                if (!placed.test(holder)) break;
                if (!mayGo.test(at)) continue;
                found.add(at);
                queue.enqueue(at);
            }
        }
        while (!queue.isEmpty()) {
            long at = queue.dequeueLong();
            BlockState state = state(cells, at);
            // Only up and down: nothing grows sideways out of a plant.
            for (Direction out : new Direction[] {Direction.UP, Direction.DOWN}) {
                long next = BlockPos.offset(at, out);
                if (copy.contains(next) || found.contains(next)) continue;
                BlockState more = state(cells, next);
                if (state == null || more == null || !isPlant(more) || !mayGo.test(next)) continue;
                boolean held = state.getBlock() instanceof VineBlock
                        ? out == Direction.DOWN && more.getBlock() instanceof VineBlock && sharesSide(state, more)
                        : isHeldFrom(more, out.getOpposite()) && isHeldFrom(state, out.getOpposite());
                if (!held) continue;
                found.add(next);
                queue.enqueue(next);
            }
        }
        return found;
    }

    private static BlockState state(CopyGround.Cells cells, long at) {
        return cells.at(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
    }

    /** Something that grows, on land (what grows in water needs the water too). */
    static boolean isPlant(BlockState state) {
        if (!state.getFluidState().isEmpty()) return false;
        Block block = state.getBlock();
        return block instanceof BushBlock || block instanceof GrowingPlantBlock || block instanceof VineBlock
                || block instanceof GlowLichenBlock || block instanceof SugarCaneBlock || block instanceof CactusBlock
                || block instanceof BambooStalkBlock || block instanceof BambooSaplingBlock
                || block instanceof SporeBlossomBlock || block instanceof HangingRootsBlock
                || block instanceof BigDripleafBlock || block instanceof BigDripleafStemBlock || block == Blocks.MOSS_CARPET;
    }

    /** Whether the block on this side of the plant is what holds it. */
    private static boolean isHeldFrom(BlockState plant, Direction side) {
        Block block = plant.getBlock();
        if (block instanceof VineBlock) {
            return side != Direction.DOWN && plant.getValue(VineBlock.getPropertyForFace(side));
        }
        if (block instanceof MultifaceBlock) return MultifaceBlock.hasFace(plant, side);
        return side == (hangs(plant) ? Direction.UP : Direction.DOWN);
    }

    private static boolean hangs(BlockState plant) {
        Block block = plant.getBlock();
        return block instanceof SporeBlossomBlock || block instanceof HangingRootsBlock
                || plant.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING)
                        && plant.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING)
                || block instanceof GrowingPlantBlock && !(block instanceof TwistingVinesBlock)
                        && !(block instanceof TwistingVinesPlantBlock);
    }

    private static boolean sharesSide(BlockState above, BlockState below) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (above.getValue(VineBlock.getPropertyForFace(side)) && below.getValue(VineBlock.getPropertyForFace(side))) return true;
        }
        return false;
    }

    /** The vine or lichen without the sides that cling to something the copy leaves out (a tree beside the wall). */
    static BlockState trimmed(BlockState plant, long at, LongPredicate inCopy, CopyGround.Cells cells) {
        boolean vine = plant.getBlock() instanceof VineBlock;
        if (!vine && !(plant.getBlock() instanceof GlowLichenBlock)) return plant;
        BlockState out = plant;
        for (Direction side : Direction.values()) {
            if (vine && side == Direction.DOWN || !isHeldFrom(plant, side) || inCopy.test(BlockPos.offset(at, side))) continue;
            if (vine && side != Direction.UP) {
                long up = BlockPos.offset(at, Direction.UP);
                BlockState above = state(cells, up);
                if (inCopy.test(up) && above != null && above.getBlock() instanceof VineBlock && isHeldFrom(above, side)) continue;
            }
            out = out.setValue(vine ? VineBlock.getPropertyForFace(side) : MultifaceBlock.getFaceProperty(side), false);
        }
        return out;
    }
}
