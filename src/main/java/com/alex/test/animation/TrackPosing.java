package com.alex.test.animation;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.AnimationProcessor;
import com.geckolib.animation.object.EasingType;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.animation.state.EasingState;
import com.geckolib.cache.animation.BoneAnimation;
import com.geckolib.cache.animation.Keyframe;
import com.geckolib.cache.animation.KeyframeStack;
import com.geckolib.constant.DataTickets;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.loading.math.MathValue;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * How the tracks ({@link FastController}) of one villager, merchant or raider are laid over each other and blended:
 * the rules of 1.21.1 (GeckoLib 4 and our copy of its posing step), which every clip and track here was made for.
 * The clips' own numbers and clocks stay GeckoLib 5's. Each of our renderers calls {@link #apply} in place of
 * GeckoLib's {@code applyAnimationControllers}.
 *
 * <p>What GeckoLib 5.5.7 does otherwise, read in its {@code AnimationProcessor}, and why it does not fit:
 * <ul>
 *   <li>A clip starting on a stopped track goes from its own first pose to the rest pose, then jumps to its start.
 *       Here it blends in from the pose on screen.</li>
 *   <li>A track that stops eases to the rest pose over the tracks below it, which then jump back in. Here it lets go
 *       at once ({@link OverlayBlend} has done the easing), and only bones no track moves ease to rest.</li>
 *   <li>A bone a clip only turns is also put at its rest place and size, whatever a track below did with it. Here only
 *       what a clip keys is touched.</li>
 *   <li>A blend's start is wrapped to within half a turn of zero, wherever it goes, so an arm can whirl round. Here it
 *       is kept as it was, or rewritten the short way for the clips that need it.</li>
 *   <li>A blend is stopped short of its end and the rest shows in one frame: its length is rounded up by a whole tick
 *       ({@code getTransitionLength} of 4 ticks is 5).</li>
 *   <li>A clip cut short while it blends in is followed from where it was headed, not from what was shown.</li>
 * </ul>
 */
public final class TrackPosing {

    /** GeckoLib 4's {@code getBoneResetTime}: ticks a bone no track moves any more takes to its rest pose. */
    private static final double RESET_TICKS = 5;
    private static final int ROT = 0, POS = 3, SCALE = 6;
    private static final MathValue[] NO_ARGS = new MathValue[0];

    private static final DataTicket<Tracks> TRACKS = DataTicket.create("towntopia_tracks", Tracks.class);
    /** By manager (one per entity): the pose each bone was last given. Render thread only. */
    private static final Map<AnimatableManager<?>, Memory> MEMORY = new WeakHashMap<>();
    private static boolean failed;

    private TrackPosing() {}

    /**
     * A track that shows something this frame. {@code blendingIn}: how much of the blend in is done, 0 to 1, or -1 when it
     * is over; {@code size}: see {@link FastController#sizedBy}.
     */
    record Posed(ControllerState state, @Nullable Object clipStart, int stage, double blendingIn, double size) {
        boolean blends() { return this.blendingIn >= 0; }
    }

    /** The tracks of one entity as they stood when this frame's render state was put together. */
    private static final class Tracks {
        final AnimatableManager<?> manager;
        final Map<AnimationController<?>, Posed> posed = new IdentityHashMap<>();
        Tracks(AnimatableManager<?> manager) { this.manager = manager; }
    }

    /** A bone's pose: turn, place, size, as differences from the model's own ({@link #ROT}, {@link #POS}, {@link #SCALE}). */
    private static final class Bone {
        final float[] pose = rest();
        /** By channel: moved by a track in the last frame; the time it was let go; the frame it was last moved in. */
        final boolean[] moving = new boolean[3];
        final double[] letGo = new double[3];
        final long[] movedIn = new long[3];
    }

    private static final class Memory {
        final Map<String, Bone> bones = new HashMap<>();
        long frame;
    }

    static float[] rest() { return new float[] {0, 0, 0, 0, 0, 0, 1, 1, 1}; }

    /** From {@link FastController#extractControllerState}: what the track shows this frame, null for nothing. */
    static void note(GeoRenderState state, AnimatableManager<?> manager, FastController<?> track, @Nullable Posed posed) {
        Tracks tracks = state.getOrDefaultGeckolibData(TRACKS, (Tracks) null);
        if (tracks == null || tracks.manager != manager) state.addGeckolibData(TRACKS, tracks = new Tracks(manager));
        if (posed == null) tracks.posed.remove(track);
        else tracks.posed.put(track, posed);
    }

    /** Poses the model for this frame. False: not ours (or it failed once), GeckoLib's own has to do it. */
    public static boolean apply(RenderPassInfo<?> pass, BoneSnapshots bones) {
        if (failed) return false;
        GeoRenderState state = (GeoRenderState) pass.renderState();
        AnimatableManager<?> manager = state.getOrDefaultGeckolibData(DataTickets.ANIMATABLE_MANAGER, (AnimatableManager<?>) null);
        Tracks tracks = state.getOrDefaultGeckolibData(TRACKS, (Tracks) null);
        if (manager == null || tracks == null || tracks.manager != manager) return false;
        try {
            Memory memory = MEMORY.computeIfAbsent(manager, m -> new Memory());
            memory.frame++;
            double age = state.getAnimatableAge();
            for (AnimationController<?> controller : manager.getAnimationControllers().values()) {
                if (!(controller instanceof FastController<?> track)) continue;
                track.nextFrame(age);
                Posed posed = tracks.posed.get(track);
                if (posed != null) apply(track, posed, memory, bones);
            }
            easeToRest(memory, bones, age);
            return true;
        } catch (RuntimeException e) {
            failed = true;                                  // GeckoLib's own from here on: worse blends, no crash
            com.alex.test.DynamicVillages.LOGGER.error("[TrackPosing] failed; GeckoLib's own blending is used until restart", e);
            return false;
        }
    }

    private static void apply(FastController<?> track, Posed posed, Memory memory, BoneSnapshots bones) {
        ControllerState state = posed.state();
        AnimationPoint point = state.animationPoint();
        BoneAnimation[] keyed = point.animation().boneAnimations();
        // Asked with no blend time, GeckoLib gives the clip's own number; during a blend in the clip waits on its first frame.
        ControllerState plain = new ControllerState(point, null, -1, state.transitionTicks(), state.additive(),
                state.easingOverride(), state.renderState(), state.queryValues());
        double done = posed.blendingIn();
        if (posed.blends()) {
            if (track.blendsAnew(posed.clipStart(), posed.stage())) startBlend(track, posed, plain, memory, bones);
        } else {
            track.runs(point.animation().name());
        }
        float[] now = new float[3];
        for (int i = 0; i < keyed.length; i++) {
            String name = keyed[i].boneName();
            BoneSnapshot shown = bones.get(name).orElse(null);
            if (shown == null) continue;
            Bone bone = memory.bones.computeIfAbsent(name, n -> new Bone());
            float[] from = posed.blends() ? track.blendFrom(name) : null;
            for (AnimationPoint.Transform channel : AnimationPoint.Transform.values()) {
                if (!read(now, shown, plain, posed.size(), keyed[i], i, channel)) continue;
                int at = at(channel);
                if (from != null) for (int a = 0; a < 3; a++) now[a] = blend(done, from[at + a], now[a], state);
                System.arraycopy(now, 0, bone.pose, at, 3);
                bone.moving[at / 3] = true;
                bone.movedIn[at / 3] = memory.frame;
                show(shown, at, now[0], now[1], now[2]);
            }
            track.applied(name, bone.pose);
        }
    }

    /** Keeps what the blend starts from: what this track itself showed last frame, else the pose the bone has now. */
    private static void startBlend(FastController<?> track, Posed posed, ControllerState plain, Memory memory, BoneSnapshots bones) {
        AnimationPoint point = plain.animationPoint();
        BoneAnimation[] keyed = point.animation().boneAnimations();
        Map<String, float[]> from = track.newBlend(posed.clipStart(), posed.stage());
        boolean shortWay = track.turnsShortWay(point.animation().name());
        float[] to = new float[3];
        for (int i = 0; i < keyed.length; i++) {
            String name = keyed[i].boneName();
            float[] mine = track.shownLast(name);
            Bone bone = memory.bones.get(name);
            float[] start = mine != null ? mine.clone() : bone != null ? bone.pose.clone() : rest();
            BoneSnapshot shown = shortWay ? bones.get(name).orElse(null) : null;
            if (shown != null && read(to, shown, plain, posed.size(), keyed[i], i, AnimationPoint.Transform.ROTATION)) {
                // The same pose, written in the angles nearest to where it goes: a blend runs angle by angle.
                double x = shown.getBone().baseRotX(), y = shown.getBone().baseRotY(), z = shown.getBone().baseRotZ();
                double[] near = EulerForms.nearest(start[0] + x, start[1] + y, start[2] + z, to[0] + x, to[1] + y, to[2] + z);
                start[0] = (float) (near[0] - x);
                start[1] = (float) (near[1] - y);
                start[2] = (float) (near[2] - z);
            }
            from.put(name, start);
        }
        track.readyBlend(from);
    }

    /** The clip's own numbers for a channel of a bone; false when it does not key it. */
    private static boolean read(float[] into, BoneSnapshot shown, ControllerState plain, double size, BoneAnimation bone, int index,
                                AnimationPoint.Transform channel) {
        KeyframeStack keys = channel.keyframeStack(bone);
        if (keys.xKeyframes().length == 0 || keys.yKeyframes().length == 0 || keys.zKeyframes().length == 0) return false;
        AnimationPoint point = plain.animationPoint();
        boolean sized = size != 1 && com.alex.test.village.social.TalkMoves.sized(bone.boneName())
                && (channel == AnimationPoint.Transform.ROTATION || com.alex.test.village.social.TalkMoves.sizedPlace(bone.boneName()));
        for (AnimationPoint.Axis axis : AnimationPoint.Axis.values()) {
            Keyframe first = axis.keyframes(keys)[0];
            // Before its first key a channel stands at that key, as in 1.21.1. GeckoLib 5.5.7 reckons backwards from the
            // first two keys there: the seated part of a stand-up clip flew off, the dice pouch jumped as a throw began.
            float value = point.animTime() < first.startTime() ? (float) first.endValue().get(plain)
                    : AnimationProcessor.findAnimationPointValue(shown, plain, point, null, index, channel, axis, plain.easingOverride());
            if (sized) {
                Keyframe[] frames = axis.keyframes(keys);           // a talk move's last key is the rest pose
                double rest = frames[frames.length - 1].endValue().get(plain);
                value = (float) (rest + (value - rest) * size);
            }
            into[axis.ordinal()] = value;
        }
        return true;
    }

    /** GeckoLib 4: the pace of a blend is the track's own easing, else even; never the next key's. */
    private static float blend(double done, float from, float to, ControllerState state) {
        EasingType easing = state.easingOverride();
        return easing == null || easing == EasingType.LINEAR ? (float) Mth.lerp(done, from, to)
                : (float) new EasingState(easing, NO_ARGS, done, from, to).interpolate(state);
    }

    /** Bones no track moved this frame, as GeckoLib 4 let them go. */
    private static void easeToRest(Memory memory, BoneSnapshots bones, double age) {
        for (Map.Entry<String, Bone> entry : memory.bones.entrySet()) {
            Bone bone = entry.getValue();
            for (int c = 0; c < 3; c++) {
                if (bone.movedIn[c] == memory.frame) continue;
                int at = c * 3;
                float rest = at == SCALE ? 1 : 0;
                if (bone.moving[c]) {
                    bone.moving[c] = false;
                    bone.letGo[c] = age;
                } else if (bone.pose[at] == rest && bone.pose[at + 1] == rest && bone.pose[at + 2] == rest) {
                    continue;
                }
                double done = Math.min((age - bone.letGo[c]) / RESET_TICKS, 1);
                // a whole turn is the rest pose already: it is not turned back
                if (done == 0 && at == ROT) {
                    for (int a = 0; a < 3; a++) {
                        if (bone.pose[a] != 0 && wholeTurn(bone.pose[a])) {
                            bone.pose[a] = 0;
                            done = 1;
                        }
                    }
                }
                float x = (float) Mth.lerp(done, bone.pose[at], rest), y = (float) Mth.lerp(done, bone.pose[at + 1], rest),
                        z = (float) Mth.lerp(done, bone.pose[at + 2], rest);
                BoneSnapshot shown = bones.get(entry.getKey()).orElse(null);
                if (shown != null) show(shown, at, x, y, z);
                if (done >= 1) bone.pose[at] = bone.pose[at + 1] = bone.pose[at + 2] = rest;
            }
        }
    }

    /** GeckoLib 4's {@code isSuspectedCompletedRotation}. */
    private static boolean wholeTurn(float angle) {
        float turns = Mth.abs(angle / (360f * Mth.DEG_TO_RAD));
        float left = 1 - (turns - (int) turns);
        return left == 1 || left < 0.026 * turns;
    }

    private static int at(AnimationPoint.Transform channel) {
        return switch (channel) {
            case ROTATION -> ROT;
            case TRANSLATION -> POS;
            case SCALE -> SCALE;
        };
    }

    private static void show(BoneSnapshot shown, int at, float x, float y, float z) {
        if (at == ROT) shown.setRotation(x, y, z);
        else if (at == POS) shown.setTranslation(x, y, z);
        else shown.setScale(x, y, z);
    }
}
