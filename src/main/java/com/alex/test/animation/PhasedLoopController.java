package com.alex.test.animation;

import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.object.LoopType;
import software.bernie.geckolib.animation.state.AnimationTimeline;
import software.bernie.geckolib.cache.animation.Animation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * An animation track whose first looped clip after the entity loads in starts part-way through, at a phase taken
 * from the entity's UUID.
 *
 * <p>Every villager in a chunk is created on the client in the same tick, so every idle (or walk, or sleep) loop used
 * to start at frame zero together and the whole village breathed in lockstep until something split them up.
 * Offsetting only the very first start is enough: after that each villager's loops restart on their own schedule.
 *
 * <p>That first start also skips the blend-in: a villager that has only just appeared has no previous pose worth
 * blending from. Once the first clip is running -- or {@link #ARM_TICKS} have passed without one -- the normal
 * transition length is restored.
 *
 * <p>1.21.11 port: on 1.21.1 this also moved the clip's start when the speed changed, because GeckoLib 4 read a clip's
 * time as speed x (time since start). GeckoLib 5 adds speed x frame time instead, so the run's pace can follow the
 * villager every tick without the playhead jumping, and that part is gone.
 */
public class PhasedLoopController<T extends Entity & GeoAnimatable> extends FastController<T> {

    /** Only a clip that starts this soon after the entity appears counts as "loading in". */
    private static final int ARM_TICKS = 20;

    private final int normalTransition;
    private final double phaseFraction;
    private boolean armed = true;
    private @Nullable AnimationTimeline seenTimeline;

    public PhasedLoopController(T animatable, String name, int transitionTicks, AnimationStateHandler<T> handler) {
        super(animatable, name, 0, handler);
        this.normalTransition = transitionTicks;
        // Stable per villager and identical on every client watching it.
        this.phaseFraction = Math.floorMod(animatable.getUUID().hashCode(), 1000) / 1000d;
    }

    @Override
    protected boolean checkControllerState(T animatable, GeoRenderState renderState, AnimatableManager<T> manager, GeoModel<T> geoModel) {
        super.checkControllerState(animatable, renderState, manager, geoModel);
        if (this.armed) {
            if (this.animatable.tickCount >= ARM_TICKS) {
                disarm();
            } else if (this.timeline != null && this.animationPoint != null && this.timeline != this.seenTimeline) {
                // The first clip since loading in: start it part-way through its loop.
                disarm();
                if (this.animationPoint.loopType() == LoopType.LOOP) {
                    AnimationTimeline.Stage stage = this.timeline.getAnimationStage(this.timelineTime);
                    double t = stage.startTime() + (stage.endTime() - stage.startTime()) * this.phaseFraction;
                    this.timelineTime = t;
                    this.animationPoint = this.timeline.createAnimationPoint(t, null, this.easingOverride);
                }
            }
        }
        this.seenTimeline = this.timeline;
        return isAnimatingBones();
    }

    /**
     * Where in its loop the clip {@code clip} is, 0 to 1, as of the last frame drawn; NaN when that clip is not the
     * one playing, or it is still blending in.
     */
    public double loopPhase(String clip) {
        double length = loopTicks(clip);
        if (Double.isNaN(length)) return Double.NaN;
        double t = clipTicks() % length;
        return (t < 0 ? t + length : t) / length;
    }

    /** The playing clip's length in ticks if it is {@code clip} and running; NaN otherwise. */
    public double loopTicks(String clip) {
        if (getAnimationState() != State.RUNNING || this.animationPoint == null) return Double.NaN;
        Animation animation = this.animationPoint.animation();
        if (!animation.name().equals(clip) || animation.length() <= 0) return Double.NaN;
        return animation.length() * 20;
    }

    private void disarm() {
        this.armed = false;
        setTransitionTicks(this.normalTransition);
    }
}
