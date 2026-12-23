package com.alex.test.village.raid;

import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.keyframe.BoneAnimation;
import software.bernie.geckolib.core.keyframe.Keyframe;
import software.bernie.geckolib.core.state.BoneSnapshot;
import com.eliotlash.mclib.math.IValue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The Raiding Thief's one animation controller, run on the client: plays the clip the server chose
 * ({@link RaidThief#clip()}), blending from the pose on screen.
 */
final class ThiefAnimator extends AnimationController<RaidThief> {

    private static final Map<ThiefClip, RawAnimation> CLIPS = new EnumMap<>(ThiefClip.class);

    static {
        for (ThiefClip clip : ThiefClip.values()) {
            RawAnimation play = RawAnimation.begin();
            CLIPS.put(clip, clip.once() ? play.thenPlayAndHold(clip.id()) : play.thenLoop(clip.id()));
        }
    }

    ThiefAnimator(RaidThief thief) {
        super(thief, "body", 4, state -> ((ThiefAnimator) state.getController()).animate(state));
        setAnimationSpeedHandler(t -> t.clip().speed());
    }

    private PlayState animate(AnimationState<RaidThief> state) {
        RaidThief thief = state.getAnimatable();
        ThiefClip clip = thief.clip();
        RawAnimation play = CLIPS.get(clip);
        if (getCurrentRawAnimation() != play) {
            if (getCurrentRawAnimation() != null) turnShortWay(thief, clip.id());
            // GeckoLib counts the blend at the clip's own speed.
            transitionLength((int) Math.round(clip.blendTicks() * clip.speed()));
            setAnimation(play);
        }
        return PlayState.CONTINUE;
    }

    /**
     * GeckoLib blends each angle on its own in a straight line, and the knife arm's angles are stored turned round (over
     * 200 degrees): left like that, the arm would whirl on the way to another clip. Each pose on screen is therefore
     * rewritten as the same pose in the angles nearest the new clip's first frame ({@link ThiefMath#nearestTurn}).
     */
    private void turnShortWay(RaidThief thief, String next) {
        Animation clip = lastModel == null ? null : lastModel.getAnimation(thief, next);
        var manager = thief.getAnimatableInstanceCache().getManagerForId(thief.getId());
        if (clip == null || manager == null) return;
        Map<String, BoneSnapshot> snapshots = manager.getBoneSnapshotCollection();
        for (BoneAnimation bone : clip.boneAnimations()) {
            var rotation = bone.rotationKeyFrames();
            BoneSnapshot now = snapshots.get(bone.boneName());
            if (now == null || rotation.xKeyframes().isEmpty()) continue;
            BoneSnapshot rest = now.getBone().getInitialSnapshot();
            float[] turned = ThiefMath.nearestTurn(new float[] {now.getRotX(), now.getRotY(), now.getRotZ()},
                    new float[] {rest.getRotX() + first(rotation.xKeyframes()), rest.getRotY() + first(rotation.yKeyframes()),
                            rest.getRotZ() + first(rotation.zKeyframes())});
            now.updateRotation(turned[0], turned[1], turned[2]);
        }
    }

    /** A rotation channel's first value, in the radians GeckoLib bakes it to. */
    private static float first(List<Keyframe<IValue>> frames) {
        return (float) frames.get(0).startValue().get();
    }
}
