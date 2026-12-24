package com.alex.test.village.raid;

import com.alex.test.animation.FastController;
import software.bernie.geckolib.animation.state.AnimationTest;
import software.bernie.geckolib.animation.object.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.EnumMap;
import java.util.Map;

/**
 * The Raiding Thief's one animation controller, run on the client: plays the clip the server chose
 * ({@link RaidThief#clip()}), blending from the pose on screen.
 *
 * <p>1.21.11 (GeckoLib 5): GeckoLib 4's speed handler and {@code transitionLength} come from {@link FastController}.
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
            // GeckoLib 4 counted the blend at the clip's own speed, hence the times. GeckoLib 5.5.7 does too: the blend
            // is a stretch of the clip's timeline, and the whole timeline moves at the track's speed.
            transitionLength((int) Math.round(clip.blendTicks() * clip.speed()));
            setAnimation(play);
        }
        return PlayState.CONTINUE;
    }

    /** The knife arm's angles are stored turned round (over 200 degrees): it would whirl on the way to another clip. */
    @Override
    protected boolean turnsShortWay(String clip) {
        return true;
    }
}
