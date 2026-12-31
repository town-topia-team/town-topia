package com.alex.test.client;

import com.alex.test.animation.ClimbBody;
import com.alex.test.animation.ClimbState;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.Hatches;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.cache.object.GeoBone;

import javax.annotation.Nullable;
import java.util.function.Function;

/**
 * Client: a villager on a ladder climbs it, hand over hand, whatever clip plays under it. Reads the ladder from the world and
 * his height, so the server sends nothing for it. The sums are {@link ClimbBody}'s, what is carried from tick to tick
 * {@link ClimbState}'s; {@code tools/climb} films both.
 */
public final class ClimbLayer {

    /** Further off nobody sees hands on rungs. */
    private static final double SEEN = 64;
    /** So far over the last rung's block his feet are still at the ladder: he steps off its top. */
    private static final double OVER_TOP = 0.35;
    /** So many blocks over him his hands can want a rung. */
    private static final int REACH = 3;
    /** Under his arm a block is as big as in a player's hand (thirdperson_righthand of block/block). */
    private static final float BLOCK = 0.375f;
    /** Where it is held: over his feet, to his left, px. */
    private static final float[] UNDER_ARM = {-7.5f, 14f, -2f};

    private static final ClimbState.Tick TICK = new ClimbState.Tick();
    private static final ClimbBody.In IN = new ClimbBody.In();
    private static final ClimbBody.Out OUT = new ClimbBody.Out();
    private static final String[][] LIMBS = {{"left_arm", "bone", "left_leg", "left_shin"}, {"right_arm", "bone2", "right_leg", "right_shin"}};
    private static final float[] TURN = new float[3];

    private ClimbLayer() {}

    /** Every tick of every villager. */
    public static void tick(NpcEntity npc) {
        ClimbState state = npc.climbState();
        boolean may = ClimbBody.on && npc.usesBaseVillagerRig() && npc.isAlive() && !npc.isSleeping() && !npc.isPassenger() && !npc.isInWaterOrBubble()
                && npc.downSeconds() == 0 && !npc.isPreviewingAnimation() && npc.getMocapClip() == 0 && !npc.getAnimation().isInBed();
        // Nearly everybody, nearly always.
        if (state.idle() && (!may || npc.onGround())) {
            state.walks(npc.getX(), npc.getY(), npc.getZ(), npc.yBodyRot);
            return;
        }
        if (!may || Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(npc.position()) > SEEN * SEEN) {
            state.forget();
            return;
        }
        ClimbState.Tick t = TICK;
        t.x = npc.getX();
        t.y = npc.getY();
        t.z = npc.getZ();
        t.yaw = npc.yBodyRot;
        t.onGround = npc.onGround() || stands(npc);
        t.ladder = t.onGround ? null : ladderAt(npc);
        t.broken = t.ladder == null && gone(npc.level(), state.held());
        t.busy = busy(npc);
        t.load = npc.builderCarryShown(0f) > 0f; // not while he hurries: no block is drawn then
        t.hurt = npc.hurtTime > 4;
        state.tick(t);
    }

    /** Client: something else has his right arm: a fight, a meal, a job. */
    public static boolean busy(NpcEntity npc) {
        VillagerAnimationState does = npc.getAnimation();
        return does != VillagerAnimationState.IDLE && does != VillagerAnimationState.WALK || npc.isCombatReady() || npc.showsShieldUp()
                || npc.registeredAnimation() != null;
    }

    // ------------------------------------------------------------------ the ladder

    /** Something solid right under the middle of his feet. One who just came into view is told only seconds later that he stands. */
    private static boolean stands(NpcEntity npc) {
        BlockPos at = BlockPos.containing(npc.getX(), npc.getY() - 0.01, npc.getZ());
        return shut(npc.level(), at)
                && Math.abs(at.getY() + npc.level().getBlockState(at).getCollisionShape(npc.level(), at).bounds().maxY - npc.getY()) < 0.01;
    }

    @Nullable
    private static ClimbState.Ladder ladderAt(NpcEntity npc) {
        Level level = npc.level();
        BlockPos feet = npc.blockPosition(), base = feet;
        BlockState state = level.getBlockState(feet);
        if (!(state.getBlock() instanceof LadderBlock)) {
            // In the open hatch at its top, or just out of its top block.
            boolean hatch = Hatches.isOverLadder(level, feet);
            if (!hatch && npc.getY() - feet.getY() > OVER_TOP) return null;
            base = feet.below();
            state = level.getBlockState(base);
            if (!(state.getBlock() instanceof LadderBlock)) return null;
        }
        Direction wall = state.getValue(LadderBlock.FACING).getOpposite();
        ClimbState.Ladder ladder = new ClimbState.Ladder();
        ladder.at(wall.getStepX(), wall.getStepZ(), base.getX(), base.getZ());
        ladder.x = base.getX();
        ladder.y = base.getY();
        ladder.z = base.getZ();
        Direction right = wall.getClockWise();
        if (same(level, base.relative(right), state)) ladder.to += 16;
        if (same(level, base.relative(right.getOpposite()), state)) ladder.from -= 16;

        int top = base.getY(), low = base.getY();
        while (top < base.getY() + REACH && same(level, base.atY(top + 1), state)) top++;
        while (low > base.getY() - 2 && same(level, base.atY(low - 1), state)) low--;
        // An open hatch over it: its plate goes on where the rungs end.
        if (top < base.getY() + REACH && Hatches.isOverLadder(level, base.atY(top + 1)) && !shut(level, base.atY(top + 1))) top++;
        ladder.low = low * 16 + ClimbBody.FIRST;
        ladder.high = top * 16 + 16 - ClimbBody.FIRST;
        BlockPos over = base.atY(top + 1), edge = base.atY(top).relative(wall);
        ladder.open = top < base.getY() + REACH && !shut(level, over) && !full(level, edge.above()) && !full(level, edge.above(2)) && full(level, edge);
        for (int y = base.getY() + 1; y <= base.getY() + REACH; y++) {
            BlockPos at = base.atY(y);
            if (!shut(level, at)) continue;
            double under = (y + level.getBlockState(at).getCollisionShape(level, at).bounds().minY) * 16;
            if (under > npc.getY() * 16 + 20 && under < npc.getY() * 16 + 36) ladder.lid = under;
            break;
        }
        return ladder;
    }

    private static boolean same(Level level, BlockPos at, BlockState ladder) {
        BlockState state = level.getBlockState(at);
        return state.getBlock() instanceof LadderBlock && state.getValue(LadderBlock.FACING) == ladder.getValue(LadderBlock.FACING);
    }

    /** Something in the middle of the block: a shut hatch, a ceiling. Not a ladder's or an open hatch's plate at its side. */
    private static boolean shut(Level level, BlockPos at) {
        VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
        if (shape.isEmpty()) return false;
        AABB box = shape.bounds();
        return box.minX < 0.45 && box.maxX > 0.55 && box.minZ < 0.45 && box.maxZ > 0.55;
    }

    private static boolean full(Level level, BlockPos at) {
        return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    /** The ladder he held has been taken away under his hands. */
    private static boolean gone(Level level, @Nullable ClimbState.Ladder held) {
        return held != null && !(level.getBlockState(new BlockPos(held.x, held.y, held.z)).getBlock() instanceof LadderBlock);
    }

    // ------------------------------------------------------------------ the bones

    /** After the clips and what lies over the walk, before the head's looks ({@link VillagerGeoModel}). */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        ClimbState state = npc.climbState();
        if (state.idle()) return;
        Vec3 at = npc.getPosition(partialTick);
        float size = npc.getProfession() == Profession.CHILD ? NpcGeoRenderer.CHILD_SCALE : 1f;
        if (!state.frame(partialTick, at.x, at.y, at.z, size, (npc.tickCount + partialTick) / 20.0, npc.getUUID().hashCode() & 0xFFFF, IN)) return;
        ClimbBody.Out o = OUT;
        ClimbBody.pose(IN, o);
        GeoBone body = bones.apply("body");
        if (body == null) return;
        body.setPosX(Mth.lerp(o.body, body.getPosX(), -o.bodyX));
        body.setPosY(Mth.lerp(o.body, body.getPosY(), o.bodyY));
        body.setPosZ(Mth.lerp(o.body, body.getPosZ(), o.bodyZ));
        body.setRotY(body.getRotY() + o.bodyTurn);
        body.resetStateChanges();
        blend(bones.apply("hips"), o.hips, o.body);
        blend(bones.apply("head"), o.look, o.head);
        for (int k = 0; k < 2; k++) {
            blend(bones.apply(LIMBS[k][0]), o.arm[k], o.armOn[k]);
            blend(bones.apply(LIMBS[k][1]), ClimbBody.fold(o.elbow[k]), o.armOn[k]);
            blend(bones.apply(LIMBS[k][2]), o.leg[k], o.legOn[k]);
            blend(bones.apply(LIMBS[k][3]), ClimbBody.fold(o.knee[k]), o.legOn[k]);
        }
        if (IN.load > 0f) underArm(bones.apply("pick_item"), o, IN.load * o.body);
    }

    /** The block he carries ({@link BuilderProps} draws it at this bone), from before his chest to under his arm. */
    private static void underArm(@Nullable GeoBone thing, ClimbBody.Out o, float share) {
        // At rest nothing is drawn there.
        if (thing == null || thing.getScaleY() == 1f && thing.getPosX() == 0f && thing.getPosY() == 0f && thing.getPosZ() == 0f) return;
        float[] at = UNDER_ARM.clone();
        ClimbBody.onChest(o, at);
        thing.setPosX(Mth.lerp(share, thing.getPosX(), -at[0]));
        thing.setPosY(Mth.lerp(share, thing.getPosY(), at[1]));
        thing.setPosZ(Mth.lerp(share, thing.getPosZ(), at[2]));
        thing.setScaleX(Mth.lerp(share, thing.getScaleX(), BLOCK));
        thing.setScaleY(Mth.lerp(share, thing.getScaleY(), BLOCK));
        thing.setScaleZ(Mth.lerp(share, thing.getScaleZ(), BLOCK));
        blend(thing, o.hips, share);
        thing.resetStateChanges();
    }

    private static void blend(@Nullable GeoBone bone, float[] to, float share) {
        if (bone == null || share <= 0f) return;
        TURN[0] = bone.getRotX();
        TURN[1] = bone.getRotY();
        TURN[2] = bone.getRotZ();
        ClimbBody.blend(TURN, to, share);
        bone.setRotX(TURN[0]);
        bone.setRotY(TURN[1]);
        bone.setRotZ(TURN[2]);
        // Not the clip's doing (as TalkGaze): left marked, the next villager posed on this bone would keep the turn.
        bone.resetStateChanges();
    }
}
