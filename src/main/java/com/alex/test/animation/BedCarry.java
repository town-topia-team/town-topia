package com.alex.test.animation;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.BedEdge;
import com.alex.test.village.brain.BedMoves;
import com.alex.test.village.brain.BedWays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Client: a villager getting into or out of its bed is never in one place in one picture and a block further on in the
 * next. The server moves it between the bed and the tile in one tick; the moves over the bed's edge ({@link BedEdge})
 * start and end in the very place the body lies in, and what is left is drawn on top, as {@link ChairArrival} does for
 * a chair, and eased out: a step to the middle of the tile, one block along the bed for a tile beside the pillow, and
 * the whole way through the air for a hop (a bed with no free tile at its side).
 */
public final class BedCarry {

    /** Out over the edge: while the legs swing, in ticks of the clip. In: turning round, then while the legs swing up. */
    private static final int OFF_FROM = 2, OFF_TO = 14, STEP_FROM = 4, STEP_TO = 17, SWING_FROM = 26, SWING_TO = 38;
    /** A child in: walking up to the bed before its hands are on it, then along the bed on hands and knees. */
    private static final int KID_STEP_FROM = 1, KID_STEP_TO = 9, KID_CRAWL_FROM = 23, KID_CRAWL_TO = 36;
    /** The same under a low bunk; and out of the bed backwards on its tummy: while it turns over and slides. */
    private static final int KID_LOW_FROM = 19, KID_LOW_TO = 34, TUMMY_FROM = 4, TUMMY_TO = 22;
    /** Into a low bunk: sliding in flat under the block. */
    private static final int SLIDE_IN_FROM = 20, SLIDE_IN_TO = 32;
    /** The hop: from the top of it to the feet on the floor (bed_up), or the seat on the mattress (bed_in); and sliding out from under a low bunk. */
    private static final int HOP = 5, SLIDE = 9;
    /** Further than this between the two, in blocks, was no hop: it is drawn where it is. */
    private static final double REACH = 2.6;

    private enum Way { NONE, OFF, ON, HOP, SLIDE }

    private Way way = Way.NONE;
    /** The first picture's moment: the clip starts with it as well. NaN: not drawn yet. */
    private double began = Double.NaN;
    private Vec3 first = Vec3.ZERO, second = Vec3.ZERO;
    private boolean low, child, tummy;

    /** The bed it lies in or lay in last: its head block, and the way from its foot to its head. */
    @Nullable private BlockPos bed;
    private Direction toPillow = Direction.NORTH;

    /** It lies in this bed. */
    public void lies(NpcEntity npc, BlockPos head) {
        if (head.equals(bed)) return;
        bed = null;
        BlockState there = npc.level().getBlockState(head);
        if (!(there.getBlock() instanceof BedBlock) || !there.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
        bed = head.immutable();
        toPillow = there.getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    /**
     * A new state has arrived and the body has been put where the server has it.
     *
     * @param was      where it was a tick ago
     * @param lay      it lay in its bed until this very tick
     * @param size     how big it is drawn
     * @param how      which way it gets over the edge; null: it does not
     */
    public void state(NpcEntity npc, VillagerAnimationState state, Vec3 was, boolean lay, double size, @Nullable BedWays.Way how) {
        tummy = how == BedWays.Way.KID_TUMMY;
        way = Way.NONE;
        began = Double.NaN;
        first = second = Vec3.ZERO;
        BedEdge edge = state.bedEdge();
        child = size < 1;
        if (state.isBedOn() && edge != null) {
            if (!findBedAhead(npc)) return;
            Vec3 at = npc.position();
            Vec3 gap = vec(edge.gap(bed.getX(), bed.getY(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(), at.x, at.y, at.z));
            // The part of the way that goes along the bed, whole blocks of it, waits until it sits on the mattress.
            int along = edge == BedEdge.FOOT ? 0 : (int) Math.round(-gap.x * toPillow.getStepX() - gap.z * toPillow.getStepZ());
            second = new Vec3(-toPillow.getStepX() * along, gap.y, -toPillow.getStepZ() * along);
            first = gap.subtract(second);
            low = state.isBedOnLow();
            way = gap.length() > REACH ? Way.NONE : Way.ON;
        } else if (bed != null && lay && state.isBedUp()) {
            Vec3 at = npc.position();
            boolean low = state == VillagerAnimationState.BED_UP_LOW;
            first = vec(edge != null
                    ? edge.gap(bed.getX(), bed.getY(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(), at.x, at.y, at.z)
                    : BedEdge.hop(bed.getX(), bed.getY(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(), at.x, at.y, at.z, size, low));
            way = first.length() > REACH ? Way.NONE : edge != null ? Way.OFF : low ? Way.SLIDE : Way.HOP;
        } else if (bed != null && state == VillagerAnimationState.BED_IN && npc.isSleeping()) {
            first = vec(BedEdge.hop(bed.getX(), bed.getY(), bed.getZ(), toPillow.getStepX(), toPillow.getStepZ(),
                    was.x, was.y, was.z, size, false)).scale(-1);
            way = first.length() > REACH ? Way.NONE : Way.HOP;
        }
    }

    /** It was getting in over the edge until now. */
    public boolean gettingIn() {
        return way == Way.ON;
    }

    /** The bed it stands before, looking at it. */
    private boolean findBedAhead(NpcEntity npc) {
        BlockPos ahead = npc.blockPosition().relative(Direction.fromYRot(npc.getYRot()));
        for (BlockPos at : new BlockPos[]{ahead, ahead.below(), ahead.above()}) {
            BlockState there = npc.level().getBlockState(at);
            if (!(there.getBlock() instanceof BedBlock) || !there.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) continue;
            Direction facing = there.getValue(BlockStateProperties.HORIZONTAL_FACING);
            bed = null;
            lies(npc, there.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD ? at : at.relative(facing));
            return bed != null;
        }
        return false;
    }

    /** How far from its place it is drawn now; null: not at all, which is nearly always. {@code now} = its age in ticks. */
    @Nullable
    public Vec3 shift(double now) {
        if (way == Way.NONE) return null;
        if (Double.isNaN(began)) began = now;
        double t = now - began;
        return switch (way) {
            case OFF -> tummy ? left(t, first.scale(1 - ease(t, TUMMY_FROM, TUMMY_TO)), TUMMY_TO)
                    : left(t, first.scale(1 - ease(t, OFF_FROM, OFF_TO)), OFF_TO);
            case SLIDE -> left(t, first.scale(1 - ease(t, 0, SLIDE)), SLIDE);
            // Through the air at an even pace.
            case HOP -> left(t, first.scale(1 - Mth.clamp(t / HOP, 0, 1)), HOP);
            // Held to the end: the body then lies in the bed, in that very place, and the state is another one.
            case ON -> child
                    ? first.scale(ease(t - BedMoves.ON_BLEND, KID_STEP_FROM, KID_STEP_TO))
                            .add(second.scale(ease(t - BedMoves.ON_BLEND, low ? KID_LOW_FROM : KID_CRAWL_FROM, low ? KID_LOW_TO : KID_CRAWL_TO)))
                    : first.scale(ease(t - BedMoves.ON_BLEND, STEP_FROM, STEP_TO))
                            .add(second.scale(ease(t - BedMoves.ON_BLEND, low ? SLIDE_IN_FROM : SWING_FROM, low ? SLIDE_IN_TO : SWING_TO)));
            case NONE -> null;
        };
    }

    @Nullable
    private Vec3 left(double t, Vec3 shift, int ends) {
        if (t < ends) return shift;
        way = Way.NONE;
        return null;
    }

    private static double ease(double t, int from, int to) {
        double u = Mth.clamp((t - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static Vec3 vec(double[] xyz) {
        return new Vec3(xyz[0], xyz[1], xyz[2]);
    }
}
