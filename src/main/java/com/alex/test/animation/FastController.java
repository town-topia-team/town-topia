package com.alex.test.animation;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.LoopType;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A villager animation track (26.3 port, GeckoLib 5).
 *
 * <p>On 1.21.1 this was a line-for-line copy of GeckoLib 4.8.4's posing step with marked shortcuts, picked by
 * {@link FastPose}. GeckoLib 5 poses from render states with none of that code, so the copies are gone and posing is
 * always GeckoLib's own. What stays is the API every villager track is written against:
 * <ul>
 *   <li>{@link #setAnimationSpeedHandler}: GeckoLib 4's speed modifier, read once a frame before the clip moves on
 *       (GeckoLib 5 only has a set speed). GeckoLib 5 adds speed x time a frame at a time, so a speed change never
 *       moves the playhead.</li>
 *   <li>{@link #forceAnimationReset}: the clip playing starts again on the next {@code setAnimation}, blended from the
 *       pose on screen (GeckoLib 5 ignores {@code setAnimation} with the clip it is playing).</li>
 *   <li>{@link #transitionLength}: the blend in for the next clip, in ticks; {@link #blendInTicks} reads it back.</li>
 *   <li>{@link #getAnimationState}: GeckoLib 4's state names, for the debug commands.</li>
 *   <li>A triggered clip that has played out gives the track back to its handler, as on GeckoLib 4
 *       ({@link #handingBack}); GeckoLib 5 keeps a trigger until it is stopped from outside.</li>
 *   <li>{@link #sizedBy}: how big a talk's moves are drawn. Remembered here, not drawn yet (see there).</li>
 * </ul>
 * Clip lengths and times in GeckoLib 5 are seconds; {@link #clipTicks} gives ticks as GeckoLib 4 did.
 *
 * <p>A clip that follows another on the same track blends in from what this track itself showed last: on 1.21.1 that
 * took a memory of its own in the copied posing step, GeckoLib 5 does it by itself.
 */
public class FastController<T extends GeoAnimatable> extends AnimationController<T> {

    /** GeckoLib 4.8.4's {@code AnimationController.State}. */
    public enum State { RUNNING, TRANSITIONING, PAUSED, STOPPED }

    protected final T animatable;
    private @Nullable Function<T, Double> speedHandler;
    /** The blend in asked for last, in clip ticks (GeckoLib 5 has its copy, with no way seen to read it). */
    private int blendIn;

    /** How far from the rest pose this track draws a clip's upper body, by the clip's name (talk moves); null: as the clip is. */
    private java.util.function.@Nullable ToDoubleBiFunction<T, String> sizer;

    /**
     * See {@link #sizer}. Done on the clip's own angles, before any blend, so blends in and out start from what was shown.
     *
     * <p>26.3: only remembered ({@link #clipSize}). On 1.21.1 the sizing sat in this class's copy of GeckoLib 4's posing
     * step: each key of a bone {@code TalkMoves.sized} names was drawn that part of the way from the channel's last key
     * (the rest pose), its place too for {@code TalkMoves.sizedPlace}. GeckoLib 5 gives a track no say in a clip's
     * angles, so every talk move shows at full size, as on 1.21.1 with fast posing off.
     */
    // PORT-CHECK: a quiet talker's moves are not drawn smaller; needs a place in GeckoLib 5 to scale a clip's keys per bone.
    public FastController<T> sizedBy(java.util.function.ToDoubleBiFunction<T, String> sizer) {
        this.sizer = sizer;
        return this;
    }

    /** What {@link #sizedBy} asks for the clip on now: 1 as the clip is, less for smaller moves. */
    public double clipSize() {
        return this.sizer == null || this.animationPoint == null ? 1
                : this.sizer.applyAsDouble(this.animatable, this.animationPoint.animation().name());
    }

    public FastController(T animatable, String name, int transitionTicks, AnimationStateHandler<T> handler) {
        super(name, transitionTicks, handingBack(handler));
        this.animatable = animatable;
        this.blendIn = transitionTicks;
        receiveTriggeredAnimations();       // or GeckoLib 5 does not ask at all while a clip is triggered: see handingBack
    }

    /**
     * Gives a track back to its handler in the frame a triggered clip has played out, as GeckoLib 4 did.
     *
     * <p>GeckoLib 5.5.7 asks a track's handler only while nothing is triggered on it, and nothing but a stop from
     * outside or the next trigger ends a trigger (read in its {@code checkControllerState}). A track with loops of
     * its own (a merchant's body, the Warlord) so blended from a triggered clip to the rest pose and stood in it,
     * and a track that only plays triggered clips never stopped. Every track therefore asks to be heard during
     * triggered clips, and this answers in the handler's place until the clip is over: GeckoLib 4 did not ask it
     * then either.
     */
    // PORT-CHECK: watch a merchant's coin flip and a Warlord's swing end in game: straight on into his idle or walk,
    // blended from the move's last pose, no dip through the rest pose.
    private static <T extends GeoAnimatable> AnimationStateHandler<T> handingBack(AnimationStateHandler<T> handler) {
        return test -> {
            if (test.controller() instanceof FastController<?> track && track.triggeredAnimTime >= 0) {
                if (!track.triggeredClipOver()) return PlayState.CONTINUE;
                track.triggeredAnimTime = NOT_TRIGGERED;
            }
            return handler.handle(test);
        };
    }

    /**
     * Whether the clip triggered on this track has played to its end, with this frame's time counted in (GeckoLib 5
     * adds it before it asks the handler). A clip that holds its last frame is never over, as GeckoLib 4 paused it
     * there; nor is one that loops.
     */
    private boolean triggeredClipOver() {
        if (this.timeline == null || this.animationPoint == null) return false;    // triggered, not begun: both are made in this frame
        if (this.timelineTime == FINISHED_ANIMATING) return true;
        if (this.timelineTime < this.timeline.lastAnimationEndTime()) return false;
        LoopType loop = this.animationPoint.loopType();
        if (loop == LoopType.DEFAULT) loop = this.animationPoint.animation().loopType();    // thenPlay: as the clip file says
        return loop == LoopType.PLAY_ONCE;
    }

    /**
     * GeckoLib 4 let a clip run on when it was triggered again while it played or held its last frame; GeckoLib 5
     * starts it over from its first frame. A clip that has played out starts again in both.
     */
    @Override
    public boolean triggerAnimation(String animName) {
        RawAnimation clip = this.triggerableAnimations.get().get(animName);
        if (clip != null && clip == this.currentRawAnimation && this.triggeredAnimTime >= 0 && !triggeredClipOver()
                && this.animationPoint != null) return true;
        return super.triggerAnimation(animName);
    }

    /** GeckoLib 4's {@code setAnimationSpeedHandler}: the playback speed, asked once a frame. */
    public FastController<T> setAnimationSpeedHandler(Function<T, Double> handler) {
        this.speedHandler = handler;
        return this;
    }

    /** GeckoLib 4's {@code forceAnimationReset}: restart the playing clip on the next {@code setAnimation}. */
    public void forceAnimationReset() {
        this.currentRawAnimation = null;
    }

    /** GeckoLib 4's {@code transitionLength(ticks)}: the blend in for the next clip. */
    public FastController<T> transitionLength(int ticks) {
        this.blendIn = ticks;
        setTransitionTicks(ticks);
        return this;
    }

    /**
     * The blend in this track gives its next clip, in clip ticks: what the constructor or {@link #transitionLength}
     * was given last. A blend set through GeckoLib's own {@code setTransitionTicks} is not seen here.
     */
    public double blendInTicks() {
        return this.blendIn;
    }

    public State getAnimationState() {
        if (this.playState == PlayState.STOP || this.timeline == null || this.animationPoint == null)
            return State.STOPPED;
        if (this.playState == PlayState.PAUSE)
            return State.PAUSED;
        return isTransitioning() ? State.TRANSITIONING : State.RUNNING;
    }

    /** The clip on screen and where it is, or null when stopped (GeckoLib 4's {@code getCurrentAnimation}). */
    public @Nullable AnimationPoint getCurrentAnimation() {
        return this.animationPoint;
    }

    /**
     * One per clip start: GeckoLib 5 makes a new timeline whenever a clip starts or starts again; null when none.
     * Tell a new start by this, never by {@link #getCurrentAnimation()}, which is made anew as the clip's time moves.
     */
    public @Nullable Object clipStart() {
        return this.timeline;
    }

    /**
     * A key's plain number as the clip file wrote it (GeckoLib 4: {@code value.get()}). GeckoLib 5 asks a key for its
     * number with the playing track's state; a plain number needs none. A key written as a formula gives 0 here.
     * Turns are already in radians with x and y negated, moves are as written (read in GeckoLib 5.5.7's loader).
     */
    public static double plain(com.geckolib.loading.math.MathValue value) {
        return value.isMutable() ? 0.0 : value.get(null);
    }

    /** The playing clip's time in ticks (GeckoLib 5 keeps seconds), or NaN when stopped. */
    public double clipTicks() {
        return this.animationPoint == null ? Double.NaN : this.animationPoint.animTime() * 20;
    }

    @Override
    protected boolean checkControllerState(T animatable, GeoRenderState renderState, AnimatableManager<T> manager, GeoModel<T> geoModel) {
        if (this.speedHandler != null) {
            Double speed = this.speedHandler.apply(this.animatable);
            if (speed != null && speed >= 0)
                setAnimationSpeed(speed);
        }
        boolean wasStopped = this.playState == PlayState.STOP;
        // PORT-CHECK: 1.21.1 rewrote the start of a blend into or out of a guard_, smith_, lib_ or talk clip to the
        // nearest way of writing the same pose (EulerForms.nearest on the three angles), so an arm that had swung
        // right round did not whirl back. GeckoLib 5 blends from this track's last clip with no place seen to do
        // that: watch those blends in game.
        boolean animating = super.checkControllerState(animatable, renderState, manager, geoModel);
        if (this.playState == PlayState.STOP && !wasStopped) {
            // GeckoLib 4: a track its handler stopped started its clip afresh (blending in) when asked for it again.
            // GeckoLib 5 keeps the clip and parks its timeline at the end, so asking for the same clip again went on
            // from there: a walk that had sat out a meal or a chair came back frozen, the villager sliding (QA 11-29).
            this.currentRawAnimation = null;
        }
        return animating;
    }
}
