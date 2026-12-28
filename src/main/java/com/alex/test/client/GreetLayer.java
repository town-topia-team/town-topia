package com.alex.test.client;

import com.alex.test.animation.GreetPose;
import com.alex.test.animation.HandBack;
import com.alex.test.animation.ShortMove;
import com.alex.test.entity.NpcEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;

import javax.annotation.Nullable;
import java.util.function.Function;

/**
 * Client: a greeting is meant for somebody who stands somewhere. Over its clip, which looks and waves straight ahead: the
 * chest turns to them where the body cannot come round (on a chair, on the way somewhere), a hand held out goes up or
 * down to their face, and the feet step while the body turns. The head is {@link TalkGaze}'s. Sums: {@link GreetPose}.
 */
public final class GreetLayer {

    /** From the feet to the shoulder, as a share of its height. */
    private static final double SHOULDER = 0.72;
    /** A foot comes up by bending the thigh forward and the knee back by so many degrees. */
    private static final float THIGH = 24f, KNEE = 44f;
    /** The wave of the talks: how much of the way its hand goes. */
    private static final float WAVE = 0.5f;

    private GreetLayer() {}

    /** Every tick of every villager, before its head: how far its chest is turned now, in degrees to its right. */
    static float tick(NpcEntity npc, @Nullable Entity who, @Nullable ShortMove move) {
        GreetPose pose = npc.greetPose();
        if (who == null) {
            // Nobody to greet: turning on the spot it steps all the same.
            float round = com.alex.test.animation.WalkBody.body && npc.standsStill() && npc.onGround() && npc.bodyIsItsOwn()
                    ? Mth.wrapDegrees(npc.yBodyRot - npc.yBodyRotO) : 0f;
            if (Math.abs(round) < 1f) round = 0f;
            if (pose.still() && round == 0f) return 0f;
            pose.tick(0f, 0f, round);
            return pose.chest;
        }
        float chest = 0f, arm = 0f, turned = 0f;
        float off = PlayerGlance.off(npc, who);
        boolean stands = npc.standsStill() && !npc.isPassenger();
        // Those that look round to a side turn the chest themselves.
        if (!stands && move != ShortMove.AWAY && (move == null || !move.is(ShortMove.Tag.SIDED)) && Math.abs(off) < 110f)
            chest = GreetPose.chestFor(off, !npc.isChairSeated() || npc.seemsAtTable());
        if (npc.isWaving() || move != null && (move.left > 0f || move.right > 0f))
            arm = PlayerGlance.up(npc, who, npc.getY() + npc.getBbHeight() * SHOULDER);
        if (stands && npc.onGround()) turned = Mth.wrapDegrees(npc.yBodyRot - npc.yBodyRotO);
        pose.tick(chest, arm, turned);
        return pose.chest;
    }

    /** Before {@link #apply}: a clip over the walk has been let go, and the arms glide into its swing ({@link HandBack}). */
    static void handBack(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        HandBack back = npc.handBack();
        double now = npc.tickCount + partialTick;
        boolean eases = back.on(now);
        if (!eases && !npc.liesOverWalk()) return;
        float walk = back.walk(now);
        for (int i = 0; i < HandBack.BONES.length; i++) {
            GeoBone bone = bones.apply(HandBack.BONES[i]);
            if (bone == null) return;
            int at = i * HandBack.EACH;
            if (eases) {
                float[] was = back.from;
                set(bone, new Quaternionf().rotationZYX(was[at + 2], was[at + 1], was[at]).slerp(turnOf(bone), walk));
                bone.setPosX(Mth.lerp(walk, was[at + 3], bone.getPosX()));
                bone.setPosY(Mth.lerp(walk, was[at + 4], bone.getPosY()));
                bone.setPosZ(Mth.lerp(walk, was[at + 5], bone.getPosZ()));
                bone.resetStateChanges();
            }
            float[] is = back.last;
            is[at] = bone.getRotX();
            is[at + 1] = bone.getRotY();
            is[at + 2] = bone.getRotZ();
            is[at + 3] = bone.getPosX();
            is[at + 4] = bone.getPosY();
            is[at + 5] = bone.getPosZ();
        }
        back.drawn(now);
    }

    /** After the clips have posed the bones, before the head ({@link VillagerGeoModel}). */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        GreetPose pose = npc.greetPose();
        if (pose.still()) return;
        float chest = Mth.lerp(partialTick, pose.chestBefore, pose.chest);
        GeoBone hips = bones.apply("hips");
        if (hips == null) return;
        if (chest != 0f) set(hips, new Quaternionf().rotationY(-chest * Mth.DEG_TO_RAD).mul(turnOf(hips)));
        float arm = Mth.lerp(partialTick, pose.armBefore, pose.arm);
        if (arm != 0f) {
            ShortMove move = npc.greetingMove();
            boolean mirrored = move != null && npc.greetsRight();
            float left = move == null ? npc.isWaving() ? WAVE : 0f : mirrored ? move.right : move.left;
            float right = move == null ? npc.isWaving() ? WAVE : 0f : mirrored ? move.left : move.right;
            lift(bones.apply("left_arm"), bones.apply("bone"), arm * left);
            lift(bones.apply("right_arm"), bones.apply("bone2"), arm * right);
        }
        float steps = Mth.lerp(partialTick, pose.stepsBefore, pose.steps);
        if (steps > 0f) {
            float phase = Mth.lerp(partialTick, pose.phaseBefore, pose.phase);
            step(bones.apply("left_leg"), bones.apply("left_shin"), steps * GreetPose.lift(phase, false));
            step(bones.apply("right_leg"), bones.apply("right_shin"), steps * GreetPose.lift(phase, true));
        }
    }

    /** An arm turned up about the line through both shoulders, as far as it is held out. */
    private static void lift(@Nullable GeoBone upper, @Nullable GeoBone fore, float up) {
        if (upper == null || fore == null || up == 0f) return;
        Quaternionf chest = new Quaternionf();
        for (GeoBone bone = upper.getParent(); bone != null; bone = bone.getParent()) chest.premul(turnOf(bone));
        Quaternionf inRoom = new Quaternionf(chest).mul(turnOf(upper));
        Vector3f hand = inRoom.transform(new Vector3f(0f, -4f, 0f));
        hand.add(new Quaternionf(inRoom).mul(turnOf(fore)).transform(new Vector3f(0f, -7f, 0f)));
        float raised = (float) Math.toDegrees(Math.acos(Mth.clamp(-hand.y / Math.max(0.1f, hand.length()), -1f, 1f)));
        up *= GreetPose.share(raised);
        if (up == 0f) return;
        set(upper, new Quaternionf(chest).conjugate().rotateX(up * Mth.DEG_TO_RAD).mul(inRoom));
    }

    private static void step(@Nullable GeoBone thigh, @Nullable GeoBone shin, float lift) {
        if (thigh == null || shin == null || lift <= 0f) return;
        thigh.setRotX(thigh.getRotX() + THIGH * lift * Mth.DEG_TO_RAD);
        shin.setRotX(shin.getRotX() - KNEE * lift * Mth.DEG_TO_RAD);
        thigh.resetStateChanges();
        shin.resetStateChanges();
    }

    private static void set(GeoBone bone, Quaternionf turn) {
        // Through a matrix: joml reads these angles wrongly from a quaternion.
        Vector3f angles = new Matrix3f().set(turn).getEulerAnglesZYX(new Vector3f());
        bone.setRotX(angles.x);
        bone.setRotY(angles.y);
        bone.setRotZ(angles.z);
        // Not the clip's doing (as TalkGaze): left marked, the next villager posed on this bone would keep the turn.
        bone.resetStateChanges();
    }

    /** How a bone is turned within the one it hangs on, the way GeckoLib turns it. */
    private static Quaternionf turnOf(GeoBone bone) {
        return new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
    }
}
