package com.alex.test.ui.screen;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import javax.annotation.Nullable;
import java.util.Collection;

/** A bed in the 3D view of a room, in the dye of what it is and with its number on it (12-29; the Town Hall and the rooms with beds). */
final class BedModel {
    private static final double HEIGHT = 0.5625;

    private BedModel() {}

    /**
     * The whole bed with {@code head} as its target. One that is gone is shown where it stood, toward the {@code floor} beside it;
     * {@code color}: of the flat box where there is no world to draw from.
     */
    static void add(RoomSchematicView view, @Nullable ClientLevel world, BlockPos head, @Nullable BlockPos foot, DyeColor dye, int color,
                    String number, Collection<BlockPos> floor) {
        BlockState headState = null, footState = null;
        if (world != null) {
            BlockState there = world.getBlockState(head);
            if (there.getBlock() instanceof BedBlock && there.getValue(BedBlock.PART) == BedPart.HEAD) {
                headState = there;
                BlockState other = foot == null ? null : world.getBlockState(foot);
                footState = other != null && other.getBlock() instanceof BedBlock ? other : null;
            } else {
                Direction open = null;
                for (Direction side : Direction.Plane.HORIZONTAL) if (open == null && floor.contains(head.relative(side))) open = side;
                BlockState base = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, open == null ? Direction.NORTH : open.getOpposite());
                headState = base.setValue(BedBlock.PART, BedPart.HEAD);
                foot = open == null ? null : head.relative(open);
                footState = open == null ? null : base.setValue(BedBlock.PART, BedPart.FOOT);
            }
        }
        BlockPos other = foot != null && (world == null || footState != null) ? foot : head;
        double x0 = Math.min(head.getX(), other.getX()), x1 = Math.max(head.getX(), other.getX()) + 1;
        double z0 = Math.min(head.getZ(), other.getZ()), z1 = Math.max(head.getZ(), other.getZ()) + 1, y = head.getY();
        if (headState == null) {
            view.addBox(x0 + 0.03, y, z0 + 0.03, x1 - 0.03, y + HEIGHT, z1 - 0.03, color, head, number, 0, true);
            return;
        }
        view.addStandIn(head, standIn(world, head, headState, dye), head);
        if (footState != null) view.addStandIn(foot, standIn(world, foot, footState, dye), head);
        view.addBox(x0, y, z0, x1, y + HEIGHT, z1, 0, head, number, 0, false);
        view.addShadowFootprint(x0, y, z0, x1, z1);
    }

    private static BedBlockEntity standIn(ClientLevel world, BlockPos pos, BlockState state, DyeColor dye) {
        BedBlockEntity stand = new BedBlockEntity(pos, state, dye);
        stand.setLevel(world);
        return stand;
    }
}
