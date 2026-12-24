package com.alex.test.village.raid;

import com.alex.test.animation.FastController;
import com.geckolib.animation.state.AnimationTest;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.RawAnimation;

import java.util.EnumMap;
import java.util.Map;

/**
 * The Raiding Thief's one animation controller, run on the client: plays the clip the server chose
 * ({@link RaidThief#clip()}), blending from the pose on screen.
 *
 * <p>26.3 (GeckoLib 5): GeckoLib 4's speed handler and {@code transitionLength} come from {@link FastController}.
 */
final class ThiefAnimator extends FastController<RaidThief> {

    private static final Map<ThiefClip, RawAnimation> CLIPS = new EnumMap<>(ThiefClip.class);

    static {
        for (ThiefClip clip : ThiefClip.values()) {
            RawAnimation play = RawAnimation.begin();
            CLIPS.put(clip, clip.once() ? play.thenPlayAndHold(clip.id()) : play.thenLoop(clip.id()));
        }
    }

    ThiefAnimator(RaidThief thief) {
        super(thief, "body", 4, state -> ((ThiefAnimator) state.controller()).animate(state));
        setAnimationSpeedHandler(t -> t.clip().speed());
    }

    private PlayState animate(AnimationTest<RaidThief> state) {
        RaidThief thief = state.animatable();
        ThiefClip clip = thief.clip();
        RawAnimation play = CLIPS.get(clip);
        if (getCurrentRawAnimation() != play) {
            // PORT-CHECK: on 1.21.1 the pose on screen was rewritten here, before the blend, as the same pose in the
            // angles nearest the new clip's first frame (ThiefMath.nearestTurn on GeckoLib 4's kept bone poses and the
            // clip's first rotation keys). GeckoLib blends each angle on its own in a straight line and the knife
            // arm's angles are stored turned round (over 200 degrees), so without it the arm whirls on the way to
            // another clip. GeckoLib 5 blends from the last clip's own keys and keeps no pose to rewrite (as with
            // the Warlord's settle): watch the knife arm between clips in game.
            // GeckoLib 4 counted the blend at the clip's own speed, hence the times. GeckoLib 5.5.7 does too: the blend
            // is a stretch of the clip's timeline, and the whole timeline moves at the track's speed.
            transitionLength((int) Math.round(clip.blendTicks() * clip.speed()));
            setAnimation(play);
        }
        return PlayState.CONTINUE;
    }
}
