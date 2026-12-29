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
import java.util.Set;

/**
 * Plays a Risen's clips by the time its move began, run on the client; like {@link TollerAnimator} one track of our own. Its feet
 * tread as fast as the ground goes by, and a hit shakes it on top of whatever it is doing.
 */
final class RisenAnimator extends AnimationController<Risen> {

    private static final int CHANNELS = 6;
    private static final float BLEND = 4, BLEND_BACK = 6, BLEND_STRUCK = 1.5F;
    /** Not drawn for so long (ticks): nothing to blend from. */
    private static final float OLD = 20;
    private static final int HURT_TICKS = 14;
    /** What a hit shakes: it goes on treading. */
    private static final Set<String> SHAKEN = Set.of("chest", "head", "jaw", "right_arm", "left_arm", "right_forearm", "left_forearm");

    private final Map<String, Clip> clips = new HashMap<>();
    private List<String> bones = List.of();
    private float[] shown = new float[0], from = shown, wanted = shown, spare = shown, first = shown;
    private double last = -1, blended, blend, trod, walks, speed, hurtAt = -HURT_TICKS;
    private int playing = -1, hurtTime;

    RisenAnimator(Risen risen) {
        super(risen, "body", 0, state -> PlayState.CONTINUE);
        // Not all of a band tread and breathe as one.
        trod = Math.floorMod(risen.getId() * 5, RisenRules.STRIDE_TICKS);
    }

    @Override
    public void process(GeoModel<Risen> model, AnimationState<Risen> state, Map<String, GeoBone> geo,
                        Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
        lastModel = model;
        animationState = State.RUNNING;
        boneAnimationQueues.clear();

        double now = animatable.tickCount + state.getPartialTick();
        boolean fresh = last < 0 || now - last > OLD || now < last - 1;
        double gone = fresh ? 0 : Math.max(0, now - last);
        last = now;

        RisenClip clip = animatable.clip();
        boolean bow = animatable.hasBow();
        Clip body = clip(model, clip.id(bow));
        if (body == null) return;
        if (animatable.move() != playing) {
            blend = fresh ? 0 : clip == RisenClip.THROWN || clip.isEnd() ? BLEND_STRUCK : clip == RisenClip.STAND ? BLEND_BACK : BLEND;
            // Under the ground there is nothing to blend from.
            if (clip.isClimb()) blend = 0;
            blended = 0;
            playing = animatable.move();
            System.arraycopy(shown, 0, from, 0, shown.length);
        }
        blended += gone;

        double time = animatable.clipTicks() + state.getPartialTick();
        if (clip == RisenClip.STAND) {
            body.at((now + animatable.getId() * 13) % clip.ticks(), wanted);
            walk(model, gone, bow);
        } else {
            body.at(Mth.clamp(time, 0, clip.ticks()), wanted);
            walks = speed = 0;
        }
        shake(model, now, bow, clip);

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

    /** Its walk laid over how it stands, as much as it is going at all. */
    private void walk(GeoModel<Risen> model, double gone, boolean bow) {
        double dx = animatable.getX() - animatable.xo, dz = animatable.getZ() - animatable.zo;
        speed += (Math.min(0.4, Math.sqrt(dx * dx + dz * dz)) - speed) * Math.min(1, gone * 0.35);
        trod += gone * speed / RisenRules.STRIDE * RisenRules.STRIDE_TICKS;
        walks = Mth.clamp(walks + Mth.clamp(Mth.clamp(speed / 0.045, 0, 1) - walks, -gone * 0.18, gone * 0.18), 0, 1);
        if (walks <= 0) return;
        Clip walk = clip(model, (animatable.drags() ? "drag" : "lurch") + (bow ? "_bow" : "_axe"));
        if (walk == null) return;
        walk.at(trod % RisenRules.STRIDE_TICKS, spare);
        for (int b = 0; b < bones.size(); b++) mix(wanted, spare, (float) walks, wanted, b * CHANNELS);
    }

    /** What the hurt clip does away from its own beginning is added on top. Lying or falling apart nothing more is added. */
    private void shake(GeoModel<Risen> model, double now, boolean bow, RisenClip clip) {
        if (animatable.hurtTime > hurtTime) hurtAt = now;
        hurtTime = animatable.hurtTime;
        double time = now - hurtAt;
        if (time < 0 || time >= HURT_TICKS || clip == RisenClip.THROWN || clip.isEnd() || clip.isClimb()) return;
        Clip hurt = clip(model, bow ? "hurt_bow" : "hurt_axe");
        if (hurt == null) return;
        hurt.at(0, first);
        hurt.at(time, spare);
        // A blow under way keeps its arms.
        float much = clip == RisenClip.STAND ? 1 : 0.5F;
        for (int b = 0; b < bones.size(); b++) {
            if (!SHAKEN.contains(bones.get(b))) continue;
            for (int i = b * CHANNELS; i < (b + 1) * CHANNELS; i++) wanted[i] += (spare[i] - first[i]) * much;
        }
    }

    /** One bone, part of the way from where it was to where it is wanted. A bone is turned about z, then y, then x. */
    private static void mix(float[] from, float[] to, float share, float[] into, int i) {
        TollerMath.between(from, to, share, into, i);
        for (int k = i + 3; k < i + CHANNELS; k++) into[k] = from[k] + (to[k] - from[k]) * share;
    }

    private static AnimationPoint point(float value) {
        return new AnimationPoint(null, 1, 1, value, value);
    }

    private Clip clip(GeoModel<Risen> model, String name) {
        Animation animation = model.getAnimation(animatable, name);
        if (animation == null) return null;
        if (bones.isEmpty()) {
            bones = java.util.Arrays.stream(animation.boneAnimations()).map(BoneAnimation::boneName).toList();
            shown = new float[bones.size() * CHANNELS];
            from = shown.clone();
            wanted = shown.clone();
            spare = shown.clone();
            first = shown.clone();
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
