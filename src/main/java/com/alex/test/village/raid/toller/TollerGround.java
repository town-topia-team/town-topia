package com.alex.test.village.raid.toller;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The ground of a world as the Wave feels it out; the same on both sides. */
public record TollerGround(Level level) implements TollerWave.Ground {

    @Override
    public double floor(double x, double z, double from, double reach) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z);
        for (int y = Mth.floor(from + reach); y >= Mth.floor(from - reach) - 1; y--) {
            BlockState state = level.getBlockState(at.set(bx, y, bz));
            if (!state.getFluidState().isEmpty()) return Double.NaN;
            VoxelShape shape = state.getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            // The first thing met from above is what one stands on, or a wall.
            double top = y + shape.max(Direction.Axis.Y);
            if (top > from + reach || top < from - reach) return Double.NaN;
            VoxelShape over = level.getBlockState(at.set(bx, y + 1, bz)).getCollisionShape(level, at);
            return over.isEmpty() || over.min(Direction.Axis.Y) > 0.5 ? top : Double.NaN;
        }
        return Double.NaN;
    }
}
