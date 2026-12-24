package com.alex.test.animation;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.manager.AnimatableManager;
// PORT-CHECK: EasingType's package in GeckoLib 5 is taken to be where PlayState and LoopType went; not seen in use.
import com.geckolib.animation.object.EasingType;
import com.geckolib.animation.object.LoopType;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTimeline;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;
import java.util.function.DoubleSupplier;
import org.jspecify.annotations.Nullable;

/**
 * An animation track whose looping clip keeps its beat: the clip shown is always the one that started at its start
 * time, speed x (time since start), however long the villager was off screen.
 *
 * <p>26.3 port. GeckoLib 5 moves a clip on by speed x frame time but caps each step at the clip's end, so a frame
 * that runs past the end of a loop loses the overshoot (the lumberjack's thunks, timed from the clip's start, drifted
 * ahead of the blows on 1.21.1 for the same reason), and a villager drawn again after a while comes back at the end
 * of its loop instead of where it would be. This keeps its own clock, never capped, and wraps it itself.
 *
 * <p>The clip's moment can also come from elsewhere: a start that is already some ticks old ({@link #startLate}),
 * a clip on another track ({@link #ledBy}), or a clock for a whole row of clips ({@link Drive}). On 1.21.1 all of
 * these bent GeckoLib 4's tick ({@code adjustTick}); here each sets the time on GeckoLib 5's timeline after
 * GeckoLib has had its turn for the frame.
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
    /** The blend in the handler asked for last, in ticks, whatever GeckoLib was given: what the drive's ease in takes. */
    private int easeTicks;
    /** The clip on now was started by the drive past its ease in, so with no blend: there is none to wait for or cut. */
    private boolean startedPlain;

    /** Ticks the next clip start is late by (0: none); see {@link #startLate}. */
    private double startLate;
    /** How the next blend in moves (null: at an even pace); see {@link #blendWith}. */
    private @Nullable EasingType blendEasing;
    /** The ticks into its running clip, read elsewhere each frame, or NaN while it keeps its own time; see {@link #ledBy}. */
    private @Nullable DoubleSupplier leader;
    /** The timeline (one per clip start) the clock below belongs to. */
    private @Nullable AnimationTimeline keptTimeline;
    /** Seconds on that timeline, never capped at its end. */
    private double keptTime;
    private double keptAge;

    public PhaseKeepingController(T animatable, String name, int transitionTicks, Drive drive,
                                  AnimationStateHandler<T> handler) {
        super(animatable, name, transitionTicks, handler);
        this.drive = drive;
        this.easeTicks = transitionTicks;
    }

    /** The pace of the blend in, until told otherwise; the clip's own keys are left alone. */
    public void blendWith(@Nullable EasingType easing) {
        this.blendEasing = easing;
    }

    /**
     * Call with forceAnimationReset: the clip should have started {@code ticks} ago (it was
     * started while the mob was not drawn), so it is shown that far on, its blend in cut short
     * or skipped. A clip that does not loop has to be under blend in + its length.
     */
    public void startLate(double ticks) {
        this.startLate = Math.max(0, ticks);
    }

    /** For a clip that has to stay in step with one on another track ({@link CarryStep}). It is blended into as always. */
    public PhaseKeepingController<T> ledBy(DoubleSupplier leader) {
        this.leader = leader;
        return this;
    }

    /**
     * A clip that follows another in a driven row (or is first seen halfway) is shown at once, with no blend in:
     * while the drive is past its ease in, GeckoLib is given no blend, whatever the handler asks for.
     */
    @Override
    public FastController<T> transitionLength(int ticks) {
        this.easeTicks = ticks;
        return super.transitionLength(this.driving && !this.drive.easingIn() ? 0 : ticks);
    }

    @Override
    protected boolean checkControllerState(T animatable, GeoRenderState renderState, AnimatableManager<T> manager, GeoModel<T> geoModel) {
        this.driving = this.drive.frame(renderState.getPartialTick());
        super.checkControllerState(animatable, renderState, manager, geoModel);
        keepPhase(renderState.getAnimatableAge());
        return isAnimatingBones();
    }

    private void keepPhase(double age) {
        if (this.timeline == null || this.animationPoint == null || this.playState == PlayState.STOP) {
            this.keptTimeline = null;
            return;
        }
        boolean repaced = paceBlend();
        boolean begun = this.timeline != this.keptTimeline;
        if (this.driving) {
            driven(begun, repaced, age);
            return;
        }
        double speed = getAnimationSpeed();
        boolean late = false;
        if (begun) {
            // A clip (re)started this frame: GeckoLib placed it; our clock starts there.
            this.keptTimeline = this.timeline;
            this.startedPlain = false;
            this.keptTime = Math.max(0, this.timelineTime);
            if (this.startLate > 0) {
                // PORT-CHECK: the lateness is added to the timeline's own time, as it was for the bongo clips. It
                // counts from the start of the blend in (1.21.1: the blend is cut short or skipped); should GeckoLib
                // 5's blend in not be the first stretch of the timeline, the blend's length has to come off here.
                this.keptTime += this.startLate / 20d * speed;
                this.startLate = 0;
                late = true;
            }
        } else if (age > this.keptAge && this.playState != PlayState.PAUSE) {
            this.keptTime += (age - this.keptAge) / 20d * speed;
        }
        this.keptAge = age;
        double led = this.leader == null || getAnimationState() != State.RUNNING ? Double.NaN : this.leader.getAsDouble();
        if (!Double.isNaN(led)) {
            // In step with the other track: its ticks are this clip's time, and our clock goes on from there.
            this.keptTime = this.timeline.getAnimationStage(this.timelineTime).startTime() + led / 20d;
            showAt(this.keptTime, repaced);
            return;
        }
        if (this.animationPoint.loopType() != LoopType.LOOP) {
            // A clip that plays once goes at GeckoLib's own step; only a late start is ours to place.
            if (late) {
                if (this.keptTime < this.timeline.getAnimationStage(this.keptTime).endTime()) {
                    showAt(this.keptTime, repaced);
                    return;
                }
                // So late that it would be over: from its start, as on 1.21.1.
                this.keptTime = Math.max(0, this.timelineTime);
            }
            showAt(this.timelineTime, repaced);
            return;
        }
        AnimationTimeline.Stage stage = this.timeline.getAnimationStage(this.keptTime);
        double start = stage.startTime();
        double length = stage.endTime() - start;
        if (length <= 0) {
            showAt(this.timelineTime, repaced);
            return;
        }
        showAt(this.keptTime < stage.endTime() ? this.keptTime : start + ((this.keptTime - start) % length), repaced);
    }

    /**
     * A frame of the drive's. Past its ease in, the clip stands at the drive's tick and nothing is blended. During
     * the ease in GeckoLib blends into the first clip, which then waits on its first frame for the drive.
     */
    private void driven(boolean begun, boolean repaced, double age) {
        boolean easing = this.drive.easingIn();
        if (begun) this.startedPlain = !easing;
        this.keptTimeline = this.timeline;
        this.keptAge = age;
        if (isTransitioning() && !this.startedPlain) {
            // PORT-CHECK: 1.21.1 ran this blend on the drive's own clock (tick(easeTicks) out of easeTicks) and
            // ended it the moment the ease in was over. Where a blend sits on GeckoLib 5's timeline was not seen,
            // so the blend is GeckoLib's (the handler's 8 ticks at the track's speed; the lumberjack's lead in is 8
            // of his), and one the drive is already past ends by starting the clip again next frame, unblended.
            if (!easing) {
                this.startedPlain = true;
                forceAnimationReset();
            }
            this.keptTime = Math.max(0, this.timelineTime);
            showAt(this.timelineTime, repaced);
            return;
        }
        // Blended in while the drive still eases in: the first frame. After that: the drive's tick into the clip.
        double tick = easing ? 0 : this.drive.tick(this.easeTicks);
        this.keptTime = this.timeline.getAnimationStage(this.timelineTime).startTime() + tick / 20d;
        showAt(this.keptTime, repaced);
    }

    /**
     * {@link #blendWith}: the easing is handed to GeckoLib while this track blends in and taken back once the clip
     * runs, so the clip's own keys keep their pace. True when it changed, so this frame has to be worked out anew.
     */
    private boolean paceBlend() {
        EasingType pace = isTransitioning() ? this.blendEasing : null;
        // PORT-CHECK: the port only ever read GeckoLib 5's easingOverride. Taken to be a plain EasingType that can
        // be set (null: none) and that eases a blend in too, as GeckoLib 4's override did.
        if (pace == this.easingOverride) return false;
        this.easingOverride = pace;
        return true;
    }

    /** The clip at {@code time} (seconds on its timeline); worked out anew when that moved, or {@code anyway}. */
    private void showAt(double time, boolean anyway) {
        if (time == this.timelineTime && !anyway) return;
        this.timelineTime = time;
        this.animationPoint = this.timeline.createAnimationPoint(time, this.animationPoint, this.easingOverride);
    }
}
