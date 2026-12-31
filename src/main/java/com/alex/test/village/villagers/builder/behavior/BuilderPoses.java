package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.animation.BuilderMove;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The Builder's body while he works (tools/builder, server side): starts the move that fits the cell
 * ({@link BuilderMove}), turns him to it, goes down on the knee and up again in between, and plays the moments around the
 * work (reading the plan, a knock on a wall, standing back). {@link BuildSiteWork} decides what is built and when; nothing
 * here places a block. The client draws the block he handles from {@link NpcEntity#getBuildLoad}.
 *
 * <p>Whether he kneels is read off his animation, never kept here: a pause or an interrupt ends the clip by itself
 * ({@link VillagerAnimationState#getDuration}), and then he simply goes down again.
 */
final class BuilderPoses {
    /**
     * A clip that does not follow on from another of his own eases in over 4 ticks instead of 1 (NpcEntity), so it plays
     * this much faster: the block is in its cell on the same tick either way.
     */
    private static final float FIRST_SPEED = 1.16f;
    /** The ticks of builder_stand_up after which he is up and may walk off; the rest is a look at the row. */
    private static final int UP_TICKS = 14;
    /** Most he turns, and shuffles toward the middle of his tile, in a tick. */
    private static final float TURN = 30f;
    private static final double SHUFFLE = 0.06;
    /** Near enough to the middle of his tile to start; the step there: its pace, and how long he tries. */
    private static final double NEAR = 0.3, STEP_SPEED = 0.45;
    private static final int STEP_TICKS = 25;
    /** When his knuckles meet the wall in builder_knock (0.75, 0.95 and 1.35 s), after the 4 ticks it takes to blend in. */
    private static final int[] RAPS = {19, 23, 31};

    /** The clips of a block and a dig are made for this many ticks; quicker or slower hands play them so much faster. */
    private static final float MADE_FOR = 20f;

    /** Poses waiting for the one that plays now. */
    private final Deque<VillagerAnimationState> then = new ArrayDeque<>();
    /** Ticks the pose playing now still needs before anything else may happen. */
    private int busy;
    /** The clip of the block or dig being worked on, to notice when something else took it away. */
    @Nullable private VillagerAnimationState working;
    private boolean startedAgain;
    /** How much faster than they were made his clips of a block play ({@link #pace}). */
    private float pace = 1f;
    /** Ticks this block needs longer than its clip, for a long throw; and whether it is his tool that he throws. */
    private int extra;
    private boolean toolOut, comingBack;
    private float yaw;
    @Nullable private BlockPos stand;
    /** Off the middle of that tile, toward a small thing his hand would not quite reach from there. */
    private double leanX, leanZ;
    private boolean otherSide;
    private int stepping;
    /** The block he knocks on, until the last rap; which rap is next, and the ticks since he began. */
    @Nullable private BlockPos rapping;
    private int raps, rapTick;

    /** A pose is playing that has to end before he may do anything else. */
    boolean isBusy() {
        return busy > 0;
    }

    /** True while a pose has to play out first (going down, getting up, reading the plan). Call once a tick. */
    boolean busy(NpcEntity npc) {
        if (busy <= 0) return false;
        hold(npc);
        if (rapping != null && ++rapTick >= RAPS[raps]) {
            BlockState wall = npc.level().getBlockState(rapping);
            npc.level().playSound(null, rapping, wall.getSoundType(npc.level(), rapping, npc).getHitSound(), SoundSource.NEUTRAL,
                    0.5f, 1.05f + npc.getRandom().nextFloat() * 0.1f);
            if (++raps == RAPS.length) rapping = null;
        }
        if (--busy == 0) {
            if (comingBack) {
                comingBack = false;
                npc.setBuildLoad(null, null);
            }
            VillagerAnimationState next = then.poll();
            if (next != null) play(npc, next);
        }
        return true;
    }

    static boolean kneeling(NpcEntity npc) {
        return npc.getAnimation().isBuilderKneeling();
    }

    /**
     * The last step onto the middle of the tile he walked to: a walk can end most of a block short of it, and down on his
     * knee he would slide there, or kneel over the edge of a hole. True while he still takes it.
     */
    boolean stepIn(NpcEntity npc, BlockPos spot) {
        double dx = spot.getX() + 0.5 - npc.getX(), dz = spot.getZ() + 0.5 - npc.getZ();
        if (dx * dx + dz * dz <= NEAR * NEAR || ++stepping > STEP_TICKS) {
            stepping = 0;
            return false;
        }
        npc.getMoveControl().setWantedPosition(spot.getX() + 0.5, npc.getY(), spot.getZ() + 0.5, STEP_SPEED);
        return true;
    }

    /** Turned to a block he digs with the old swing (that swing is not one of these moves). */
    void face(NpcEntity npc, BlockPos pos) {
        double dx = pos.getX() + 0.5 - npc.getX(), dz = pos.getZ() + 0.5 - npc.getZ();
        if (dx * dx + dz * dz < 0.5) return;
        float to = BuilderMove.yawTo(dx, dz), now = Mth.approachDegrees(npc.getYRot(), to, TURN);
        npc.setYRot(now);
        npc.setYBodyRot(Mth.approachDegrees(npc.yBodyRot, to, TURN));
    }

    /** The next block takes him this many ticks: its clip keeps step, and with it the block the client draws in his hands. */
    void pace(int ticks) {
        pace = MADE_FOR / ticks;
    }

    /** Starts putting {@code wanted} into {@code pos}; false when he has to get down or up first ({@link #busy}). */
    boolean place(NpcEntity npc, BlockPos pos, BlockState wanted) {
        BlockPos feet = NavGraph.feetCell(npc);
        BuilderMove.Pick pick = BuilderMove.pick(pos.getX() - feet.getX(), pos.getY() - feet.getY(), pos.getZ() - feet.getZ(),
                small(npc.level(), pos, wanted), tall(wanted), otherSide, npc.getYRot());
        yaw = pick.yaw();
        stand = feet;
        if (!changeKnee(npc, pick.move().kneels())) return false;
        otherSide = !otherSide;
        npc.setBuildLoad(wanted, pos);
        lean(npc.level(), pick, pos, wanted);
        work(npc, pick.move().state);
        extra = extraFor(pick.move(), pos);
        return true;
    }

    private int extraFor(BuilderMove move, BlockPos pos) {
        return move.isThrow() ? BuilderMove.flightExtra(pos.getX() - stand.getX(), pos.getY() - stand.getY(),
                pos.getZ() - stand.getZ()) : 0;
    }

    /** Ticks the block being worked on needs on top of the usual ones: a long throw is still in the air. */
    int extra() {
        return extra;
    }

    /**
     * Throws the tool in his hand at a block it would not reach: it breaks when the tool meets it, then {@link #comeBack}.
     * False when he has to get up first. The cell without a load tells the client it is the tool (client BuilderThrow).
     */
    boolean throwTool(NpcEntity npc, BlockPos pos) {
        BlockPos feet = NavGraph.feetCell(npc);
        BuilderMove.Pick pick = BuilderMove.pick(pos.getX() - feet.getX(), pos.getY() - feet.getY(), pos.getZ() - feet.getZ(),
                false, false, otherSide, npc.getYRot());
        yaw = pick.yaw();
        stand = feet;
        if (!changeKnee(npc, false)) return false;
        otherSide = !otherSide;
        npc.setBuildLoad(null, pos);
        work(npc, pick.move().state);
        extra = extraFor(pick.move(), pos);
        toolOut = true;
        return true;
    }

    boolean toolOut() {
        return toolOut;
    }

    /** Ticks from the moment the block breaks until the tool is back and his arm is down again. */
    int comeBackTicks() {
        return BuilderMove.backTicks(extra) + 7;
    }

    /** The thrown tool has done its work: he waits for it and catches it before anything else. */
    void comeBack() {
        working = null;
        toolOut = false;
        comingBack = true;
        busy = comeBackTicks();
    }

    /** One hand has no block to push over: a wall torch hangs at the far side of its cell, so he stands that bit nearer. */
    private void lean(Level level, BuilderMove.Pick pick, BlockPos pos, BlockState wanted) {
        leanX = leanZ = 0;
        if (!pick.move().oneHand()) return;
        VoxelShape shape = wanted.getShape(level, pos);
        Vec3 heart = shape.isEmpty() ? new Vec3(0.5, 0.5, 0.5) : shape.bounds().getCenter();
        double a = Math.toRadians(pick.yaw()), x = -Math.sin(a), z = Math.cos(a);
        double ahead = (pos.getX() + heart.x - stand.getX() - 0.5) * x + (pos.getZ() + heart.z - stand.getZ() - 0.5) * z
                - pick.move().forward / 16.0;
        // Never out of his tile, nor into a cell that is about to hold something solid (0.2 is its very edge).
        double most = wanted.getCollisionShape(level, pos).isEmpty() ? 0.42 : 0.18;
        leanX = Mth.clamp(x * ahead, -most, most);
        leanZ = Mth.clamp(z * ahead, -most, most);
    }

    /** Starts breaking a block over his head; false when he has to get up first. */
    boolean digUp(NpcEntity npc, BlockPos pos) {
        BlockPos feet = NavGraph.feetCell(npc);
        int dx = pos.getX() - feet.getX(), dz = pos.getZ() - feet.getZ();
        yaw = dx == 0 && dz == 0 ? npc.getYRot() : BuilderMove.yawTo(dx, dz);
        stand = feet;
        if (!changeKnee(npc, false)) return false;
        npc.setBuildLoad(null, null);
        work(npc, VillagerAnimationState.BUILDER_DIG_UP);
        extra = 0;
        return true;
    }

    /** Up from the knee before anything that is not one of these moves; true when he has to get up first. */
    boolean getUp(NpcEntity npc) {
        return !changeKnee(npc, false);
    }

    /**
     * Every tick of a block or dig: turned to it, on the middle of his tile. True when the clip was taken away (he was
     * spoken to) and has just been started once more, so the block has to start over too.
     */
    boolean holdWork(NpcEntity npc) {
        hold(npc);
        if (working == null || startedAgain || npc.getAnimation() == working) return false;
        // From the knee he would have to go down again: that is the next look's business, this block goes in as it is.
        startedAgain = true;
        if (working.isBuilderKneeling()) return false;
        npc.startWorkAnimation(working, FIRST_SPEED * pace);
        return true;
    }

    /** The block is in, or came to nothing: the clip plays out by itself, unless his next move follows on. */
    void done(NpcEntity npc) {
        working = null;
        npc.setBuildLoad(null, null);      // kept, it would come back into his arms once the clip runs out
    }

    /** Walks off with what he will build with in his arms (the carry walk is the client's, NpcEntity). */
    void carry(NpcEntity npc, BlockState load, BlockPos pos) {
        stepping = 0;
        npc.setBuildLoad(load, pos);
    }

    /**
     * Nothing more to put in place for now: up from the knee, arms down. True while that (or a pose already asked for)
     * still has to play.
     */
    boolean finish(NpcEntity npc, boolean carrying) {
        working = null;
        if (!carrying) npc.setBuildLoad(null, null);
        if (busy > 0) return true;
        if (!changeKnee(npc, false)) return true;
        if (npc.getAnimation().isBuilderWork()) npc.setAnimation(VillagerAnimationState.IDLE);
        return false;
    }

    /** Interrupted: whatever plays ends now, whatever he holds is gone. */
    void drop(NpcEntity npc) {
        then.clear();
        busy = 0;
        stepping = 0;
        rapping = null;
        working = null;
        extra = 0;
        toolOut = comingBack = false;
        npc.setBuildLoad(null, null);
        if (npc.getAnimation().isBuilderWork()) npc.setAnimation(VillagerAnimationState.IDLE);
    }

    /** Reads the plan or stands back from the finished build, facing {@code middle}; up from the knee first. */
    void moment(NpcEntity npc, VillagerAnimationState pose, Vec3 middle) {
        working = null;
        npc.setBuildLoad(null, null);
        stand = NavGraph.feetCell(npc);
        double dx = middle.x - npc.getX(), dz = middle.z - npc.getZ();
        yaw = dx * dx + dz * dz < 1 ? npc.getYRot() : BuilderMove.yawTo(dx, dz);
        if (changeKnee(npc, false)) play(npc, pose);
        else then.add(pose);
    }

    /**
     * The wall beside where he stands, two blocks high, the one nearest to the way he faces: its block at his feet's height.
     * Null for none, and in a doorway.
     */
    @Nullable
    static BlockPos wallBeside(NpcEntity npc) {
        Level level = npc.level();
        BlockPos feet = NavGraph.feetCell(npc);
        if (level.getBlockState(feet).getBlock() instanceof DoorBlock) return null;
        BlockPos best = null;
        float least = Float.MAX_VALUE;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos low = feet.relative(side), high = low.above();
            if (!level.getBlockState(low).isCollisionShapeFullBlock(level, low)
                    || !level.getBlockState(high).isCollisionShapeFullBlock(level, high)) continue;
            float turn = Mth.degreesDifferenceAbs(npc.getYRot(), side.toYRot());
            if (turn < least) {
                least = turn;
                best = low;
            }
        }
        return best;
    }

    /** A knock on the wall beside him; {@code wall} is the wall's block at his feet's height. */
    void knock(NpcEntity npc, BlockPos wall) {
        stand = NavGraph.feetCell(npc);
        leanX = leanZ = 0;
        yaw = BuilderMove.yawTo(wall.getX() - stand.getX(), wall.getZ() - stand.getZ());
        play(npc, VillagerAnimationState.BUILDER_KNOCK);
        rapping = wall.above();
        raps = rapTick = 0;
    }

    // =========================================================================

    /** True when he already is as asked; else starts going down or getting up. */
    private boolean changeKnee(NpcEntity npc, boolean down) {
        leanX = leanZ = 0;
        if (kneeling(npc) == down) return true;
        play(npc, down ? VillagerAnimationState.BUILDER_KNEEL_DOWN : VillagerAnimationState.BUILDER_STAND_UP);
        return false;
    }

    private void play(NpcEntity npc, VillagerAnimationState pose) {
        boolean follows = npc.getAnimation().builderLeadsOn();
        npc.startWorkAnimation(pose, 1f);
        busy = (pose == VillagerAnimationState.BUILDER_STAND_UP ? UP_TICKS : VillagerAnimationState.cycleTicks(pose))
                + (follows ? 1 : 4);
    }

    private void work(NpcEntity npc, VillagerAnimationState pose) {
        float speed = npc.getAnimation().builderLeadsOn() ? 1f : FIRST_SPEED;
        working = pose;
        startedAgain = false;
        toolOut = comingBack = false;
        npc.startWorkAnimation(pose, speed * pace);
    }

    /** Turned to his work, and off the edge of his tile: beside a cell he would otherwise stand in it a little. */
    private void hold(NpcEntity npc) {
        float now = Mth.approachDegrees(npc.getYRot(), yaw, TURN);
        npc.setYRot(now);
        npc.setYBodyRot(Mth.approachDegrees(npc.yBodyRot, yaw, TURN));
        npc.setYHeadRot(now);
        if (stand == null || !npc.onGround() || !NavGraph.feetCell(npc).equals(stand)) return;
        double dx = stand.getX() + 0.5 + leanX - npc.getX(), dz = stand.getZ() + 0.5 + leanZ - npc.getZ();
        double off = Math.sqrt(dx * dx + dz * dz);
        if (off < 0.02) return;
        double step = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3(dx * step, 0, dz * step));
    }

    /** A thing for one hand: a torch, a lantern, a flower, a button; not a pane, a carpet or a fence post. */
    static boolean small(Level level, BlockPos pos, BlockState state) {
        VoxelShape shape = state.getShape(level, pos);
        if (shape.isEmpty()) return state.getCollisionShape(level, pos).isEmpty();
        AABB box = shape.bounds();
        double wide = Math.max(box.getXsize(), box.getZsize());
        if (tall(state)) return false;
        return wide <= 0.65 && box.getYsize() <= 0.8
                || wide <= 0.85 && state.getCollisionShape(level, pos).isEmpty();
    }

    /** The lower half of a door or a tall plant: both halves go in at once. */
    static boolean tall(BlockState state) {
        return state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }
}
