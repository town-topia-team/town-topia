package com.alex.test.village.raid.toller;

import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.BoneAnimationQueue;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.model.GeoModel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays the Toller's clips by the clock of {@link TollerShow}, run on the client. One track of our own instead of GeckoLib's:
 * GeckoLib starts a clip only after its blend, so the opening would be seen late, and it cannot join a clip in its middle or
 * slow one down (the first toll). Blends turn each bone the short way as a whole, so no arm whirls on the way.
 */
final class TollerAnimator extends AnimationController<Toller> {

    private static final int CHANNELS = 6;
    private static final float BLEND = 4, BLEND_STRUCK = 1.5F, BLEND_WALK = 8;
    /** Not drawn for so long (ticks): nothing to blend from. */
    private static final float OLD = 20;

    private final Map<String, Clip> clips = new HashMap<>();
    private List<String> bones = List.of();
    private float[] shown = new float[0], from = shown, wanted = shown, spare = shown, other = shown;
    private double last = -1, startedAt = Double.NaN, blended, blend;
    private String playing = "";

    TollerAnimator(Toller toller) {
        super(toller, "body", 0, state -> PlayState.CONTINUE);
    }

    @Override
    public void process(GeoModel<Toller> model, AnimationState<Toller> state, Map<String, GeoBone> geo,
                        Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        lastModel = model;
        animationState = State.RUNNING;
        boneAnimationQueues.clear();

        TollerShow show = animatable.show();
        double now = animatable.tickCount + state.getPartialTick();
        boolean fresh = last < 0 || now - last > OLD || now < last;
        double gone = fresh ? 0 : now - last;
        last = now;

        String name = show.drawn(now);
        Clip clip = clip(model, name);
        if (clip == null) return;
        if (!name.equals(playing) || show.startedAt() != startedAt) {
            // The same CLANG now confirmed by the server: it only runs on.
            blend = fresh ? 0 : name.equals(playing) ? 0 : show.clip().isStruck() ? BLEND_STRUCK
                    : isWalk(name) || isWalk(playing) ? BLEND_WALK : BLEND;
            blended = 0;
            playing = name;
            startedAt = show.startedAt();
            System.arraycopy(shown, 0, from, 0, shown.length);
        }
        blended += gone;
        clip.at(show.drawnTime(now), wanted);
        if (isWalk(name)) walk(model, show.drawnTime(now), state.getPartialTick());
        float share = blend <= 0 ? 1 : (float) Mth.clamp(blended / blend, 0, 1), eased = share * share * (3 - 2 * share);
        if (eased >= 1) System.arraycopy(wanted, 0, shown, 0, shown.length);
        else for (int b = 0; b < bones.size(); b++) mix(from, wanted, eased, shown, b * CHANNELS);

        for (int b = 0; b < bones.size(); b++) {
            GeoBone bone = geo.get(bones.get(b));
            if (bone == null) continue;
            BoneAnimationQueue queue = new BoneAnimationQueue(bone);
            int i = b * CHANNELS;
            queue.addRotations(point(shown[i]), point(shown[i + 1]), point(shown[i + 2]));
            queue.addPositions(point(shown[i + 3]), point(shown[i + 4]), point(shown[i + 5]));
            boneAnimationQueues.put(bones.get(b), queue);
        }
    }

    /** One bone, part of the way from where it was to where it is wanted. A bone is turned about z, then y, then x. */
    private static void mix(float[] from, float[] to, float share, float[] into, int i) {
        TollerMath.between(from, to, share, into, i);
        for (int k = i + 3; k < i + CHANNELS; k++) into[k] = from[k] + (to[k] - from[k]) * share;
    }

    private static boolean isWalk(String name) {
        return TollerClip.WALK.id().equals(name) || TollerClip.CHAIN_WALK.id().equals(name) || TollerClip.THIRD_WALK.id().equals(name);
    }

    /** "walk" is in {@link #wanted}: as much of treading on the spot goes in as he is slower, and as much of ducking as it is low. */
    private void walk(GeoModel<Toller> model, double time, float partialTick) {
        float ahead = Mth.clamp(animatable.paceShare(partialTick), 0, 1), low = Mth.clamp(animatable.duckShare(partialTick), 0, 1);
        TollerClip walk = animatable.show().clip();
        if (ahead < 1) lay(clip(model, walk.mixed(TollerClip.TREAD)), time, 1 - ahead, wanted);
        if (low <= 0) return;
        Clip duck = clip(model, walk.mixed(TollerClip.DUCK));
        if (duck == null) return;
        duck.at(time, other);
        if (ahead < 1) lay(clip(model, walk.mixed(TollerClip.DUCK_TREAD)), time, 1 - ahead, other);
        for (int b = 0; b < bones.size(); b++) mix(wanted, other, low, wanted, b * CHANNELS);
    }

    private void lay(Clip over, double time, float share, float[] pose) {
        if (over == null) return;
        over.at(time, spare);
        for (int b = 0; b < bones.size(); b++) mix(pose, spare, share, pose, b * CHANNELS);
    }

    private static AnimationPoint point(float value) {
        return new AnimationPoint(null, 1, 1, value, value);
    }

    private Clip clip(GeoModel<Toller> model, String name) {
        Animation animation = model.getAnimation(animatable, name);
        if (animation == null) return null;
        if (bones.isEmpty()) {
            // Every bone of the body, not only those the first clip moves: a later one may move another (the finger of the Hush).
            bones = model.getAnimationProcessor().getRegisteredBones().stream().map(GeoBone::getName).toList();
            shown = new float[bones.size() * CHANNELS];
            from = shown.clone();
            wanted = shown.clone();
            spare = shown.clone();
            other = shown.clone();
        }
        Clip known = clips.get(name);
        // Another one after the resources were loaded anew.
        if (known == null || known.source != animation) clips.put(name, known = new Clip(animation, bones));
        return known;
    }

    /** One clip as plain numbers: for each bone and channel its key times (ticks) and values, as GeckoLib read them. */
    private static final class Clip {

        final Animation source;
        private final double[][] times;
        private final float[][] values;

        Clip(Animation animation, List<String> bones) {
            source = animation;
            times = new double[bones.size() * CHANNELS][];
            values = new float[times.length][];
            for (BoneAnimation bone : animation.boneAnimations()) {
                int b = bones.indexOf(bone.boneName());
                if (b < 0) continue;
                read(b * CHANNELS, bone.rotationKeyFrames().xKeyframes());
                read(b * CHANNELS + 1, bone.rotationKeyFrames().yKeyframes());
                read(b * CHANNELS + 2, bone.rotationKeyFrames().zKeyframes());
                read(b * CHANNELS + 3, bone.positionKeyFrames().xKeyframes());
                read(b * CHANNELS + 4, bone.positionKeyFrames().yKeyframes());
                read(b * CHANNELS + 5, bone.positionKeyFrames().zKeyframes());
            }
        }

        private void read(int channel, List<Keyframe<MathValue>> keys) {
            double[] when = new double[keys.size()];
            float[] value = new float[when.length];
            double time = 0;
            for (int i = 0; i < when.length; i++) {
                when[i] = time += keys.get(i).length();
                value[i] = (float) keys.get(i).endValue().get();
            }
            times[channel] = when;
            values[channel] = value;
        }

        void at(double time, float[] pose) {
            for (int c = 0; c < pose.length; c++) {
                double[] when = times[c];
                if (when == null || when.length == 0) {
                    pose[c] = 0;
                    continue;
                }
                int low = 0, high = when.length;
                while (low < high) {
                    int mid = (low + high) >>> 1;
                    if (when[mid] <= time) low = mid + 1;
                    else high = mid;
                }
                if (low == 0 || low == when.length) pose[c] = values[c][Math.min(low, when.length - 1)];
                else {
                    float before = values[c][low - 1];
                    pose[c] = before + (values[c][low] - before) * (float) ((time - when[low - 1]) / (when[low] - when[low - 1]));
                }
            }
        }
    }
}
