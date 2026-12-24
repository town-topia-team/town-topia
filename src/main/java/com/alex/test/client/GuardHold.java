package com.alex.test.client;

import com.alex.test.animation.AnimationBlend;
import com.alex.test.animation.FastController;
import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.geckolib.cache.model.GeoBone;

import javax.annotation.Nullable;
import java.util.WeakHashMap;
import com.geckolib.cache.animation.Keyframe;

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
        /** The start of the clip on screen (GeckoLib makes a new one of these for every start), or null while carried. */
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
        FastController<?> track = guard.guardClipTrack();
        // What GeckoLib 4 made anew for every start was the playing clip itself. GeckoLib 5's is new with every frame
        // (it carries the clip's time); what it makes once per start is the track's timeline.
        Object playing = track == null ? null : track.clipStart();
        boolean fresh = time - now.drawnAt > FORGOTTEN_AFTER || time < now.drawnAt - 1f;
        if (fresh || playing != now.playing) {
            now.playing = playing;
            now.fromPosition.set(now.position);
            now.fromRotation.set(now.rotation);
            now.easeStart = time;
            now.easeTicks = fresh ? 0f : track == null ? AnimationBlend.outTicks(AnimationBlend.Group.WORK) : blendTicks(track);
        }
        target(track, bone);
        float u = now.easeTicks <= 0f ? 1f : Math.clamp((time - now.easeStart) / now.easeTicks, 0f, 1f);
        if (u >= 1f) {
            now.position.set(targetPosition);
            now.rotation.set(targetRotation);
        } else {
            now.fromPosition.lerp(targetPosition, u, now.position);
            now.fromRotation.slerp(targetRotation, u, now.rotation);
        }
        now.drawnAt = time;
        poseStack.translate(now.position.x, now.position.y, now.position.z);
        poseStack.rotate(now.rotation);
    }

    /** The clip's blend in, in ticks on the clock. */
    private static float blendTicks(FastController<?> track) {
        // PORT-CHECK: getAnimationSpeed() asked of a track from outside; the 26.3 code so far only called it inside one.
        return (float) (track.blendInTicks() / Math.max(0.05, track.getAnimationSpeed()));
    }

    private void target(@Nullable FastController<?> track, @Nullable GeoBone bone) {
        var playing = track == null ? null : track.getCurrentAnimation();
        if (playing != null && bone != null) {
            for (var keys : playing.animation().boneAnimations()) {
                if (!keys.boneName().equals(boneName)) continue;
                if (track.getAnimationState() == FastController.State.TRANSITIONING) {
                    // Blending in: where the clip starts, not the bone, which GeckoLib is turning angle by angle.
                    // This bone's first key of the move (px) and of the turn, as GeckoLib lays them on the bone: radians,
                    // the x and y turns negated (the same in GeckoLib 5.5.7, read in its jar).
                    var turn = keys.rotationKeyFrames();
                    var move = keys.positionKeyFrames();
                    Vector3f moved = first(move.xKeyframes(), move.yKeyframes(), move.zKeyframes());
                    Vector3f turned = first(turn.xKeyframes(), turn.yKeyframes(), turn.zKeyframes());
                    // keys are added to the bone's own turn: the shield's has a quarter turn
                    set(moved.x, moved.y, moved.z,
                            turned.x + bone.baseRotX(), turned.y + bone.baseRotY(), turned.z + bone.baseRotZ());
                } else {
                    // The bone as this draw has it: both callers draw from a per-bone step, while the model is posed.
                    set(GeoCompat.posX(bone), GeoCompat.posY(bone), GeoCompat.posZ(bone),
                            GeoCompat.rotX(bone), GeoCompat.rotY(bone), GeoCompat.rotZ(bone));
                }
                return;
            }
        }
        targetPosition.set(carryPosition).div(16f);
        targetRotation.set(carryRotation);
    }

    /** As GeckoLib applies a bone's own keys: move (x mirrored), then turn Z, Y, X. */
    private void set(float x, float y, float z, float turnX, float turnY, float turnZ) {
        targetPosition.set(-x / 16f, y / 16f, z / 16f);
        targetRotation.identity().rotateZ(turnZ).rotateY(turnY).rotateX(turnX);
    }

    /**
     * The first key of each of a channel's three lists, 0 where a list is empty. The keys' own type is left to the
     * compiler ({@code K}); {@code value} reads one key's starting value.
     */
    private static Vector3f first(Keyframe[] x, Keyframe[] y, Keyframe[] z) {
        return new Vector3f(first(x), first(y), first(z));
    }

    private static float first(Keyframe[] keys) {
        return keys.length == 0 ? 0f : (float) FastController.plain(keys[0].startValue());
    }
}
