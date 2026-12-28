package com.alex.test.animation;

import java.util.Map;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * An AnimationController whose looping clip keeps its beat. GeckoLib 4.8 starts a loop again
 * from zero on the frame it sees the clip has ended, and starts the clip proper the same way
 * when its blend in ends, dropping the part of a frame it ran past each time. On a clip that
 * loops for a whole tree that adds up (the lumberjack's thunks, timed from the clip's start,
 * drifted ahead of the blows), and a villager off screen for a while came back at any point
 * of its loop. Here both restarts carry the overshoot on, so the clip shown is always the
 * one that started at its start time: speed x (time since start) - blend in.
 */
public class PhaseKeepingController<T extends GeoAnimatable> extends FastController<T> {

    /**
     * Somebody else's clock for this track's clips: the lumberjack's tree is one long row of clips that must follow
     * each other without a blend or a lost tick ({@link LumberShowPlayer}). Its clips start and end in the same pose,
     * so a new one is simply shown where it is; only the first is blended into, over the clock's own ease in.
     */
    public interface Drive {
        /** Asked first each frame: true when this frame is drawn by this clock. */
        boolean frame(float partialTick);

        /** The first clip is still being eased into. */
        boolean easingIn();

        /** Ticks into the ease in (which takes {@code easeTicks}), or else into the clip, never quite its end. */
        double tick(double easeTicks);
    }

    private final Drive drive;
    /** This frame is the drive's. */
    private boolean driving;

    /** process() began in the blend in: the reset that ends it carries the overshoot. */
    private boolean endingTransition;
    /** Ticks the next clip start is late by (0: none); see {@link #startLate}. */
    private double startLate;
    /** How the next blend in moves (null: at an even pace); see {@link #blendWith}. */
    @javax.annotation.Nullable private EasingType blendEasing;

    public PhaseKeepingController(T animatable, String name, int transitionTicks, Drive drive,
                                  AnimationStateHandler<T> handler) {
        super(animatable, name, transitionTicks, handler);
        this.drive = drive;
        this.overrideEasingTypeFunction = mob -> animationState == State.TRANSITIONING ? blendEasing : null;
    }

    /** The pace of the blend in, until told otherwise; the clip's own keys are left alone. */
    public void blendWith(@javax.annotation.Nullable EasingType easing) {
        blendEasing = easing;
    }

    /**
     * Call with forceAnimationReset: the clip should have started {@code ticks} ago (it was
     * started while the mob was not drawn), so it is shown that far on, its blend in cut short
     * or skipped. A clip that does not loop has to be under blend in + its length.
     */
    public void startLate(double ticks) {
        startLate = Math.max(0, ticks);
    }

    /** The ticks into its running clip, read elsewhere each frame, or NaN while it keeps its own time; see {@link #ledBy}. */
    @javax.annotation.Nullable private java.util.function.DoubleSupplier leader;

    /** For a clip that has to stay in step with one on another track ({@link CarryStep}). It is blended into as always. */
    public PhaseKeepingController<T> ledBy(java.util.function.DoubleSupplier leader) {
        this.leader = leader;
        return this;
    }

    @Override
    public void process(GeoModel<T> model, AnimationState<T> state, Map<String, GeoBone> bones,
                        Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        endingTransition = animationState == State.TRANSITIONING && !shouldResetTick;
        boolean drove = driving;
        driving = drive.frame(state.getPartialTick());
        if (driving && !drove && drive.easingIn()) catchUp(bones, snapshots, seekTime);
        try {
            super.process(model, state, bones, snapshots, seekTime, crashWhenCantFindBone);
        } finally {
            endingTransition = false;
        }
    }

    /**
     * A bone only the last clip moved (the farmer's body height) is eased back to rest by GeckoLib in a few ticks, but its
     * snapshot, which the next clip blends from, keeps the old place until that is over. A job begun within those ticks
     * dropped a farmer who was getting up back onto his knee in one picture. So: the snapshot is put where the bone is by now.
     */
    private void catchUp(Map<String, GeoBone> bones, Map<String, BoneSnapshot> snapshots, double now) {
        double reset = animatable.getBoneResetTime();
        for (GeoBone bone : bones.values()) {
            BoneSnapshot last = snapshots.get(bone.getName()), rest = bone.getInitialSnapshot();
            if (last == null || rest == null) continue;
            float gone = (float) ((now - last.getLastResetPositionTick()) / reset);
            if (!last.isPosAnimInProgress() && gone > 0 && gone < 1) {
                last.updateOffset(net.minecraft.util.Mth.lerp(gone, last.getOffsetX(), rest.getOffsetX()),
                        net.minecraft.util.Mth.lerp(gone, last.getOffsetY(), rest.getOffsetY()),
                        net.minecraft.util.Mth.lerp(gone, last.getOffsetZ(), rest.getOffsetZ()));
                last.stopPosAnim(now);
            }
            gone = (float) ((now - last.getLastResetRotationTick()) / reset);
            if (!last.isRotAnimInProgress() && gone > 0 && gone < 1) {
                last.updateRotation(net.minecraft.util.Mth.lerp(gone, last.getRotX(), rest.getRotX()),
                        net.minecraft.util.Mth.lerp(gone, last.getRotY(), rest.getRotY()),
                        net.minecraft.util.Mth.lerp(gone, last.getRotZ(), rest.getRotZ()));
                last.stopRotAnim(now);
            }
        }
    }

    /** A clip that follows another in a driven row (or is first seen halfway) is shown at once, with no blend in. */
    @Override
    protected PlayState handleAnimationState(AnimationState<T> state) {
        PlayState result = super.handleAnimationState(state);
        if (driving && result == PlayState.CONTINUE && !drive.easingIn()
                && justStartedTransition && shouldResetTick && !animationQueue.isEmpty()) {
            currentAnimation = animationQueue.poll();
            animationState = State.RUNNING;
            justStartedTransition = false;
            shouldResetTick = false;
        }
        return result;
    }

    /** {@link #adjustTick} on a driven frame. */
    private double drivenTick(double tick) {
        boolean blending = animationState == State.TRANSITIONING;
        if (shouldResetTick) {
            shouldResetTick = false;
            tickOffset = tick;
            if (blending) return 0;   // GeckoLib takes the new clip and the pose to blend from on a 0
        }
        if (!drive.easingIn()) return blending ? transitionLength : drive.tick(transitionLength);
        // never 0 again, nor the whole of it: either would start or end the blend
        return blending ? Math.max(1e-3, Math.min(drive.tick(transitionLength), transitionLength - 1e-3)) : 0;
    }

    @Override
    protected double adjustTick(double tick) {
        if (driving) return drivenTick(tick);
        double led = leader == null || animationState != State.RUNNING || currentAnimation == null ? Double.NaN : leader.getAsDouble();
        if (!Double.isNaN(led)) {
            shouldResetTick = endingTransition = false;
            tickOffset = tick - led / Math.max(0.1, animationSpeedModifier.apply(animatable));
            return led;
        }
        // A new clip starting late: its start time is moved back, but this first call still
        // returns 0 so GeckoLib takes the clip and its blend-from pose as usual.
        if (shouldResetTick && startLate > 0 && animationState == State.TRANSITIONING) {
            tickOffset = tick - startLate;
            startLate = 0;
            shouldResetTick = false;
            return 0;
        }
        // A reset while running is the blend in ending or the loop going round; a new clip
        // resets while transitioning and starts from zero as usual.
        if (shouldResetTick && animationState == State.RUNNING && currentAnimation != null) {
            double speed = animationSpeedModifier.apply(animatable);
            double length = currentAnimation.animation().length();
            if (speed > 0 && length > 0) {
                double elapsed = speed * Math.max(tick - tickOffset, 0);
                double carry = -1;
                if (endingTransition) {
                    endingTransition = false;
                    if (elapsed >= transitionLength) carry = elapsed - transitionLength;
                    // Out of sight for longer than the loop since the blend in began: still in time with its start.
                    if (carry >= length && currentAnimation.loopType() == Animation.LoopType.LOOP) carry %= length;
                } else if (elapsed >= length) {
                    carry = elapsed % length;
                }
                if (carry >= 0 && carry < length) {
                    tickOffset = tick - carry / speed;
                    shouldResetTick = false;
                    return carry;
                }
            }
        }
        return super.adjustTick(tick);
    }
}
