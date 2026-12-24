package com.alex.test.village.raid.warlord;

import com.alex.test.animation.FastController;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.state.AnimationTest;

/**
 * The Warlord's one animation controller, run on the client: its loops
 * (standing, walking, charging, dazed) and the moves the server triggers
 * (swing, slam, spin, roar, pound, leap, land, death).
 *
 * <p>One controller, not loops underneath and moves on top: GeckoLib drops a
 * controller that stops with no blend at all, so every move on top ended with
 * the whole body jumping to the walk in one frame. Here a move that ends
 * blends from the pose on screen into the loop over {@link #SETTLE_TICKS},
 * and the loop starts again from its first frame.
 *
 * <p>26.3 (GeckoLib 5): GeckoLib 4's speed handler and {@code transitionLength} come from {@link FastController}.
 * The 1.21.1 settle step, which unwound the spin's whole turn and the arms stored another way before the blend out
 * of a move, edited GeckoLib 4's bone snapshots; GeckoLib 5 blends from the last clip's keyframes and has none, so
 * a move now blends out from its last frame as stored.
 */
final class WarlordAnimator extends FastController<RaidWarlord> {

    /** Its name, for triggering clips from the server. */
    static final String NAME = "body";

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation CHARGE = RawAnimation.begin().thenLoop("charge");
    private static final RawAnimation DAZED = RawAnimation.begin().thenLoop("dazed");
    private static final String[] MOVES = {"swing", "slam", "spin", "roar", "pound", "land"};

    /** Between standing, walking, charging and dazed. */
    private static final int LOOP_BLEND_TICKS = 4;
    /** From the end of a move back into standing or walking. */
    private static final int SETTLE_TICKS = 5;

    /** Vanilla's smoothed leg swing above this counts as walking. */
    private static final float WALK_SWING_THRESHOLD = 0.03F;
    /** Ticks the walk keeps playing after it stops moving. */
    private static final int WALK_GRACE_TICKS = 3;

    /** Client tick it last visibly moved; see {@link #walking}. */
    private int lastWalkMotionTick = Integer.MIN_VALUE / 2;

    WarlordAnimator(RaidWarlord warlord) {
        super(warlord, NAME, LOOP_BLEND_TICKS, test -> ((WarlordAnimator) test.controller()).animate(test));
        for (String move : MOVES) triggerableAnim(move, RawAnimation.begin().thenPlay(move));
        // Held in the air until the landing plays; WarlordUnstuck stops it if the leap is called off.
        triggerableAnim("leap", RawAnimation.begin().thenPlayAndHold("leap"));
        triggerableAnim("death", RawAnimation.begin().thenPlayAndHold("death"));
        setAnimationSpeedHandler(w -> w.isEnraged() && !w.isDeadOrDying() ? WarlordMath.ENRAGED_CLIP_SPEED : 1.0);
    }

    /** Every move blends in over the same short time: the server times its hits by it ({@link WarlordMath#clipTicks}). */
    @Override
    public boolean triggerAnimation(String animName) {
        if (!super.triggerAnimation(animName)) return false;
        transitionLength(WarlordMath.ACT_BLEND_TICKS);
        return true;
    }

    /** The loop to play; GeckoLib only asks while no move is playing. */
    private PlayState animate(AnimationTest<RaidWarlord> state) {
        RaidWarlord warlord = state.animatable();
        if (warlord.isDeadOrDying()) return PlayState.STOP;
        RawAnimation loop = switch (warlord.action()) {
            case CHARGE -> CHARGE;
            case DAZED -> DAZED;
            case NONE -> walking(state) ? WALK : IDLE;
        };
        RawAnimation playing = getCurrentRawAnimation();
        if (loop != playing) {
            boolean afterMove = playing != IDLE && playing != WALK && playing != CHARGE && playing != DAZED;
            transitionLength(afterMove ? SETTLE_TICKS : LOOP_BLEND_TICKS);
            setAnimation(loop);
        }
        return PlayState.CONTINUE;
    }

    /**
     * Whether the walk should play. GeckoLib's own {@code isMoving()} reads the
     * speed the server last sent, which drops to nothing for a moment whenever
     * it bumps a block, steps up or picks a new path: the walk then flipped to
     * standing and, coming back, started over from its first frame. As the
     * villagers do ({@code NpcEntity.isWalkingForAnimation}), this also takes
     * the leg swing and how far it moved this tick, both as the client sees
     * them, and keeps walking {@value #WALK_GRACE_TICKS} ticks after the last
     * movement.
     */
    private boolean walking(AnimationTest<RaidWarlord> state) {
        RaidWarlord warlord = state.animatable();
        double dx = warlord.getX() - warlord.xo;
        double dz = warlord.getZ() - warlord.zo;
        if (state.isMoving() || warlord.walkAnimation.speed() > WALK_SWING_THRESHOLD || dx * dx + dz * dz > 1.0E-4) {
            lastWalkMotionTick = warlord.tickCount;
        }
        return warlord.tickCount - lastWalkMotionTick <= WALK_GRACE_TICKS;
    }
}
