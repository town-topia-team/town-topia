package com.alex.test.village.villagers.teacher;

import com.alex.test.animation.VillagerAnimationState;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * What is heard in each of the Teacher's moves, and when: the moments its clips were made to (tools/teacher/takes), in seconds
 * of the clip. A sound that takes a while to swell (a page, a voice) starts that much sooner. Each client plays them by the
 * clip it shows ({@code client.TeacherSounds}), so they stay with the hands, also for a sad teacher and in the preview.
 * A class goes on nearly all day: few sounds, and soft ones, the bell apart. No Minecraft in here, so JUnit can run it.
 */
public final class TeachCues {

    /** What makes the sound; which of Minecraft's own it is, is in {@code client.TeacherSounds}. */
    public enum Noise {
        BELL, TAP, PAGE, BOOK_SHUT, QUILL, PAT, WHOOSH, STEEL, SWEEP, STRING, SHOOT, SNIFF, HMM, HUH, YES, NO,
        /** Its foot on whatever floor it stands on. */
        STEP
    }

    /** One sound: the second of the clip it starts at, how loud and how high. */
    public record Cue(double at, Noise noise, float volume, float pitch) {
        private Cue(double at, Noise noise, double volume, double pitch) {
            this(at, noise, (float) volume, (float) pitch);
        }
    }

    private static final Map<VillagerAnimationState, List<Cue>> CUES = new EnumMap<>(VillagerAnimationState.class);

    static {
        // ---- the lesson's thing
        cues(TEACH_SHOW,
                new Cue(.54, Noise.STEP, .2, 1),
                new Cue(1.82, Noise.TAP, .3, 1.1), new Cue(2.08, Noise.TAP, .35, 1.2),          // the stick on it: "this one"
                new Cue(2.72, Noise.STEP, .2, 1));
        cues(TEACH_EXPLAIN,
                new Cue(.56, Noise.TAP, .3, 1.1), new Cue(.86, Noise.TAP, .3, 1.2),
                new Cue(1.70, Noise.HMM, .25, 1),                                               // "...is this big"
                new Cue(4.15, Noise.HUH, .3, 1.1), new Cue(4.22, Noise.WHOOSH, .25, 1.1), new Cue(4.31, Noise.STEP, .3, .95));
        cues(TEACH_POINT,
                new Cue(1.12, Noise.HUH, .35, 1.2), new Cue(1.17, Noise.WHOOSH, .35, 1.2));     // "you!"
        cues(TEACH_ACT_SWING,
                new Cue(2.13, Noise.WHOOSH, .5, .85), new Cue(2.16, Noise.STEP, .4, .9), new Cue(2.72, Noise.STEP, .2, 1));
        cues(TEACH_ACT_SWORD,
                new Cue(.85, Noise.STEEL, .5, 1.5), new Cue(1.13, Noise.STEP, .4, .9),          // out of the fist, on guard
                new Cue(1.78, Noise.SWEEP, .25, 1.1), new Cue(1.84, Noise.STEP, .4, .85),
                new Cue(2.56, Noise.STEP, .3, 1.1), new Cue(3.20, Noise.STEEL, .4, 1.25));
        cues(TEACH_ACT_BOW,
                new Cue(.72, Noise.STEP, .25, 1), new Cue(.75, Noise.STRING, .5, 1.05),
                new Cue(2.12, Noise.SHOOT, .22, 1.1), new Cue(2.85, Noise.YES, .25, 1.1));      // it has hit
        cues(TEACH_ACT_FOOD,
                new Cue(.42, Noise.SNIFF, 1, .85), new Cue(1.36, Noise.HMM, .35, .85),          // "mmmh"
                new Cue(2.08, Noise.HUH, .3, 1.35));                                            // "oh, the class!"
        cues(TEACH_ACT_SMALL,
                new Cue(.47, Noise.TAP, .2, .8), new Cue(.87, Noise.TAP, .25, .75),             // it drops on its fist
                new Cue(1.88, Noise.HUH, .28, 1.25), new Cue(2.62, Noise.STEP, .3, 1));
        cues(TEACH_TRIP,
                new Cue(.38, Noise.HUH, .35, 1.2), new Cue(.46, Noise.WHOOSH, .25, 1.1), new Cue(.55, Noise.STEP, .25, 1),
                new Cue(3.55, Noise.STEP, .2, 1), new Cue(3.90, Noise.HMM, .28, 1.05), new Cue(5.64, Noise.STEP, .2, 1));

        // ---- books
        cues(TEACH_READ_ALOUD,
                new Cue(.75, Noise.HMM, .3, .95), new Cue(2.00, Noise.HUH, .35, .9), new Cue(2.12, Noise.WHOOSH, .25, .8),   // the wave
                new Cue(6.80, Noise.PAGE, .3, 1));
        cues(TEACH_READ_QUIET,
                new Cue(3.08, Noise.PAGE, .28, 1));
        Cue[] marking = {
                new Cue(.74, Noise.QUILL, .7, 1.8), new Cue(1.38, Noise.QUILL, .7, 1.9),        // tick, tick
                new Cue(4.72, Noise.QUILL, .6, 1.4), new Cue(5.62, Noise.QUILL, .9, 1.6),       // a tired line; a tick from the heels
                new Cue(7.02, Noise.PAGE, .28, .95)};
        cues(TEACH_MARK, marking);
        cues(TEACH_MARK_OWN, marking);

        // ---- the children
        cues(TEACH_QUESTION,
                new Cue(.36, Noise.HUH, .3, 1.25), new Cue(1.18, Noise.TAP, .2, .8),            // "yes, you?"; the stick on the floor
                new Cue(2.55, Noise.YES, .35, 1.05), new Cue(2.76, Noise.STEP, .2, 1));
        Cue[] leaningIn = {
                new Cue(.60, Noise.PAGE, .25, 1.1), new Cue(1.34, Noise.TAP, .14, 1.5), new Cue(1.80, Noise.TAP, .18, 1.4),
                new Cue(2.86, Noise.YES, .3, 1.1), new Cue(3.42, Noise.BOOK_SHUT, .3, 1.2),
                new Cue(3.63, Noise.PAT, .35, 1), new Cue(3.97, Noise.PAT, .35, 1.05)};
        cues(TEACH_LEAN_IN, leaningIn);
        cues(TEACH_LEAN_IN_STAND, leaningIn);
        Cue[] waking = {
                new Cue(1.67, Noise.PAT, .3, 1.1), new Cue(1.95, Noise.PAT, .4, 1.15),
                new Cue(2.78, Noise.NO, .3, 1.1), new Cue(4.63, Noise.PAT, .25, .95)};          // the finger wags; a kind pat
        cues(TEACH_WAKE, waking);
        cues(TEACH_WAKE_STAND, waking);

        // ---- the bell and the yard
        cues(TEACH_BELL,
                new Cue(.60, Noise.BELL, 1.6, 1.5), new Cue(1.20, Noise.BELL, 1.6, 1.5), new Cue(1.80, Noise.BELL, 1.6, 1.5));
        cues(TEACH_BELL_HOME,
                new Cue(.50, Noise.BELL, 1.6, 1.5));                                            // TeachMoves.HOME_BELL_RING: the class is off
        cues(TEACH_WATCH,
                new Cue(5.02, Noise.YES, .22, 1.15));                                           // a laugh
    }

    private TeachCues() {}

    private static void cues(VillagerAnimationState clip, Cue... cues) {
        CUES.put(clip, Arrays.stream(cues).sorted((a, b) -> Double.compare(a.at(), b.at())).toList());
    }

    /** The sounds of {@code clip} in order; none for a clip that is not the Teacher's. */
    public static List<Cue> of(VillagerAnimationState clip) {
        return CUES.getOrDefault(clip, List.of());
    }

    /** A hair more, so that rounding never puts a cue on neither side of a tick. */
    private static final double HAIR = 0.0137;

    /**
     * Every sound of {@code clip} that starts after clip tick {@code before} and not after {@code now}, a loop's round by round.
     * Both count from the end of the blend in; {@code before} is negative for a clip that has just begun.
     */
    public static void between(VillagerAnimationState clip, double before, double now, Consumer<Cue> heard) {
        before += HAIR;
        now += HAIR;
        if (now < 0) return;
        List<Cue> cues = of(clip);
        int length = VillagerAnimationState.cycleTicks(clip);
        boolean loop = clip.isTeacherLoop();
        int first = loop ? (int) Math.max(0, Math.floor(before / length)) : 0, last = loop ? (int) Math.floor(now / length) : 0;
        for (int round = first; round <= last; round++) {
            for (Cue cue : cues) {
                double at = cue.at() * 20 + round * length;
                if (at > before && at <= now) heard.accept(cue);
            }
        }
    }
}
