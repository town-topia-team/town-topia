package com.alex.test.animation;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.core.Direction.Axis;
import org.slf4j.Logger;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationProcessor;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.BoneAnimationQueue;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.animation.keyframe.event.CustomInstructionKeyframeEvent;
import software.bernie.geckolib.animation.keyframe.event.ParticleKeyframeEvent;
import software.bernie.geckolib.animation.keyframe.event.SoundKeyframeEvent;
import software.bernie.geckolib.animation.keyframe.event.data.CustomInstructionKeyframeData;
import software.bernie.geckolib.animation.keyframe.event.data.KeyFrameData;
import software.bernie.geckolib.animation.keyframe.event.data.ParticleKeyframeData;
import software.bernie.geckolib.animation.keyframe.event.data.SoundKeyframeData;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.math.MathParser;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.math.MolangQueries;
import software.bernie.geckolib.loading.math.value.Constant;
import software.bernie.geckolib.model.GeoModel;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * An animation track (GeckoLib {@link AnimationController}) that gives GeckoLib 4.8.4's pose
 * without its per-frame waste (plain villager FPS plan, V1). {@link #process} is GeckoLib's own,
 * copied, with three changes that leave every number the same:
 * <ul>
 *   <li>GeckoLib throws away and rebuilds a queue for every bone of the model (74, with nine
 *       lists each) every frame for every playing track. Here each bone keeps one queue, emptied
 *       and handed out only when the clip keys that bone (about a dozen).</li>
 *   <li>A stopped track kept last frame's 74 emptied queues, which the posing step then polled
 *       nine times each, every frame, forever. Here a stopped track has none.</li>
 *   <li>GeckoLib finds the key under the playhead by walking the channel from its first key.
 *       Here the walk starts where it ended last frame, when nothing before that point can be
 *       the answer (same sums in the same order, so the same doubles).</li>
 *   <li>Since 12-25 (round N2 of the 400-villagers plan, {@code /villagerfps anim flat on|off}) the keys are read
 *       from a {@link FlatClip}, plain numbers side by side, and the answers go straight to the bones
 *       ({@link #applyFlat}): no queues, no points, no names. Off, the queues above are used.</li>
 * </ul>
 * Off ({@link FastPose#on} false) it is GeckoLib's own controller. A GeckoLib piece missing at
 * run time turns fast posing off ({@link FastPose#broken}) instead of crashing.
 */
public class FastController<T extends GeoAnimatable> extends AnimationController<T> {
    private static final Logger LOGGER = LogUtils.getLogger();

    // GeckoLib keeps these two private; while fast, this copy of process keeps its own.
    private boolean justStopped = true;
    private final Set<KeyFrameData> executedKeyFrames = new ObjectOpenHashSet<>();

    /** One queue per bone name, emptied and handed out to boneAnimationQueues when a clip keys that bone. */
    private final Map<String, BoneAnimationQueue> queuePool = new Object2ObjectOpenHashMap<>();

    /** The clip time Molang's query.anim_time reads, in seconds (GeckoLib: a new lambda per frame). */
    private double animTimeNow;
    private final DoubleSupplier animTimeReader = () -> this.animTimeNow;

    /** Set by the client's fast posing step around the tracks of one villager: his rig's bones; null: the queues are asked for. */
    @Nullable
    public static RigBones rig;
    /** Set along with it: {@code /villagerfps anim check} runs, the queues are filled as well. */
    public static boolean queuesToo;
    /** This frame's answers of {@link FlatClip}, nine per keyed bone, and that bone's number (-1: left alone). Shared: used at once. */
    private static float[] flatValues = new float[0];
    private static int[] flatBones = new int[0];
    /** The clip those answers are of; null: this track's answers are in the queues, or it has none. */
    @Nullable
    private FlatClip flatNow;
    /** Per number of {@link #searchClip}: the key {@link FlatClip} found last. */
    private int[] flatHint = new int[0];

    /** The clip this track played last. */
    @Nullable
    private Animation searchClip;
    /** The clip the search memory below belongs to. */
    @Nullable
    private Animation searchedClip;
    /** Per channel (bone index x 9 + channel): the key the last search stopped at. */
    private int[] searchIndex = new int[0];
    /** Per channel: the keys' lengths summed before {@link #searchIndex}, in GeckoLib's order. */
    private double[] searchBefore = new double[0];
    /** Per channel: the latest end time of any key before {@link #searchIndex}. */
    private double[] searchPassed = new double[0];
    /** The last search's answer: the key and how far into it (GeckoLib's KeyframeLocation). */
    private Keyframe<MathValue> foundFrame;
    private double foundStart;

    /**
     * Plan W0 (docs/plans/2026-10-22-hundred-villagers-fps.md): while the client's fast posing step
     * times a sampled villager it sets this, and each track's "what should play now" check (its state
     * handler) adds its time to {@link #checkNanos}. Render thread only; off, nothing is timed.
     */
    public static boolean timeChecks;
    public static long checkNanos;

    /** How far from the rest pose this track draws a clip's upper body, by the clip's name (talk moves); null: as the clip is. */
    @Nullable
    private java.util.function.ToDoubleBiFunction<T, String> sizer;
    /** ... for the clip now, and for the bone now: 1, or less for a bone {@code TalkMoves.sized} names. */
    private double clipSize = 1, boneSize = 1;
    /** The bone is moved less too, not only turned less. */
    private boolean sizesPlace;

    /** See {@link #sizer}. Done on the clip's own angles, before any blend, so blends in and out start from what was shown. */
    public FastController<T> sizedBy(java.util.function.ToDoubleBiFunction<T, String> sizer) {
        this.sizer = sizer;
        return this;
    }

    private void sizeClip(Animation clip) {
        this.boneSize = 1;
        this.clipSize = this.sizer == null ? 1 : this.sizer.applyAsDouble(this.animatable, clip.name());
    }

    private void sizeBone(String bone) {
        this.boneSize = this.clipSize == 1 || !com.alex.test.village.social.TalkMoves.sized(bone) ? 1 : this.clipSize;
        this.sizesPlace = this.boneSize != 1 && com.alex.test.village.social.TalkMoves.sizedPlace(bone);
    }

    /** {@code point} drawn {@link #boneSize} of the way from the channel's last key, which in a talk move is the rest pose. */
    private AnimationPoint sized(List<Keyframe<MathValue>> frames, AnimationPoint point, boolean isRotation, Axis axis) {
        if (!isRotation && !this.sizesPlace) return point;
        this.foundFrame = frames.getLast();
        double rest = point(isRotation, axis).animationEndValue();
        return new AnimationPoint(point.keyFrame(), point.currentTick(), point.transitionLength(),
                rest + (point.animationStartValue() - rest) * this.boneSize,
                rest + (point.animationEndValue() - rest) * this.boneSize);
    }

    public FastController(T animatable, String name, int transitionTicks, AnimationStateHandler<T> handler) {
        super(animatable, name, transitionTicks, handler);
    }

    /** The villager's tick, and how many changes he had been sent, when this track last had nothing to play. */
    private int idleTick = Integer.MIN_VALUE, idleChanges;

    /**
     * What this track should play. Changed (12-25): a track with nothing to play is asked once a tick, not at every
     * picture, and again at once when the server sent a change ({@code NpcEntity.changesSeen}). Not the walk and the
     * sitting and sleeping track: those let go for single pictures while another one starts.
     */
    private PlayState ask(AnimationState<T> state) {
        if (!FastPose.lean || this instanceof PhasedLoopController || this.triggeredAnimation != null
                || !(this.animatable instanceof com.alex.test.entity.NpcEntity npc))
            return super.handleAnimationState(state);
        boolean idle = npc.tickCount == idleTick && npc.changesSeen == idleChanges && this.animationState == State.STOPPED;
        if (idle && !queuesToo) return PlayState.STOP;
        PlayState answer = super.handleAnimationState(state);
        if (idle) FastPose.checkedIdle(answer == PlayState.STOP);
        idleTick = answer == PlayState.STOP ? npc.tickCount : Integer.MIN_VALUE;
        idleChanges = npc.changesSeen;
        return answer;
    }

    @Override
    protected PlayState handleAnimationState(AnimationState<T> state) {
        if (!timeChecks) return ask(state);
        long start = System.nanoTime();
        try {
            return ask(state);
        } finally {
            checkNanos += System.nanoTime() - start;
        }
    }

    /** The blend in this track gives its next clip, in clip ticks. */
    public double blendInTicks() {
        return this.transitionLength;
    }

    /** GeckoLib's processor sets this before each {@link #process}; the client's fast processor calls this. */
    public void justStarting(boolean starting) {
        this.isJustStarting = starting;
    }

    /** The easing override for the animatable, as GeckoLib's processor reads it per bone. */
    @Nullable
    public EasingType easingOverride() {
        return this.overrideEasingTypeFunction.apply(this.animatable);
    }

    @Override
    public void process(GeoModel<T> model, AnimationState<T> state, Map<String, GeoBone> bones,
                        Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        FastPose.Mode mode = FastPose.mode();
        if (mode == FastPose.Mode.GECKO) {
            super.process(model, state, bones, snapshots, seekTime, crashWhenCantFindBone);
            return;
        }
        if (mode == FastPose.Mode.SAFE) {
            safeProcess(model, state, bones, snapshots, seekTime, crashWhenCantFindBone);
            return;
        }
        try {
            fastProcess(model, state, bones, snapshots, seekTime, crashWhenCantFindBone);
        } catch (LinkageError e) {
            // A newer GeckoLib without a field or method this copy uses: GeckoLib's own from next frame.
            FastPose.broken(e);
        }
    }

    // The bones handed to GeckoLib's own process in safe posing: only those any clip keys.
    private Map<String, GeoBone> safeBones;
    private Map<String, GeoBone> safeBonesFrom;
    private Set<String> safeBonesKeyed;

    /**
     * Safe posing (plan step 0c, docs/plans/2026-10-22-hundred-villagers-fps.md), for a GeckoLib
     * whose posing code is not the code {@link #fastProcess} copied: GeckoLib's own {@code process},
     * handed only the bones any loaded clip keys ({@link FastPose#keyedBones}), so it builds a
     * queue for those ~22 bones instead of every bone of the model; and a stopped track's leftover
     * queues are emptied, so the posing step does not poll them every frame. Same pose by
     * construction; only public GeckoLib parts.
     */
    private void safeProcess(GeoModel<T> model, AnimationState<T> state, Map<String, GeoBone> bones,
                             Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        try {
            super.process(model, state, keyedOnly(bones), snapshots, seekTime, crashWhenCantFindBone);
            if (getAnimationState() == State.STOPPED) {
                Map<String, BoneAnimationQueue> queues = getBoneAnimationQueues();
                if (!queues.isEmpty()) queues.clear();
            }
        } catch (LinkageError e) {
            FastPose.broken(e);
        }
    }

    private Map<String, GeoBone> keyedOnly(Map<String, GeoBone> bones) {
        Set<String> keyed = FastPose.keyedBones();
        if (keyed.isEmpty()) return bones;                    // no clips loaded yet: GeckoLib's full set
        if (bones != this.safeBonesFrom || keyed != this.safeBonesKeyed) {
            Map<String, GeoBone> picked = new Object2ObjectOpenHashMap<>();
            for (Map.Entry<String, GeoBone> entry : bones.entrySet())
                if (keyed.contains(entry.getKey())) picked.put(entry.getKey(), entry.getValue());
            this.safeBones = picked;
            this.safeBonesFrom = bones;
            this.safeBonesKeyed = keyed;
        }
        return this.safeBones;
    }

    /** GeckoLib 4.8.4's {@code AnimationController.process}, line for line except where marked. */
    private void fastProcess(GeoModel<T> model, AnimationState<T> state, Map<String, GeoBone> bones,
                             Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        double adjustedTick = adjustTick(seekTime);
        this.lastModel = model;
        this.flatNow = null;
        shownTurn++;                                // what this track showed last frame: a new clip blends from that
        if (seekTime - lastSeek > 2 || seekTime < lastSeek) shownTurn++;           // not drawn for a while: that pose is old
        lastSeek = seekTime;

        if (this.animationState == State.TRANSITIONING && adjustedTick >= this.transitionLength) {
            this.shouldResetTick = true;
            this.animationState = State.RUNNING;
            adjustedTick = adjustTick(seekTime);
        }

        PlayState playState = handleAnimationState(state);

        if (playState == PlayState.STOP || (this.currentAnimation == null && this.animationQueue.isEmpty())) {
            this.animationState = State.STOPPED;
            this.justStopped = true;
            // Changed: GeckoLib leaves last frame's emptied queues here for the processor to poll.
            this.boneAnimationQueues.clear();
            return;
        }

        // Changed: GeckoLib's createInitialQueues (a new queue for every bone). Queues are handed
        // out below, only to the bones the clip keys; an unkeyed bone's queue stayed empty anyway.
        this.boneAnimationQueues.clear();

        if (this.justStartedTransition && (this.shouldResetTick || this.justStopped)) {
            this.justStopped = false;
            adjustedTick = adjustTick(seekTime);

            if (this.currentAnimation == null)
                this.animationState = State.TRANSITIONING;
        }
        else if (this.currentAnimation == null) {
            this.shouldResetTick = true;
            this.animationState = State.TRANSITIONING;
            this.justStartedTransition = true;
            this.needsAnimationReload = false;
            adjustedTick = adjustTick(seekTime);
        }
        else if (this.animationState != State.TRANSITIONING) {
            this.animationState = State.RUNNING;
        }

        if (getAnimationState() == State.RUNNING) {
            processCurrentAnimation(adjustedTick, seekTime, bones, crashWhenCantFindBone);
        }
        else if (this.animationState == State.TRANSITIONING) {
            if (this.lastPollTime != seekTime && (adjustedTick == 0 || this.isJustStarting)) {
                this.justStartedTransition = false;
                this.lastPollTime = seekTime;
                this.currentAnimation = this.animationQueue.poll();

                this.executedKeyFrames.clear();

                if (this.currentAnimation == null)
                    return;

                saveSnapshotsForAnimation(this.currentAnimation, snapshots);
            }

            if (this.currentAnimation != null) {
                setAnimTime(0);
                sizeClip(this.currentAnimation.animation());
                if (flatBlend(this.currentAnimation.animation(), adjustedTick, crashWhenCantFindBone) && !queuesToo)
                    return;

                for (BoneAnimation boneAnimation : this.currentAnimation.animation().boneAnimations()) {
                    sizeBone(boneAnimation.boneName());
                    BoneSnapshot boneSnapshot = this.boneSnapshots.get(boneAnimation.boneName());
                    GeoBone bone = bones.get(boneAnimation.boneName());

                    if (boneSnapshot == null)
                        continue;

                    if (bone == null) {
                        if (crashWhenCantFindBone)
                            throw new RuntimeException("Could not find bone: " + boneAnimation.boneName());

                        continue;
                    }

                    BoneAnimationQueue boneAnimationQueue = queueFor(bone);
                    KeyframeStack<Keyframe<MathValue>> rotationKeyFrames = boneAnimation.rotationKeyFrames();
                    KeyframeStack<Keyframe<MathValue>> positionKeyFrames = boneAnimation.positionKeyFrames();
                    KeyframeStack<Keyframe<MathValue>> scaleKeyFrames = boneAnimation.scaleKeyFrames();

                    if (!rotationKeyFrames.xKeyframes().isEmpty()) {
                        boneAnimationQueue.addNextRotation(null, adjustedTick, this.transitionLength, boneSnapshot, bone.getInitialSnapshot(),
                                pointAtStart(rotationKeyFrames.xKeyframes(), true, Axis.X),
                                pointAtStart(rotationKeyFrames.yKeyframes(), true, Axis.Y),
                                pointAtStart(rotationKeyFrames.zKeyframes(), true, Axis.Z));
                    }

                    if (!positionKeyFrames.xKeyframes().isEmpty()) {
                        boneAnimationQueue.addNextPosition(null, adjustedTick, this.transitionLength, boneSnapshot,
                                pointAtStart(positionKeyFrames.xKeyframes(), false, Axis.X),
                                pointAtStart(positionKeyFrames.yKeyframes(), false, Axis.Y),
                                pointAtStart(positionKeyFrames.zKeyframes(), false, Axis.Z));
                    }

                    if (!scaleKeyFrames.xKeyframes().isEmpty()) {
                        boneAnimationQueue.addNextScale(null, adjustedTick, this.transitionLength, boneSnapshot,
                                pointAtStart(scaleKeyFrames.xKeyframes(), false, Axis.X),
                                pointAtStart(scaleKeyFrames.yKeyframes(), false, Axis.Y),
                                pointAtStart(scaleKeyFrames.zKeyframes(), false, Axis.Z));
                    }
                }
            }
        }
    }

    /** GeckoLib 4.8.4's {@code processCurrentAnimation}; keyframes found by {@link #search}. */
    private void processCurrentAnimation(double adjustedTick, double seekTime, Map<String, GeoBone> bones,
                                         boolean crashWhenCantFindBone) {
        if (adjustedTick >= this.currentAnimation.animation().length()) {
            if (this.currentAnimation.loopType().shouldPlayAgain(this.animatable, this, this.currentAnimation.animation())) {
                if (this.animationState != State.PAUSED) {
                    this.shouldResetTick = true;

                    adjustedTick = adjustTick(seekTime);
                    this.executedKeyFrames.clear();
                }
            }
            else {
                AnimationProcessor.QueuedAnimation nextAnimation = this.animationQueue.peek();

                this.executedKeyFrames.clear();

                if (nextAnimation == null) {
                    this.animationState = State.STOPPED;

                    return;
                }
                else {
                    this.animationState = State.TRANSITIONING;
                    this.shouldResetTick = true;
                    adjustedTick = adjustTick(seekTime);
                    this.currentAnimation = this.animationQueue.poll();
                }
            }
        }

        setAnimTime(adjustedTick / 20d);

        Animation clip = this.currentAnimation.animation();
        BoneAnimation[] boneAnimations = clip.boneAnimations();
        if (clip != this.searchClip) {
            this.searchClip = clip;
            Arrays.fill(this.flatHint, 0);
        }
        sizeClip(clip);
        boolean queues = !flatPlay(clip, adjustedTick, crashWhenCantFindBone) || queuesToo;
        if (queues) searchFor(clip);

        for (int b = 0; queues && b < boneAnimations.length; b++) {
            BoneAnimation boneAnimation = boneAnimations[b];
            sizeBone(boneAnimation.boneName());
            GeoBone bone = bones.get(boneAnimation.boneName());

            if (bone == null) {
                if (crashWhenCantFindBone)
                    throw new RuntimeException("Could not find bone: " + boneAnimation.boneName());

                continue;
            }

            BoneAnimationQueue boneAnimationQueue = queueFor(bone);
            KeyframeStack<Keyframe<MathValue>> rotationKeyFrames = boneAnimation.rotationKeyFrames();
            KeyframeStack<Keyframe<MathValue>> positionKeyFrames = boneAnimation.positionKeyFrames();
            KeyframeStack<Keyframe<MathValue>> scaleKeyFrames = boneAnimation.scaleKeyFrames();
            int slot = b * 9;

            if (!rotationKeyFrames.xKeyframes().isEmpty()) {
                boneAnimationQueue.addRotations(
                        pointAt(rotationKeyFrames.xKeyframes(), adjustedTick, true, Axis.X, slot),
                        pointAt(rotationKeyFrames.yKeyframes(), adjustedTick, true, Axis.Y, slot + 1),
                        pointAt(rotationKeyFrames.zKeyframes(), adjustedTick, true, Axis.Z, slot + 2));
            }

            if (!positionKeyFrames.xKeyframes().isEmpty()) {
                boneAnimationQueue.addPositions(
                        pointAt(positionKeyFrames.xKeyframes(), adjustedTick, false, Axis.X, slot + 3),
                        pointAt(positionKeyFrames.yKeyframes(), adjustedTick, false, Axis.Y, slot + 4),
                        pointAt(positionKeyFrames.zKeyframes(), adjustedTick, false, Axis.Z, slot + 5));
            }

            if (!scaleKeyFrames.xKeyframes().isEmpty()) {
                boneAnimationQueue.addScales(
                        pointAt(scaleKeyFrames.xKeyframes(), adjustedTick, false, Axis.X, slot + 6),
                        pointAt(scaleKeyFrames.yKeyframes(), adjustedTick, false, Axis.Y, slot + 7),
                        pointAt(scaleKeyFrames.zKeyframes(), adjustedTick, false, Axis.Z, slot + 8));
            }
        }

        adjustedTick += this.transitionLength;

        for (SoundKeyframeData keyframeData : clip.keyFrames().sounds()) {
            if (adjustedTick >= keyframeData.getStartTick() && this.executedKeyFrames.add(keyframeData)) {
                if (this.soundKeyframeHandler == null) {
                    LOGGER.warn("Sound Keyframe found for {} -> {}, but no keyframe handler registered",
                            this.animatable.getClass().getSimpleName(), getName());

                    break;
                }

                this.soundKeyframeHandler.handle(new SoundKeyframeEvent<>(this.animatable, adjustedTick, this, keyframeData));
            }
        }

        for (ParticleKeyframeData keyframeData : clip.keyFrames().particles()) {
            if (adjustedTick >= keyframeData.getStartTick() && this.executedKeyFrames.add(keyframeData)) {
                if (this.particleKeyframeHandler == null) {
                    LOGGER.warn("Particle Keyframe found for {} -> {}, but no keyframe handler registered",
                            this.animatable.getClass().getSimpleName(), getName());

                    break;
                }

                this.particleKeyframeHandler.handle(new ParticleKeyframeEvent<>(this.animatable, adjustedTick, this, keyframeData));
            }
        }

        for (CustomInstructionKeyframeData keyframeData : clip.keyFrames().customInstructions()) {
            if (adjustedTick >= keyframeData.getStartTick() && this.executedKeyFrames.add(keyframeData)) {
                if (this.customKeyframeHandler == null) {
                    LOGGER.warn("Custom Instruction Keyframe found for {} -> {}, but no keyframe handler registered",
                            this.animatable.getClass().getSimpleName(), getName());

                    break;
                }

                this.customKeyframeHandler.handle(new CustomInstructionKeyframeEvent<>(this.animatable, adjustedTick, this, keyframeData));
            }
        }

        if (this.transitionLength == 0 && this.shouldResetTick && this.animationState == State.TRANSITIONING)
            this.currentAnimation = this.animationQueue.poll();
    }

    // ---------------------------------------------------------------------------------
    // Plain numbers instead of queues (FlatClip)
    // ---------------------------------------------------------------------------------

    /** {@code clip} as plain numbers, if this frame is drawn that way: its bones' numbers are in {@link #flatBones} then. */
    @Nullable
    private FlatClip flat(Animation clip, boolean crashWhenCantFindBone) {
        RigBones bones = rig;
        if (bones == null || !FastPose.flat || crashWhenCantFindBone) return null;
        FlatClip flat = FlatClip.of(clip);
        if (flat == FlatClip.NONE) return null;
        int n = flat.bones.length;
        if (flatBones.length < n) {
            flatBones = new int[n];
            flatValues = new float[n * 9];
        }
        System.arraycopy(bones.slots(flat), 0, flatBones, 0, n);
        return flat;
    }

    /** The playing clip's answers at {@code tick}, as {@link #processCurrentAnimation}'s queues hold them and the posing step eases them. */
    private boolean flatPlay(Animation clip, double tick, boolean crashWhenCantFindBone) {
        FlatClip flat = flat(clip, crashWhenCantFindBone);
        if (flat == null) return false;
        if (this.flatHint.length < flat.channels.length) this.flatHint = new int[flat.channels.length];
        EasingType easing = easingOverride();
        FlatClip.Channel[] channels = flat.channels;
        for (int b = 0; b < flat.bones.length; b++) {
            if (flatBones[b] < 0) continue;
            sizeBone(flat.bones[b]);
            int groups = flat.groups[b];
            for (int group = 0; group < 3; group++) {
                if ((groups & 1 << group) == 0) continue;
                double size = group == 0 || this.sizesPlace ? this.boneSize : 1;
                int at = b * 9 + group * 3;
                flatValues[at] = (float) channels[at].at(tick, this.flatHint, at, easing, size);
                flatValues[at + 1] = (float) channels[at + 1].at(tick, this.flatHint, at + 1, easing, size);
                flatValues[at + 2] = (float) channels[at + 2].at(tick, this.flatHint, at + 2, easing, size);
            }
        }
        this.flatNow = flat;
        return true;
    }

    /** The blend into {@code clip} at {@code tick}: from the saved states to the clip's first values. */
    private boolean flatBlend(Animation clip, double tick, boolean crashWhenCantFindBone) {
        FlatClip flat = flat(clip, crashWhenCantFindBone);
        if (flat == null) return false;
        EasingType easing = easingOverride();
        FlatClip.Channel[] channels = flat.channels;
        for (int b = 0; b < flat.bones.length; b++) {
            BoneSnapshot from = this.boneSnapshots.get(flat.bones[b]);
            if (from == null) flatBones[b] = -1;
            if (flatBones[b] < 0) continue;
            sizeBone(flat.bones[b]);
            int groups = flat.groups[b], at = b * 9, rest = flatBones[b] * 9;
            if ((groups & FlatClip.TURNED) != 0) {
                flatValues[at] = blend(tick, from.getRotX() - rig.rest[rest], channels[at].opening(this.boneSize), easing);
                flatValues[at + 1] = blend(tick, from.getRotY() - rig.rest[rest + 1], channels[at + 1].opening(this.boneSize), easing);
                flatValues[at + 2] = blend(tick, from.getRotZ() - rig.rest[rest + 2], channels[at + 2].opening(this.boneSize), easing);
            }
            double size = this.sizesPlace ? this.boneSize : 1;
            if ((groups & FlatClip.MOVED) != 0) {
                flatValues[at + 3] = blend(tick, from.getOffsetX(), channels[at + 3].opening(size), easing);
                flatValues[at + 4] = blend(tick, from.getOffsetY(), channels[at + 4].opening(size), easing);
                flatValues[at + 5] = blend(tick, from.getOffsetZ(), channels[at + 5].opening(size), easing);
            }
            if ((groups & FlatClip.SIZED) != 0) {
                flatValues[at + 6] = blend(tick, from.getScaleX(), channels[at + 6].opening(size), easing);
                flatValues[at + 7] = blend(tick, from.getScaleY(), channels[at + 7].opening(size), easing);
                flatValues[at + 8] = blend(tick, from.getScaleZ(), channels[at + 8].opening(size), easing);
            }
        }
        this.flatNow = flat;
        return true;
    }

    private float blend(double tick, double from, double to, @Nullable EasingType easing) {
        if (easing != null)
            return (float) EasingType.lerpWithOverride(new AnimationPoint(null, tick, this.transitionLength, from, to), easing);
        return tick >= this.transitionLength ? (float) to : (float) net.minecraft.util.Mth.lerp(tick / this.transitionLength, from, to);
    }

    /** This frame's answers are plain numbers: {@link #applyFlat} puts them on the bones. */
    public boolean hasFlat() {
        return this.flatNow != null;
    }

    /**
     * Puts this frame's answers on the bones of {@link #rig}, as GeckoLib's posing step does from the queues.
     * {@code saved}: the villager's saved states by the bones' numbers; {@code calm}: cleared for each bone moved.
     */
    public void applyFlat(BoneSnapshot[] saved, boolean[] calm) {
        RigBones bones = rig;
        FlatClip flat = this.flatNow;
        float[] v = flatValues, rest = bones.rest;
        for (int b = 0; b < flat.bones.length; b++) {
            int number = flatBones[b];
            if (number < 0) continue;
            GeoBone bone = bones.bones[number];
            BoneSnapshot snapshot = saved[number];
            int groups = flat.groups[b], at = b * 9, r = number * 9;
            if (queuesToo) FastPose.checkedFlat(alreadyThere(bone, snapshot, groups, v, at, rest, r));
            if ((groups & FlatClip.TURNED) != 0) {
                float x = v[at] + rest[r], y = v[at + 1] + rest[r + 1], z = v[at + 2] + rest[r + 2];
                bone.setRotX(x);
                bone.setRotY(y);
                bone.setRotZ(z);
                snapshot.updateRotation(x, y, z);
                snapshot.startRotAnim();
            }
            if ((groups & FlatClip.MOVED) != 0) {
                bone.setPosX(v[at + 3]);
                bone.setPosY(v[at + 4]);
                bone.setPosZ(v[at + 5]);
                snapshot.updateOffset(v[at + 3], v[at + 4], v[at + 5]);
                snapshot.startPosAnim();
            }
            if ((groups & FlatClip.SIZED) != 0) {
                bone.setScaleX(v[at + 6]);
                bone.setScaleY(v[at + 7]);
                bone.setScaleZ(v[at + 8]);
                snapshot.updateScale(v[at + 6], v[at + 7], v[at + 8]);
                snapshot.startScaleAnim();
            }
            calm[number] = false;
            bones.loosen(number);
            noteApplied(number, snapshot);
        }
    }

    /**
     * {@code /villagerfps anim check}: the queues' answer for {@code bone} ({@code group} 0 turned, 1 moved, 2 size; as
     * eased, before the rest values) against the plain numbers'.
     */
    public void checkFlat(GeoBone bone, int group, float x, float y, float z) {
        FlatClip flat = this.flatNow;
        if (flat == null) return;
        for (int b = 0; b < flat.bones.length; b++) {
            if (!flat.bones[b].equals(bone.getName())) continue;
            int at = b * 9 + group * 3;
            boolean there = flatBones[b] >= 0 && (flat.groups[b] & 1 << group) != 0;
            FastPose.checkedFlat(there && same(flatValues[at], x) && same(flatValues[at + 1], y) && same(flatValues[at + 2], z));
            return;
        }
        FastPose.checkedFlat(false);
    }

    /** The check: {@link #applyFlat} is about to write what the queues' way has just written, on the bone and in its saved state. */
    private static boolean alreadyThere(GeoBone bone, BoneSnapshot saved, int groups, float[] v, int at, float[] rest, int r) {
        boolean same = true;
        if ((groups & FlatClip.TURNED) != 0) {
            float x = v[at] + rest[r], y = v[at + 1] + rest[r + 1], z = v[at + 2] + rest[r + 2];
            same = same(bone.getRotX(), x) && same(bone.getRotY(), y) && same(bone.getRotZ(), z)
                    && same(saved.getRotX(), x) && same(saved.getRotY(), y) && same(saved.getRotZ(), z)
                    && bone.hasRotationChanged() && saved.isRotAnimInProgress();
        }
        if ((groups & FlatClip.MOVED) != 0) {
            float x = v[at + 3], y = v[at + 4], z = v[at + 5];
            same &= same(bone.getPosX(), x) && same(bone.getPosY(), y) && same(bone.getPosZ(), z)
                    && same(saved.getOffsetX(), x) && same(saved.getOffsetY(), y) && same(saved.getOffsetZ(), z)
                    && bone.hasPositionChanged() && saved.isPosAnimInProgress();
        }
        if ((groups & FlatClip.SIZED) != 0) {
            float x = v[at + 6], y = v[at + 7], z = v[at + 8];
            same &= same(bone.getScaleX(), x) && same(bone.getScaleY(), y) && same(bone.getScaleZ(), z)
                    && same(saved.getScaleX(), x) && same(saved.getScaleY(), y) && same(saved.getScaleZ(), z)
                    && bone.hasScaleChanged() && saved.isScaleAnimInProgress();
        }
        return same;
    }

    private static boolean same(float a, float b) {
        return Float.floatToRawIntBits(a) == Float.floatToRawIntBits(b);
    }

    /**
     * The queue for {@code bone} this frame: the one already handed out if the clip keys the
     * bone twice (GeckoLib queues both points too), else this bone's kept queue, emptied.
     */
    private BoneAnimationQueue queueFor(GeoBone bone) {
        String name = bone.getName();
        BoneAnimationQueue queue = this.boneAnimationQueues.get(name);
        if (queue != null)
            return queue;
        queue = this.queuePool.get(name);
        if (queue == null || queue.bone() != bone) {
            // First time, or a resource reload baked new bones.
            queue = new BoneAnimationQueue(bone);
            this.queuePool.put(name, queue);
        } else {
            queue.rotationXQueue().clear();
            queue.rotationYQueue().clear();
            queue.rotationZQueue().clear();
            queue.positionXQueue().clear();
            queue.positionYQueue().clear();
            queue.positionZQueue().clear();
            queue.scaleXQueue().clear();
            queue.scaleYQueue().clear();
            queue.scaleZQueue().clear();
        }
        this.boneAnimationQueues.put(name, queue);
        return queue;
    }

    /** GeckoLib's {@code MathParser.setVariable(ANIM_TIME, () -> value)}, without a new lambda each time. */
    private void setAnimTime(double seconds) {
        this.animTimeNow = seconds;
        MathParser.setVariable(MolangQueries.ANIM_TIME, this.animTimeReader);
    }

    /** GeckoLib's {@code getAnimationPointAtTick(frames, 0, ...)} for a blend's target: a plain walk. */
    private AnimationPoint pointAtStart(List<Keyframe<MathValue>> frames, boolean isRotation, Axis axis) {
        scan(frames, 0);
        AnimationPoint point = point(isRotation, axis);
        return this.boneSize == 1 ? point : sized(frames, point, isRotation, axis);
    }

    /** GeckoLib's {@code getAnimationPointAtTick}, its key found by {@link #search}. */
    private AnimationPoint pointAt(List<Keyframe<MathValue>> frames, double tick, boolean isRotation, Axis axis, int slot) {
        search(frames, tick, slot);
        AnimationPoint point = point(isRotation, axis);
        return this.boneSize == 1 ? point : sized(frames, point, isRotation, axis);
    }

    /** The point for {@link #foundFrame} / {@link #foundStart}, as GeckoLib builds it. */
    private AnimationPoint point(boolean isRotation, Axis axis) {
        Keyframe<MathValue> currentFrame = this.foundFrame;
        double startValue = currentFrame.startValue().get();
        double endValue = currentFrame.endValue().get();

        if (isRotation) {
            if (!(currentFrame.startValue() instanceof Constant)) {
                startValue = Math.toRadians(startValue);

                if (axis == Axis.X || axis == Axis.Y)
                    startValue *= -1;
            }

            if (!(currentFrame.endValue() instanceof Constant)) {
                endValue = Math.toRadians(endValue);

                if (axis == Axis.X || axis == Axis.Y)
                    endValue *= -1;
            }
        }

        return new AnimationPoint(currentFrame, this.foundStart, currentFrame.length(), startValue, endValue);
    }

    /** GeckoLib's {@code getCurrentKeyFrameLocation}: walk from the first key. */
    private void scan(List<Keyframe<MathValue>> frames, double ageInTicks) {
        double totalFrameTime = 0;

        for (int i = 0, n = frames.size(); i < n; i++) {
            Keyframe<MathValue> frame = frames.get(i);
            totalFrameTime += frame.length();

            if (totalFrameTime > ageInTicks) {
                this.foundFrame = frame;
                this.foundStart = ageInTicks - (totalFrameTime - frame.length());
                return;
            }
        }

        this.foundFrame = frames.getLast();
        this.foundStart = ageInTicks;
    }

    /** New search memory when the clip changes; index 0 means "walk from the first key". */
    private void searchFor(Animation clip) {
        if (clip == this.searchedClip)
            return;
        this.searchedClip = clip;
        int slots = clip.boneAnimations().length * 9;
        if (this.searchIndex.length < slots) {
            this.searchIndex = new int[slots];
            this.searchBefore = new double[slots];
            this.searchPassed = new double[slots];
        } else {
            Arrays.fill(this.searchIndex, 0, slots, 0);
        }
    }

    /**
     * The same answer as {@link #scan}, starting where the last search on this channel stopped
     * when every key before that point ended at or before {@code ageInTicks}: the walk would
     * have passed them all. Keys can be stored out of order (a key's length can be negative), so
     * "ended" is the latest end among them, not the last one's. The sums go on from the kept
     * one in the same order, so they are the same doubles.
     */
    private void search(List<Keyframe<MathValue>> frames, double ageInTicks, int slot) {
        int start = this.searchIndex[slot];
        double total = this.searchBefore[slot];
        double passed = this.searchPassed[slot];
        if (start == 0 || !(passed <= ageInTicks)) {
            start = 0;
            total = 0;
            passed = Double.NEGATIVE_INFINITY;
        }

        boolean found = false;
        for (int i = start, n = frames.size(); i < n; i++) {
            Keyframe<MathValue> frame = frames.get(i);
            double before = total;
            total += frame.length();

            if (total > ageInTicks) {
                this.searchIndex[slot] = i;
                this.searchBefore[slot] = before;
                this.searchPassed[slot] = passed;
                this.foundFrame = frame;
                this.foundStart = ageInTicks - (total - frame.length());
                found = true;
                break;
            }
            passed = Math.max(passed, total);
        }

        if (!found) {
            this.searchIndex[slot] = frames.size();
            this.searchBefore[slot] = total;
            this.searchPassed[slot] = passed;
            this.foundFrame = frames.getLast();
            this.foundStart = ageInTicks;
        }

        if (FastPose.checking()) {
            Keyframe<MathValue> fastFrame = this.foundFrame;
            double fastStart = this.foundStart;
            scan(frames, ageInTicks);
            FastPose.lookups++;
            if (fastFrame != this.foundFrame || Double.doubleToLongBits(fastStart) != Double.doubleToLongBits(this.foundStart))
                FastPose.lookupMisses++;
            // GeckoLib's answer is the one used, whatever the check found.
        }
    }

    /**
     * GeckoLib 4.8.4's private {@code saveSnapshotsForAnimation}. Changed: a track that was playing last frame blends into
     * its next clip from what IT showed ({@link #own}), not from the shared snapshot. The tracks registered before this one
     * (the walk/sit base) have already written this frame's pose there, so a clip following a clip on the same track
     * (dice lean-in to throw, a mood to its sit-up) dipped back to the plain sitting pose for the blend (12-21).
     */
    private void saveSnapshotsForAnimation(AnimationProcessor.QueuedAnimation animation, Map<String, BoneSnapshot> snapshots) {
        rigNow();
        for (BoneSnapshot snapshot : snapshots.values()) {
            if (animation.animation().boneAnimations() != null) {
                for (BoneAnimation boneAnimation : animation.animation().boneAnimations()) {
                    if (boneAnimation.boneName().equals(snapshot.getBone().getName())) {
                        BoneSnapshot from = BoneSnapshot.copy(snapshot);
                        int number = shownRig == null ? -1 : shownRig.number(boneAnimation.boneName());
                        if (number >= 0 && shownAt[number] == shownTurn - 1) {
                            int s = number * 9;
                            from.updateRotation(shown[s], shown[s + 1], shown[s + 2]);
                            from.updateOffset(shown[s + 3], shown[s + 4], shown[s + 5]);
                            from.updateScale(shown[s + 6], shown[s + 7], shown[s + 8]);
                        }
                        if (wideSwings(animation.animation()) || this.searchClip != null && wideSwings(this.searchClip))
                            turnTheShortWay(from, boneAnimation);
                        if (EverydayClips.sitsDown(animation.animation().name())) standsThereAlready(from, boneAnimation);
                        this.boneSnapshots.put(boneAnimation.boneName(), from);

                        break;
                    }
                }
            }
        }
    }

    /** The guard's, the smith's, the readers', the talk clips and the everyday stands with a hand up: their arms go right round over the shoulder. */
    private static boolean wideSwings(Animation clip) {
        return clip.name().startsWith(GuardClips.PREFIX) || clip.name().startsWith("smith_") || clip.name().startsWith("lib_") || TalkClips.isTalk(clip.name())
                || clip.name().equals("stand_neck") || clip.name().equals("stand_breath") || clip.name().equals("stand_bow_string");
    }

    /**
     * Into, between and out of the guard's and the smith's clips (12-22): one pose can be written as three angles in more than one way
     * (x + 180, 180 - y, z + 180, and whole turns more), and those clips swing the arms far enough to end in another way of
     * writing than the next clip starts in. The blend runs angle by angle, so the arm whirled round on its way to the very
     * same pose. The start of the blend is rewritten in the way nearest to where it goes: the same pose, the short way.
     */
    private static void turnTheShortWay(BoneSnapshot from, BoneAnimation to) {
        KeyframeStack<Keyframe<MathValue>> turn = to.rotationKeyFrames();
        if (turn.xKeyframes().isEmpty() || turn.yKeyframes().isEmpty() || turn.zKeyframes().isEmpty()) return;
        BoneSnapshot rest = from.getBone().getInitialSnapshot();
        if (rest == null) return;
        double x = turn.xKeyframes().getFirst().startValue().get() + rest.getRotX();
        double y = turn.yKeyframes().getFirst().startValue().get() + rest.getRotY();
        double z = turn.zKeyframes().getFirst().startValue().get() + rest.getRotZ();
        double[] near = EulerForms.nearest(from.getRotX(), from.getRotY(), from.getRotZ(), x, y, z);
        from.updateRotation((float) near[0], (float) near[1], (float) near[2]);
    }

    /**
     * Sitting down on a chair: he is on the seat from one frame to the next, and the clip's first picture carries the body
     * back to where he stood. So the places of the bones are the clip's at once and only their turning is blended. A clip
     * that begins beside the chair begins turned a quarter as well (the drawing turns the figure back by as much:
     * ChairArrival.turn), so the bones that carry that quarter, the trunk and both legs, have it at once too.
     */
    private static void standsThereAlready(BoneSnapshot from, BoneAnimation to) {
        facesThatWayAlready(from, to);
        KeyframeStack<Keyframe<MathValue>> place = to.positionKeyFrames();
        if (place.xKeyframes().isEmpty() || place.yKeyframes().isEmpty() || place.zKeyframes().isEmpty()) return;
        from.updateOffset((float) place.xKeyframes().getFirst().startValue().get(), (float) place.yKeyframes().getFirst().startValue().get(),
                (float) place.zKeyframes().getFirst().startValue().get());
    }

    private static void facesThatWayAlready(BoneSnapshot from, BoneAnimation to) {
        boolean whole = to.boneName().equals("body");
        if (!whole && !to.boneName().equals("hips") && !to.boneName().endsWith("_leg")) return;
        KeyframeStack<Keyframe<MathValue>> turn = to.rotationKeyFrames();
        if (turn.xKeyframes().isEmpty() || turn.yKeyframes().isEmpty() || turn.zKeyframes().isEmpty()) return;
        double x = turn.xKeyframes().getFirst().startValue().get(), y = turn.yKeyframes().getFirst().startValue().get(),
                z = turn.zKeyframes().getFirst().startValue().get();
        // The clips from the side and from behind turn the figure as a whole: nothing to blend.
        if (whole) {
            from.updateRotation((float) x, (float) y, (float) z);
            return;
        }
        double[] turned = EulerForms.quarterLike(from.getRotX(), from.getRotY(), from.getRotZ(), x, y, z);
        if (turned != null) from.updateRotation((float) turned[0], (float) turned[1], (float) turned[2]);
    }

    /** What this track itself put on each bone the last time it was applied, nine numbers by the bone's number in {@link #shownRig}. */
    private float[] shown = new float[0];
    /** ... and in which of its frames ({@link #shownTurn}) that was. */
    private int[] shownAt = new int[0];
    private int shownTurn = 1;
    @Nullable
    private RigBones shownRig;
    private double lastSeek = Double.NEGATIVE_INFINITY;

    /** The fast processor, right after applying this track's values to the bone of that number ({@code snapshot} holds them now). */
    public void noteApplied(int number, BoneSnapshot snapshot) {
        if (shownRig != rig) rigNow();
        shownAt[number] = shownTurn;
        int s = number * 9;
        shown[s] = snapshot.getRotX();
        shown[s + 1] = snapshot.getRotY();
        shown[s + 2] = snapshot.getRotZ();
        shown[s + 3] = snapshot.getOffsetX();
        shown[s + 4] = snapshot.getOffsetY();
        shown[s + 5] = snapshot.getOffsetZ();
        shown[s + 6] = snapshot.getScaleX();
        shown[s + 7] = snapshot.getScaleY();
        shown[s + 8] = snapshot.getScaleZ();
    }

    /** The villager changed rigs (another set of clothes): what was shown goes over by the bones' names. */
    private void rigNow() {
        RigBones now = rig, before = shownRig;
        if (now == null || now == before) return;
        float[] values = new float[now.bones.length * 9];
        int[] at = new int[now.bones.length];
        for (int i = 0; before != null && i < before.bones.length; i++) {
            int number = now.number(before.bones[i].getName());
            if (number < 0) continue;
            at[number] = shownAt[i];
            System.arraycopy(shown, i * 9, values, number * 9, 9);
        }
        shown = values;
        shownAt = at;
        shownRig = now;
    }
}
