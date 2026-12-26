package com.alex.test.animation;

import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.keyframe.AnimationPoint;
import software.bernie.geckolib.animation.keyframe.BoneAnimation;
import software.bernie.geckolib.animation.keyframe.Keyframe;
import software.bernie.geckolib.animation.keyframe.KeyframeStack;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.loading.math.MathValue;
import software.bernie.geckolib.loading.math.value.Constant;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One animation clip with its keys as plain numbers side by side ({@link FastController}). The same keys and the same
 * sums as GeckoLib 4.8.4, so the same pose to the last bit: nothing is sampled or rounded. What falls away is the work
 * around the sums: per villager, frame and number an object for the point, one for its place in a queue, one for its
 * easing, and the look-ups by bone name. {@code /villagerfps anim check} works every number out both ways, and goes
 * over every loaded clip once ({@link #sweep}).
 *
 * <p>Keys with a formula or an easing of their own keep GeckoLib's way for that one number. Render thread only.
 */
final class FlatClip {

    /** Bits of {@link #groups}. */
    static final int TURNED = 1, MOVED = 2, SIZED = 4;

    /** A clip whose keys do not come in threes: GeckoLib's way for all of it. */
    static final FlatClip NONE = new FlatClip(new String[0], new int[0], new Channel[0]);

    private static final Map<Animation, FlatClip> KNOWN = new IdentityHashMap<>();
    private static Object loaded;

    /** The bones it keys, each once, in the clip's order. */
    final String[] bones;
    /** Per bone: which of turning, place and size it keys. */
    final int[] groups;
    /** Nine per bone: turned x y z, moved x y z, size x y z; null where not keyed. */
    final Channel[] channels;

    private FlatClip(String[] bones, int[] groups, Channel[] channels) {
        this.bones = bones;
        this.groups = groups;
        this.channels = channels;
    }

    static FlatClip of(Animation clip) {
        FlatClip known = KNOWN.get(clip);
        if (known != null) return known;
        Object now = GeckoLibCache.getBakedAnimations();
        if (now != loaded) {                                    // a resource reload: the old clips are gone
            KNOWN.clear();
            loaded = now;
        }
        known = build(clip);
        KNOWN.put(clip, known);
        return known;
    }

    private static FlatClip build(Animation clip) {
        BoneAnimation[] keyed = clip.boneAnimations();
        String[] names = new String[keyed.length];
        int[] groups = new int[keyed.length];
        Channel[] channels = new Channel[keyed.length * 9];
        int n = 0;
        for (BoneAnimation bone : keyed) {
            int at = 0;
            while (at < n && !names[at].equals(bone.boneName())) at++;
            if (at == n) names[n++] = bone.boneName();
            // A bone keyed twice: GeckoLib queues both and shows the first, group by group.
            if (!add(channels, groups, at, TURNED, 0, bone.rotationKeyFrames())
                    || !add(channels, groups, at, MOVED, 3, bone.positionKeyFrames())
                    || !add(channels, groups, at, SIZED, 6, bone.scaleKeyFrames()))
                return NONE;
        }
        return new FlatClip(java.util.Arrays.copyOf(names, n), java.util.Arrays.copyOf(groups, n),
                java.util.Arrays.copyOf(channels, n * 9));
    }

    private static boolean add(Channel[] channels, int[] groups, int bone, int group, int first,
                               KeyframeStack<Keyframe<MathValue>> keys) {
        if (keys.xKeyframes().isEmpty() || (groups[bone] & group) != 0) return true;
        if (keys.yKeyframes().isEmpty() || keys.zKeyframes().isEmpty()) return false;
        int at = bone * 9 + first;
        boolean turned = group == TURNED;
        channels[at] = new Channel(keys.xKeyframes(), turned, Axis.X);
        channels[at + 1] = new Channel(keys.yKeyframes(), turned, Axis.Y);
        channels[at + 2] = new Channel(keys.zKeyframes(), turned, Axis.Z);
        groups[bone] |= group;
        return true;
    }

    /** The keys of one number of one bone. */
    static final class Channel {
        /** Per key, side by side: when it ends, when it begins, how long it is, its first and its last value. */
        private static final int END = 0, BEGIN = 1, LENGTH = 2, FROM = 3, TO = 4, WIDE = 5;

        final int count;
        private final double[] keys;
        /** Per key: the latest end of any key before it; null while the ends only rise (then it is the one before). */
        private final double[] passed;
        /** The keys whose values are formulas or that ease in a way of their own; null: none of them. */
        private final Keyframe<MathValue>[] special;
        final List<Keyframe<MathValue>> frames;
        private final boolean turned;
        private final Axis axis;
        /** The key under time 0, where a blend into the clip goes. */
        private final int opening;
        /** Every key begins and ends at one and the same number (4 in 10 do): nothing to search or ease. */
        private final boolean still;

        @SuppressWarnings("unchecked")
        Channel(List<Keyframe<MathValue>> frames, boolean turned, Axis axis) {
            this.frames = frames;
            this.turned = turned;
            this.axis = axis;
            count = frames.size();
            keys = new double[count * WIDE];
            Keyframe<MathValue>[] own = null;
            double[] latest = new double[count + 1];
            latest[0] = Double.NEGATIVE_INFINITY;
            boolean rising = true;
            double total = 0;
            int first = -1;
            for (int i = 0; i < count; i++) {
                Keyframe<MathValue> key = frames.get(i);
                total += key.length();
                int k = i * WIDE;
                keys[k + END] = total;
                keys[k + BEGIN] = total - key.length();
                keys[k + LENGTH] = key.length();
                if (key.startValue() instanceof Constant && key.endValue() instanceof Constant) {
                    keys[k + FROM] = key.startValue().get();
                    keys[k + TO] = key.endValue().get();
                    if (key.easingType() != EasingType.LINEAR) (own == null ? own = new Keyframe[count] : own)[i] = key;
                } else {
                    (own == null ? own = new Keyframe[count] : own)[i] = key;
                }
                latest[i + 1] = Math.max(latest[i], total);
                rising &= latest[i + 1] == total;
                if (first < 0 && total > 0) first = i;
            }
            special = own;
            passed = rising ? null : latest;
            opening = first < 0 ? count - 1 : first;
            // Not minus nought: the sums of a real ease make plain nought of it, and every bit counts here.
            boolean same = own == null;
            long one = Double.doubleToRawLongBits(keys[FROM]);
            for (int i = 0; same && i < count; i++)
                same = Double.doubleToRawLongBits(keys[i * WIDE + FROM]) == one && Double.doubleToRawLongBits(keys[i * WIDE + TO]) == one;
            still = same && one != Double.doubleToRawLongBits(-0.0) && Double.isFinite(keys[FROM]);
        }

        private double passedBefore(int key) {
            return passed != null ? passed[key] : keys[(key - 1) * WIDE + END];
        }

        /**
         * What GeckoLib shows at {@code tick}. {@code hint[slot]}: the key found last time, where the search begins if
         * every key before it has ended by now. {@code size} under 1 draws it that far from the last key
         * ({@link FastController#sizedBy}).
         */
        double at(double tick, int[] hint, int slot, EasingType easing, double size) {
            if (still && FastPose.lean) return keys[FROM];
            int i = hint[slot];
            if (i != 0 && !(passedBefore(i) <= tick)) i = 0;
            int k = i * WIDE;
            while (i < count && !(keys[k + END] > tick)) {
                i++;
                k += WIDE;
            }
            hint[slot] = i;
            double into;
            if (i < count) {
                into = tick - keys[k + BEGIN];
            } else {
                i = count - 1;
                k = i * WIDE;
                into = tick;
            }
            Keyframe<MathValue> own = special == null ? null : special[i];
            double from = own == null ? keys[k + FROM] : value(own.startValue()), to = own == null ? keys[k + TO] : value(own.endValue());
            if (size != 1) {
                double rest = last();
                from = rest + (from - rest) * size;
                to = rest + (to - rest) * size;
            }
            double length = keys[k + LENGTH];
            if (own != null || easing != null)
                return EasingType.lerpWithOverride(new AnimationPoint(frames.get(i), into, length, from, to), easing);
            return into >= length ? (float) to : Mth.lerp(into / length, from, to);
        }

        /** Where a blend into the clip ends: its value at time 0. */
        double opening(double size) {
            double from = value(frames.get(opening).startValue());
            if (size == 1) return from;
            double rest = last();
            return rest + (from - rest) * size;
        }

        private double last() {
            return value(frames.get(count - 1).endValue());
        }

        /** GeckoLib keeps a plain number of a turn ready to use; a formula's answer is in degrees, x and y the other way. */
        private double value(MathValue value) {
            double now = value.get();
            if (turned && !(value instanceof Constant)) {
                now = Math.toRadians(now);
                if (axis != Axis.Z) now *= -1;
            }
            return now;
        }
    }

    /** What came of {@link #sweep}. */
    record Swept(int clips, int left, long numbers, long different) {}

    /**
     * Every loaded clip of ours, every number of it at the ends, the middle and {@code times} moments, against GeckoLib's
     * sums. Not other mods' clips: a formula with chance in it gives another answer each time it is asked.
     */
    static Swept sweep(int times) {
        int clips = 0, left = 0;
        long numbers = 0, different = 0;
        Random random = new Random(1225);
        for (var entry : GeckoLibCache.getBakedAnimations().entrySet()) {
            var file = entry.getValue();
            if (file.animations() == null || !com.alex.test.DynamicVillages.MODID.equals(entry.getKey().getNamespace())) continue;
            for (Animation clip : file.animations().values()) {
                if (clip.boneAnimations() == null) continue;
                clips++;
                FlatClip flat = build(clip);
                if (flat == NONE) {
                    left++;
                    continue;
                }
                int[] hint = new int[flat.channels.length];
                double[] moments = new double[times + 3];
                moments[1] = clip.length();
                moments[2] = clip.length() / 2;
                for (int t = 3; t < moments.length; t++) moments[t] = random.nextDouble() * clip.length();
                if (random.nextBoolean()) java.util.Arrays.sort(moments);       // on in time, or here and there
                for (double tick : moments) {
                    for (int c = 0; c < flat.channels.length; c++) {
                        Channel channel = flat.channels[c];
                        if (channel == null) continue;
                        numbers++;
                        if (Float.floatToRawIntBits((float) channel.at(tick, hint, c, null, 1))
                                != Float.floatToRawIntBits((float) geckoLib(channel, tick))) different++;
                    }
                }
            }
        }
        return new Swept(clips, left, numbers, different);
    }

    /** GeckoLib 4.8.4's {@code getAnimationPointAtTick} and its easing, written out: only to compare with. */
    private static double geckoLib(Channel channel, double tick) {
        List<Keyframe<MathValue>> frames = channel.frames;
        Keyframe<MathValue> key = frames.getLast();
        double into = tick, total = 0;
        for (Keyframe<MathValue> frame : frames) {
            total += frame.length();
            if (total > tick) {
                key = frame;
                into = tick - (total - frame.length());
                break;
            }
        }
        double from = key.startValue().get(), to = key.endValue().get();
        if (channel.turned) {
            if (!(key.startValue() instanceof Constant)) from = Math.toRadians(from) * (channel.axis == Axis.Z ? 1 : -1);
            if (!(key.endValue() instanceof Constant)) to = Math.toRadians(to) * (channel.axis == Axis.Z ? 1 : -1);
        }
        return EasingType.lerpWithOverride(new AnimationPoint(key, into, key.length(), from, to), null);
    }
}
