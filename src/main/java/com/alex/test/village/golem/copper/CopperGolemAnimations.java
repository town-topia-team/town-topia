package com.alex.test.village.golem.copper;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.AnimatableManager;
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
 * Picks and plays the copper golem's clips ({@code animations/copper_golem.animation.json}, written by tools/copper). One track
 * of our own instead of GeckoLib's, for three things GeckoLib's cannot do: a move runs on its own clock from its first tick (GeckoLib
 * first blends, so the hands would come late by the blend), the steps go by the ground covered (no sliding feet at any pace), and
 * a client that comes to see it later finds it in the middle of the move, or as the finished statue.
 */
public final class CopperGolemAnimations {

    /** Blocks it goes in one round of a walking clip: printed by {@code tools/copper/run.sh check}. */
    private static final double WALK_STRIDE = 0.9205, RUN_STRIDE = 1.5518, STIFF_STRIDE = 0.6666;
    /** Blocks a tick at speed 0.2; a mob's pace goes with the square of its speed. More than so many times that is running; a load at everyday pace (1.46, a Mage's golem 1.61) is not. */
    private static final double WALKS = 0.0863, RUNS_FROM = 1.75, RUNS_UNTIL = 1.65;
    /** Ticks it has to be that fast or slow before it runs, stops running, or stops: a slow step at a corner or a hiccup of the server is no change of gait. */
    private static final float RUNS_AFTER = 4, RUNS_ON = 10, GOES_ON = 3;
    /** Blocks a tick from which it walks, and under which it stands. */
    private static final double GOES_FROM = 0.018, STANDS_UNDER = 0.008;
    private static final float BLEND = 4, BLEND_THAW = 10, LOOK_EASE = 6;
    /** A move a client hears of this late (ticks) is still begun from its start; later it is joined where it is now. */
    private static final int LATE = 5;
    /** Not drawn for so long (ticks): nothing to blend from. */
    private static final float OLD = 20;

    private static final String[] BONES = {"root", "body", "head", "rod", "right_arm", "left_arm", "right_leg", "left_leg", "item"};
    private static final int CHANNELS = 6;

    private CopperGolemAnimations() {}

    static void register(CopperGolemEntity golem, AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new Track(golem));
    }

    /** How much its head follows what it looks at now (0 to 1); the rest is the clip's. */
    public static float look(CopperGolemEntity golem) {
        AnimatableManager<?> manager = golem.getAnimatableInstanceCache().getManagerForId(golem.getId());
        return manager != null && manager.getAnimationControllers().get(Track.NAME) instanceof Track track ? track.look : 0;
    }

    private static float looksDuring(CopperMove move) {
        return switch (move) {
            case NONE -> 1;
            case WAVE -> 0.6F;
            case HAND_OVER -> 0.4F;
            case SIT, STRETCH, HOP, PRESS, MEND_HOLD -> 0.3F;
            default -> 0;
        };
    }

    private static final class Track extends AnimationController<CopperGolemEntity> {

        static final String NAME = "body";

        private final Map<String, Clip> clips = new HashMap<>();
        private final float[] shown = new float[BONES.length * CHANNELS], from = shown.clone(), wanted = shown.clone();

        private float last = -1, look = 1, blended, blend;
        private Vec3 at = Vec3.ZERO;
        private double pace, steps, idle;
        private boolean goes, runs;
        private float fast, slow, still;

        /** The move it is in, how far (ticks), and the server's time it was begun at. */
        private CopperMove move = CopperMove.NONE;
        private double moved;
        private long began = Long.MIN_VALUE;
        private String playing = "";
        private long playingSince;

        /** What it still slides after it has stopped, as the game smooths its way: that is no walking. */
        private static final int SLIDES = 12;

        Track(CopperGolemEntity golem) {
            super(golem, NAME, 0, state -> PlayState.CONTINUE);
        }

        @Override
        public void process(GeoModel<CopperGolemEntity> model, AnimationState<CopperGolemEntity> state, Map<String, GeoBone> bones,
                            Map<String, BoneSnapshot> snapshots, double seekTime, boolean crashWhenCantFindBone) {
            lastModel = model;
            animationState = State.RUNNING;
            boneAnimationQueues.clear();

            CopperGolemEntity golem = animatable;
            float now = golem.tickCount + state.getPartialTick();
            boolean fresh = last < 0 || now - last > OLD || now < last - OLD;
            // Tipping over dead it stays as it was hit.
            float gone = fresh || golem.deathTime > 0 ? 0 : Math.max(0, now - last);
            // A window draws it a little ahead of the world: its time stands still then, it never runs back.
            last = fresh ? now : Math.max(last, now);

            go(golem, golem.getPosition(state.getPartialTick()), gone, fresh);
            boolean statue = act(golem, gone, fresh);

            String name;
            double time;
            float looks;
            if (statue) {
                name = CopperMove.FREEZE.clip(golem.statuePose());
                time = Math.min(CopperMove.FREEZE.ticks, moved);
                looks = 0;
            } else if (move != CopperMove.NONE) {
                name = move.clip(golem.statuePose());
                time = move.kind == CopperMove.Kind.LOOP ? moved % move.ticks : Math.min(move.ticks, moved);
                looks = looksDuring(move);
            } else {
                boolean load = !golem.getMainHandItem().isEmpty();
                name = goes ? runs ? "run" : load ? "walk_load" : golem.age().isStiff() ? "walk_stiff" : "walk" : load ? "idle_load" : "idle";
                time = -1;
                looks = runs && goes ? 0.3F : 1;
            }
            Clip clip = clip(model, golem, name);
            if (clip == null) return;
            if (time < 0) time = goes ? steps * clip.ticks : idle % clip.ticks;

            // From whatever it showed, into the new clip, which already runs.
            long since = move == CopperMove.NONE && !statue ? 0 : began;
            if (!name.equals(playing) || since != playingSince) {
                blend = fresh ? 0 : move == CopperMove.THAW ? BLEND_THAW : BLEND;
                blended = 0;
                playing = name;
                playingSince = since;
                System.arraycopy(shown, 0, from, 0, shown.length);
            } else if (fresh) blend = 0;
            blended += gone;
            clip.at(time, wanted);
            float share = blend <= 0 ? 1 : Mth.clamp(blended / blend, 0, 1), eased = share * share * (3 - 2 * share);
            for (int i = 0; i < shown.length; i++) {
                float begin = from[i];
                // The short way round: its whirled head ends two whole turns on.
                if (i % CHANNELS < 3) begin -= Mth.TWO_PI * Math.round((begin - wanted[i]) / Mth.TWO_PI);
                shown[i] = eased >= 1 ? wanted[i] : begin + (wanted[i] - begin) * eased;
            }
            look = fresh ? looks : Mth.approach(look, looks, gone / LOOK_EASE);

            for (int b = 0; b < BONES.length; b++) {
                GeoBone bone = bones.get(BONES[b]);
                if (bone == null) continue;
                BoneAnimationQueue queue = new BoneAnimationQueue(bone);
                int i = b * CHANNELS;
                queue.addRotations(point(shown[i]), point(shown[i + 1]), point(shown[i + 2]));
                queue.addPositions(point(shown[i + 3]), point(shown[i + 4]), point(shown[i + 5]));
                boneAnimationQueues.put(BONES[b], queue);
            }
        }

        private static AnimationPoint point(float value) {
            return new AnimationPoint(null, 1, 1, value, value);
        }

        /** How fast it goes over the ground, and how far on in its steps it is. */
        private void go(CopperGolemEntity golem, Vec3 to, float gone, boolean fresh) {
            if (gone <= 0 && !fresh) return;
            double way = Math.sqrt(Mth.square(to.x - at.x) + Mth.square(to.z - at.z));
            at = to;
            idle += gone;
            if (fresh || way > 1.5) {
                // Come into sight, or put somewhere else.
                if (fresh) pace = golem.getDeltaMovement().horizontalDistance();
                way = 0;
            } else pace += (way / gone - pace) * (1 - Math.exp(-gone / 1.5));
            boolean went = goes;
            still = pace > STANDS_UNDER ? 0 : still + gone;
            goes = goes ? still < GOES_ON && !fresh || pace > STANDS_UNDER : pace > GOES_FROM;
            if (goes && !went) steps = 0;
            if (went && !goes) idle = 0;
            double walks = WALKS * golem.age().pace();
            slow = pace > walks * RUNS_UNTIL ? 0 : slow + gone;
            fast = pace > walks * RUNS_FROM ? fast + gone : 0;
            runs = goes && (runs ? slow < RUNS_ON : fast >= RUNS_AFTER);
            double stride = runs ? RUN_STRIDE : golem.getMainHandItem().isEmpty() && golem.age().isStiff() ? STIFF_STRIDE : WALK_STRIDE;
            steps = (steps + way / stride) % 1;
        }

        /** Which move it is in; true when it is, or is just becoming, a statue. */
        private boolean act(CopperGolemEntity golem, float gone, boolean fresh) {
            CopperMove asked = golem.move();
            moved += gone;
            if (golem.moveBegan() != began || fresh) {
                began = golem.moveBegan();
                move = asked;
                moved = fresh || golem.moveAge() > LATE ? golem.moveAge() : 0;
            }
            if (golem.isFrozenStiff()) {
                if (asked != CopperMove.FREEZE) moved = CopperMove.FREEZE.ticks;      // loaded as one: no stiffening again
                return true;
            }
            // Scraped loose, but the word of its new move is not here yet.
            if (move == CopperMove.FREEZE && moved > LATE) move = CopperMove.NONE;
            if (move.ends() && moved >= move.ticks || goes && moved > SLIDES && move.kind == CopperMove.Kind.IDLE) move = CopperMove.NONE;
            return false;
        }

        private Clip clip(GeoModel<CopperGolemEntity> model, CopperGolemEntity golem, String name) {
            Animation animation = model.getAnimation(golem, name);
            if (animation == null) return null;
            Clip known = clips.get(name);
            // Another one after the resources were loaded anew.
            if (known == null || known.source != animation) clips.put(name, known = new Clip(animation));
            return known;
        }
    }

    /** One clip as plain numbers: for each bone and channel its key times (ticks) and values, as GeckoLib read them. */
    private static final class Clip {

        final Animation source;
        final double ticks;
        private final double[][] times = new double[BONES.length * CHANNELS][];
        private final float[][] values = new float[BONES.length * CHANNELS][];

        Clip(Animation animation) {
            source = animation;
            ticks = Math.max(1, animation.length());
            for (BoneAnimation bone : animation.boneAnimations()) {
                int b = List.of(BONES).indexOf(bone.boneName());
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
                int next = 0;
                while (next < when.length && when[next] <= time) next++;
                if (next == 0 || next == when.length) pose[c] = values[c][Math.min(next, when.length - 1)];
                else {
                    float before = values[c][next - 1];
                    pose[c] = before + (values[c][next] - before) * (float) ((time - when[next - 1]) / (when[next] - when[next - 1]));
                }
            }
        }
    }
}
