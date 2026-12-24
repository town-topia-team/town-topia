package com.alex.test.animation;

import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.object.LoopType;
import software.bernie.geckolib.animation.object.PlayState;
import software.bernie.geckolib.animation.state.AnimationPoint;
import software.bernie.geckolib.animation.state.AnimationTimeline;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.animation.state.ControllerState;
import software.bernie.geckolib.cache.animation.Animation;
import software.bernie.geckolib.loading.math.MolangQueries.Actor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A villager animation track (GeckoLib 5).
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
 *   <li>{@link #sizedBy}: how big a talk's moves are drawn.</li>
 * </ul>
 * Clip lengths and times in GeckoLib 5 are seconds; {@link #clipTicks} gives ticks as GeckoLib 4 did.
 *
 * <p>How the tracks are blended and laid over each other is {@link TrackPosing}'s, by the rules of 1.21.1; this class keeps
 * what each track showed last for it.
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

    /** See {@link #sizer}. Done on the clip's own angles, before any blend, so blends in and out start from what was shown. */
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
     * <p>GeckoLib 5 asks a track's handler only while nothing is triggered on it, and nothing but a stop from
     * outside or the next trigger ends a trigger (read in its {@code checkControllerState}). A track with loops of
     * its own (a merchant's body, the Warlord) so blended from a triggered clip to the rest pose and stood in it,
     * and a track that only plays triggered clips never stopped. Every track therefore asks to be heard during
     * triggered clips, and this answers in the handler's place until the clip is over: GeckoLib 4 did not ask it
     * then either.
     */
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
     * Turns are already in radians with x and y negated, moves are as written (read in GeckoLib 5.4.6's loader).
     */
    public static double plain(software.bernie.geckolib.loading.math.MathValue value) {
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
        this.model = geoModel;
        boolean animating;
        if (menuDraw(renderState)) {
            // No time passes for this drawing, and the next one in the world counts on from the last one there.
            double world = this.lastAnimatableAge;
            this.lastAnimatableAge = renderState.getAnimatableAge();
            animating = super.checkControllerState(animatable, renderState, manager, geoModel);
            this.lastAnimatableAge = world;
        } else {
            animating = super.checkControllerState(animatable, renderState, manager, geoModel);
        }
        if (this.playState == PlayState.STOP && !wasStopped) {
            // GeckoLib 4: a track its handler stopped started its clip afresh (blending in) when asked for it again.
            // GeckoLib 5 keeps the clip and parks its timeline at the end, so asking for the same clip again went on
            // from there: a walk that had sat out a meal or a chair came back frozen, the villager sliding (QA 11-29).
            this.currentRawAnimation = null;
        }
        return animating;
    }

    /**
     * Whether this drawing is one in a menu, at the end of the tick (the villager's own screen), between two in the
     * world. GeckoLib 5.4.6 counts time on from whichever drawing came last, so the villager standing behind its open
     * screen moved about three times too fast. GeckoLib 5.5.7 leaves such drawings out, by this same rule.
     */
    protected static boolean menuDraw(GeoRenderState renderState) {
        return renderState.getPartialTick() == 1f
                && net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false) != 1f;
    }

    // ---- what TrackPosing needs of a track: what it shows this frame, what it showed last, where its blend started

    private @Nullable GeoModel<T> model;
    /** The pose (see {@link TrackPosing}) this track last gave each bone. */
    private final Map<String, float[]> shown = new HashMap<>();
    /** The bones it moved in the frame before this one, and in this one so far (two sets swapped, no garbage). */
    private Set<String> movedLast = new HashSet<>(), movedNow = new HashSet<>();
    private double lastAge = Double.NEGATIVE_INFINITY;
    /** Where the blend in now on started, by bone, and which blend that is: a clip start and a stage of its timeline. */
    private Map<String, float[]> blendFrom = new HashMap<>();
    private @Nullable Object blendStart;
    private int blendStage = -1;
    /** The clip that ran last (not one still blending in). */
    private @Nullable String ranLast;

    @Override
    public @Nullable ControllerState extractControllerState(T animatable, GeoRenderState renderState, AnimatableManager<T> manager,
                                                            Actor<T> actor, GeoModel<T> geoModel) {
        ControllerState state = super.extractControllerState(animatable, renderState, manager, actor, geoModel);
        TrackPosing.note(renderState, manager, this, posed(state));
        return state;
    }

    /** What to show of {@code state}: nothing for a stopped track or a clip that has played out, as on GeckoLib 4. */
    private TrackPosing.@Nullable Posed posed(@Nullable ControllerState state) {
        if (state == null || this.playState == PlayState.STOP || this.timeline == null || this.animationPoint == null) return null;
        int stage = this.timeline.getStageIndex(this.timelineTime);
        AnimationTimeline.Stage now = this.timeline.stages()[stage];
        double blend = now.isTransition() ? Math.clamp((this.timelineTime - now.startTime()) / (now.endTime() - now.startTime()), 0, 1) : -1;
        if (blend >= 0 && stage == this.timeline.stages().length - 1) {
            // GeckoLib 5's way back to rest, at the end of every timeline. A clip that holds its last frame stands at its start.
            LoopType loop = this.animationPoint.loopType();
            if (loop == LoopType.DEFAULT) loop = this.animationPoint.animation().loopType();
            if (loop != LoopType.HOLD_ON_LAST_FRAME) return null;
            blend = -1;
        }
        if (blend >= 0 && this.animationPoint.animTime() != 0) {
            // GeckoLib 5.4.6 puts the second clip of a chain (sit down, then sit) somewhere past its start while it
            // blends in, then jumps to its first frame. It waits on its first frame, as in 1.21.1 and GeckoLib 5.5.7.
            AnimationPoint at = this.animationPoint;
            this.animationPoint = AnimationPoint.createFor(at.animation(), at.easingOverride(), at.loopType(), 0);
            state = new ControllerState(this.animationPoint, state.prevAnimationPoint(), state.transitionTime(), state.transitionTicks(),
                    state.additive(), state.easingOverride(), state.renderState(), state.queryValues());
        }
        return new TrackPosing.Posed(state, this.timeline, stage, blend, clipSize());
    }

    /** A frame begins. Drawn twice at the same time (two views of one villager) is one frame. */
    final void nextFrame(double age) {
        if (age == this.lastAge) return;
        Set<String> swap = this.movedLast;
        this.movedLast = this.movedNow;
        this.movedNow = swap;
        this.movedNow.clear();
        if (age - this.lastAge > 2 || age < this.lastAge) this.movedLast.clear();    // not drawn for a while: that pose is old
        this.lastAge = age;
    }

    final void applied(String bone, float[] pose) {
        this.movedNow.add(bone);
        System.arraycopy(pose, 0, this.shown.computeIfAbsent(bone, b -> new float[9]), 0, 9);
    }

    /** What this track itself put on {@code bone} in the frame before this one; null when it did not. */
    final float @Nullable [] shownLast(String bone) {
        return this.movedLast.contains(bone) ? this.shown.get(bone) : null;
    }

    final boolean blendsAnew(@Nullable Object clipStart, int stage) {
        return clipStart != this.blendStart || stage != this.blendStage;
    }

    final Map<String, float[]> newBlend(@Nullable Object clipStart, int stage) {
        this.blendStart = clipStart;
        this.blendStage = stage;
        this.blendFrom = new HashMap<>();
        return this.blendFrom;
    }

    final float @Nullable [] blendFrom(String bone) {
        return this.blendFrom.get(bone);
    }

    final void runs(String clip) {
        this.ranLast = clip;
    }

    /**
     * Whether the blend into {@code clip} starts from the same pose written in the angles nearest to where it goes. One pose
     * can be written as three angles in more than one way (x + 180, 180 - y, z + 180, and whole turns more); clips that swing
     * an arm right round end in another way of writing than the next one starts in, and the arm whirled round on its way.
     */
    protected boolean turnsShortWay(String clip) {
        return wideSwings(clip) || this.ranLast != null && wideSwings(this.ranLast);
    }

    /** The guard's, the smith's, the readers' and the talk clips: their arms go right round over the shoulder. */
    private static boolean wideSwings(String clip) {
        return clip.startsWith(GuardClips.PREFIX) || clip.startsWith("smith_") || clip.startsWith("lib_") || TalkClips.isTalk(clip);
    }

    /** A blend in begins: {@code from} has each bone's start (turn x, y, z first, radians, off the model's own), to be changed here. */
    protected void readyBlend(Map<String, float[]> from) {
    }

    /** Another clip of this track's model, or null before the first frame. */
    protected final @Nullable Animation clip(String name) {
        return this.model == null ? null : this.model.getBakedAnimation(this.animatable, name);
    }
}
