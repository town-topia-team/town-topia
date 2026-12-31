package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Set;

/** The blocks round a bed, as {@link BedsideGear} asks about them, and what a villager has to put down there. Server. */
final class BedsideRoom implements BedsideGear.Room {

    private final Level level;
    private final int y;
    /** Tiles with somebody else's things; looked up when first asked. */
    private Set<BlockPos> taken;
    private final NpcEntity self;

    BedsideRoom(NpcEntity self, int y) {
        this.self = self;
        this.level = self.level();
        this.y = y;
    }

    @Override
    public boolean free(int x, int z) {
        BlockPos at = new BlockPos(x, y, z);
        if (!level.isLoaded(at)) return false;
        BlockState in = level.getBlockState(at);
        if (!in.isAir() && !(in.getBlock() instanceof CarpetBlock)) return false;
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var beside = level.getBlockState(at.relative(side)).getBlock();
            if (beside instanceof DoorBlock || beside instanceof FenceGateBlock) return false;
        }
        return true;
    }

    @Override
    public boolean wall(int x, int z, int way) {
        Direction face = Direction.from2DDataValue(way).getOpposite();
        for (int up = 0; up < 2; up++) {
            BlockPos at = new BlockPos(x, y + up, z);
            if (!level.isLoaded(at)) return false;
            BlockState block = level.getBlockState(at);
            // Not a barrel, a furnace, a shelf: somebody works there.
            if (block.hasBlockEntity() || block.getBlock() instanceof DoorBlock || !block.isFaceSturdy(level, at, face)) return false;
        }
        return true;
    }

    @Override
    public boolean taken(int x, int z) {
        if (taken == null) {
            taken = new HashSet<>();
            for (NpcEntity other : level.getEntitiesOfClass(NpcEntity.class, new AABB(new BlockPos(x, y, z)).inflate(12, 8, 12))) {
                BedsideGear.Spot spot = other == self ? null : other.bedsideSpot();
                if (spot == null) continue;
                int floor = other.bedsideTile().getY();
                for (int[] tile : spot.tiles()) taken.add(new BlockPos(tile[0], floor, tile[1]));
            }
        }
        return taken.contains(new BlockPos(x, y, z));
    }

    @Override
    public boolean carpet(int x, int z) {
        return level.getBlockState(new BlockPos(x, y, z)).getBlock() instanceof CarpetBlock;
    }

    /** A sword, a tool or a bow: what is leaned somewhere. A thing only shown, a block or food is not. */
    static boolean leans(ItemStack stack) {
        return !stack.isEmpty() && !NpcEntity.isDisplayOnly(stack) && (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)
                || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)
                || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem);
    }
}
