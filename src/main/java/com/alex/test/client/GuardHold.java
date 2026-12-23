package com.alex.test.client;

import com.alex.test.animation.AnimationBlend;
import com.alex.test.animation.FastController;
import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.cache.object.GeoBone;
import com.eliotlash.mclib.math.IValue;

import javax.annotation.Nullable;
import java.util.List;
import java.util.WeakHashMap;

/**
 * Where a guard's or captain's sword sits in the fist, and the shield on the arm (12-22). The guard's own clips
 * (guard.animation.json, tools/guard) key both, on the boxless bone {@code axe_hold} and on {@code shield}; under any other
 * clip they are carried: the sword across the fist as a player holds his, the shield lowered beside the leg.
 *
 * <p>Going from one to the other, or from one clip to the next, the thing turns in the hand about ONE axis, from what was last
 * drawn to where the next clip starts, over that clip's own blend in, so it moves with the arm. GeckoLib blends the three keyed
 * angles one by one instead, and a sword half a turn away wobbled round in the fist.
 */
final class GuardHold {

    /**
     * The sword's place; carried, it lies across the fist with the handle's middle in the palm, as in a player's hand: the blade
     * leaves on the forearm's front, 62 degrees off its line, so on a hanging arm it points ahead about level and swings with the
     * arm. (Before 12-22 it stuck out of the end of the arm.) Solved by tools/guard, {@code GuardStage.carryHold(62, 8)}.
     */
    static final GuardHold SWORD = new GuardHold("axe_hold", new Vector3f(-0.016f, -1.798f, 0.115f),
            new Quaternionf().rotateZ((float) Math.PI).rotateY((float) Math.toRadians(8)).rotateX((float) Math.toRadians(28)));

    /**
     * The shield's place; carried, it hangs on the outside of the lowered left arm, as a player's does: the plate faces out to
     * his left and a little forward, the fist on its handle. Solved with tools/guard/Carry.java on the standing clip.
     */
    static final GuardHold SHIELD = new GuardHold(ShieldGeoLayer.SHIELD_BONE, new Vector3f(-0.71f, 0.82f, -0.15f),
            new Quaternionf().rotateZ((float) Math.toRadians(81.7)).rotateY((float) Math.toRadians(-61.4))
                    .rotateX((float) Math.toRadians(-71.5)));

    /** Not drawn for this many ticks: it shows where it belongs at once instead of easing there. */
    private static final float FORGOTTEN_AFTER = 4f;

    private static final class Shown {
        final Vector3f position = new Vector3f(), fromPosition = new Vector3f();
        final Quaternionf rotation = new Quaternionf(), fromRotation = new Quaternionf();
        /** The clip on screen (GeckoLib makes a new one of these for every start), or null while carried. */
        @Nullable Object playing;
        float easeStart, easeTicks, drawnAt = Float.NEGATIVE_INFINITY;
    }

    private final String boneName;
    private final Vector3f carryPosition;
    private final Quaternionf carryRotation;
    /** Render thread only; an entry goes with its villager. */
    private final WeakHashMap<NpcEntity, Shown> shown = new WeakHashMap<>();
    private final Vector3f targetPosition = new Vector3f();
    private final Quaternionf targetRotation = new Quaternionf();

    private GuardHold(String boneName, Vector3f carryPosition, Quaternionf carryRotation) {
        this.boneName = boneName;
        this.carryPosition = carryPosition;
        this.carryRotation = carryRotation;
    }

    /** Moves the pose stack, already in the forearm's frame at the grip, to where the thing is held now. */
    void apply(PoseStack poseStack, NpcEntity guard, @Nullable GeoBone bone, float partialTick) {
        Shown now = shown.computeIfAbsent(guard, g -> new Shown());
        float time = guard.tickCount + partialTick;
        AnimationController<?> track = guard.guardClipTrack();
        Object playing = track == null ? null : track.getCurrentAnimation();
        boolean fresh = time - now.drawnAt > FORGOTTEN_AFTER || time < now.drawnAt - 1f;
        if (fresh || playing != now.playing) {
            now.playing = playing;
            now.fromPosition.set(now.position);
            now.fromRotation.set(now.rotation);
            now.easeStart = time;
            now.easeTicks = fresh ? 0f : track == null ? AnimationBlend.outTicks(AnimationBlend.Group.WORK) : blendTicks(track);
        }
        target(track, bone);
        float u = now.easeTicks <= 0f ? 1f : com.alex.test.compat.J21.clamp((time - now.easeStart) / now.easeTicks, 0f, 1f);
        if (u >= 1f) {
            now.position.set(targetPosition);
            now.rotation.set(targetRotation);
        } else {
            now.fromPosition.lerp(targetPosition, u, now.position);
            now.fromRotation.slerp(targetRotation, u, now.rotation);
        }
        now.drawnAt = time;
        poseStack.translate(now.position.x, now.position.y, now.position.z);
        poseStack.mulPose(now.rotation);
    }

    /** The clip's blend in, in ticks on the clock. */
    private static float blendTicks(AnimationController<?> track) {
        double length = track instanceof FastController<?> fast ? fast.blendInTicks() : 0;
        return (float) (length / Math.max(0.05, track.getAnimationSpeed()));
    }

    private void target(@Nullable AnimationController<?> track, @Nullable GeoBone bone) {
        var playing = track == null ? null : track.getCurrentAnimation();
        BoneAnimation keys = playing == null ? null : keysOf(playing.animation());
        if (keys == null || bone == null) {
            targetPosition.set(carryPosition).div(16f);
            targetRotation.set(carryRotation);
            return;
        }
        if (track.getAnimationState() == AnimationController.State.TRANSITIONING) {
            // Blending in: where the clip starts, not the bone, which GeckoLib is turning angle by angle.
            var turn = keys.rotationKeyFrames();
            var move = keys.positionKeyFrames();
            var rest = bone.getInitialSnapshot();   // keys are added to the bone's own turn: the shield's has a quarter turn
            set(first(move.xKeyframes()), first(move.yKeyframes()), first(move.zKeyframes()),
                    first(turn.xKeyframes()) + rest.getRotX(), first(turn.yKeyframes()) + rest.getRotY(),
                    first(turn.zKeyframes()) + rest.getRotZ());
        } else {
            set(bone.getPosX(), bone.getPosY(), bone.getPosZ(), bone.getRotX(), bone.getRotY(), bone.getRotZ());
        }
    }

    /** As GeckoLib applies a bone's own keys: move (x mirrored), then turn Z, Y, X. */
    private void set(float x, float y, float z, float turnX, float turnY, float turnZ) {
        targetPosition.set(-x / 16f, y / 16f, z / 16f);
        targetRotation.identity().rotateZ(turnZ).rotateY(turnY).rotateX(turnX);
    }

    private static float first(List<Keyframe<IValue>> keys) {
        return keys.isEmpty() ? 0f : (float) keys.get(0).startValue().get();
    }

    @Nullable
    private BoneAnimation keysOf(Animation clip) {
        for (BoneAnimation bone : clip.boneAnimations()) if (bone.boneName().equals(boneName)) return bone;
        return null;
    }
}
