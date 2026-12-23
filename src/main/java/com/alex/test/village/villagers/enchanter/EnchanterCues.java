package com.alex.test.village.villagers.enchanter;

import com.alex.test.animation.VillagerAnimationState;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What is heard in each of the enchanter's moves, and when: the very moments its clips were made to (tools/enchanter/clips),
 * in seconds of the clip. A sound that takes a while to swell (a page turning, a book put down) starts that much sooner.
 * Each client plays them by the clip it shows ({@code client.EnchanterSounds}). The chime of a finished book is not in here:
 * it comes with its letters ({@code client.EnchanterMoments}). No Minecraft in here, so it can be run on its own.
 */
public final class EnchanterCues {

    /** What makes the sound; which of Minecraft's own it is, is in {@code client.EnchanterSounds}. */
    public enum Noise {
        PAGE, QUILL, BOOK_DOWN, BOOK_SHUT, OFF_SHELF, TAP, ROBE, CLOTH, FLUTTER, NOTE, CRACK, GRIND, BRUSH, BREATH, SPARKLE,
        CANE, STALK, TABLE, THREAD, THREAD_SNAP, WHOOSH, SPELL, INHALE, WINGS, BONE, WHISPER, YES, NO,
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
        // ---- at the shelf
        moves(VillagerAnimationState.ENCH_PULL,
                new Cue(.40, Noise.TAP, .14, 1.5), new Cue(.55, Noise.TAP, .14, 1.6),      // its finger skips along the spines
                new Cue(.70, Noise.TAP, .14, 1.7), new Cue(.85, Noise.TAP, .14, 1.8),
                new Cue(1.45, Noise.OFF_SHELF, .6, 1), new Cue(1.62, Noise.BOOK_DOWN, 1, 1.1),
                new Cue(1.96, Noise.BREATH, 1, .8),                                          // blows the dust off
                new Cue(2.45, Noise.PAGE, .5, 1.05));                                        // tossed, and it falls open
        moves(VillagerAnimationState.ENCH_STUDY,
                new Cue(3.06, Noise.TAP, .12, 1.3), new Cue(3.30, Noise.PAGE, .5, 1));
        moves(VillagerAnimationState.ENCH_AHA,
                new Cue(.55, Noise.YES, .4, 1.05), new Cue(.86, Noise.STEP, .35, 1),
                new Cue(1.35, Noise.BOOK_SHUT, .6, 1.2), new Cue(1.95, Noise.BOOK_SHUT, .8, 1),   // claps it shut; home in the shelf
                new Cue(2.08, Noise.BOOK_DOWN, .9, 1.1));                                    // a pat

        // ---- a book
        moves(VillagerAnimationState.ENCH_LAY_OUT,
                new Cue(.14, Noise.ROBE, .5, 1.1), new Cue(.84, Noise.NOTE, .3, .75),        // lets go of it, and it hangs there
                new Cue(1.50, Noise.CLOTH, .3, 1.2), new Cue(1.87, Noise.CLOTH, .3, 1.3));   // one sleeve, the other
        moves(VillagerAnimationState.ENCH_CRUSH,
                new Cue(.18, Noise.CLOTH, .25, 1.3), new Cue(.90, Noise.TAP, .4, 1.2),       // claps the lapis out of the air
                new Cue(.98, Noise.GRIND, 1.6, 1.1), new Cue(1.20, Noise.GRIND, 1.6, 1), new Cue(1.40, Noise.CRACK, .6, 1.1),
                new Cue(1.92, Noise.BREATH, 1, .75), new Cue(2.12, Noise.SPARKLE, .9, 1.2),  // blown over the book, and in
                new Cue(2.20, Noise.PAGE, .5, .95), new Cue(2.38, Noise.NOTE, .35, 1.1),     // springs open
                new Cue(2.90, Noise.BRUSH, 2, 1.2));
        moves(VillagerAnimationState.ENCH_WRITE,
                new Cue(.30, Noise.QUILL, .9, 1.6), new Cue(.63, Noise.QUILL, .9, 1.75), new Cue(.95, Noise.QUILL, .9, 1.5),
                new Cue(1.82, Noise.NOTE, .25, 1.5), new Cue(2.17, Noise.TAP, .15, 1.5),     // on the page; the full stop
                new Cue(3.26, Noise.QUILL, 1, 1.15), new Cue(4.33, Noise.NOTE, .35, 1));     // one big letter
        moves(VillagerAnimationState.ENCH_REACH,
                new Cue(.50, Noise.CLOTH, .2, 1.1),
                new Cue(.85, Noise.NOTE, .16, 1), new Cue(1.00, Noise.NOTE, .2, 1.2), new Cue(1.12, Noise.NOTE, .24, 1.4),
                new Cue(1.24, Noise.WHOOSH, .35, 1.3), new Cue(1.26, Noise.NOTE, .35, 1.7),  // snatched
                new Cue(1.47, Noise.STEP, .4, .9), new Cue(2.10, Noise.BOOK_SHUT, .5, 1.1), new Cue(2.40, Noise.TAP, .3, .9));
        moves(VillagerAnimationState.ENCH_PAGE,
                new Cue(.68, Noise.PAGE, .6, .95));
        moves(VillagerAnimationState.ENCH_STRUGGLE,
                new Cue(.12, Noise.BOOK_DOWN, 1, 1.3), new Cue(.38, Noise.FLUTTER, .15, .9),
                new Cue(.68, Noise.ROBE, .5, 1.2), new Cue(1.35, Noise.FLUTTER, .12, 1.1),
                new Cue(1.91, Noise.BOOK_SHUT, .6, .8), new Cue(2.15, Noise.BOOK_SHUT, .9, 1.3),   // down with it; the slap
                new Cue(2.40, Noise.NO, .35, 1.05));
        moves(VillagerAnimationState.ENCH_SEAL,
                new Cue(.16, Noise.TAP, .25, 1.3), new Cue(.42, Noise.PAGE, .4, .9), new Cue(1.15, Noise.STEP, .5, .9),
                new Cue(1.74, Noise.WHOOSH, .2, 1.2), new Cue(1.92, Noise.BOOK_DOWN, 1, 1.1),   // off its fist, and caught
                new Cue(2.42, Noise.ROBE, .5, 1), new Cue(2.74, Noise.CLOTH, .3, .9));

        // ---- paper, a binding, a book on a tool
        moves(VillagerAnimationState.ENCH_PAPER,
                new Cue(.22, Noise.CLOTH, .25, 1), new Cue(.56, Noise.CANE, .35, 1.3), new Cue(1.42, Noise.CANE, .25, 1.1),
                new Cue(1.88, Noise.STALK, .25, 1), new Cue(2.03, Noise.STALK, .25, 1.1),    // squares them
                new Cue(2.70, Noise.CANE, .6, .8), new Cue(2.70, Noise.TABLE, .35, .8),      // the first press, rolled in
                new Cue(2.94, Noise.CANE, .2, .9), new Cue(3.22, Noise.CANE, .2, 1),
                new Cue(3.85, Noise.CANE, .7, .7), new Cue(3.85, Noise.TABLE, .4, .7), new Cue(4.24, Noise.STEP, .4, 1),
                new Cue(4.50, Noise.TAP, .12, 1.8), new Cue(4.60, Noise.TAP, .12, 1.9), new Cue(4.70, Noise.TAP, .12, 1.8),
                new Cue(4.82, Noise.QUILL, 1, .8), new Cue(5.22, Noise.PAGE, .6, .85),       // peels it off, whips it free
                new Cue(6.40, Noise.QUILL, .9, 1.3), new Cue(6.80, Noise.ROBE, .45, 1.1));   // rolls it up; into the sleeve
        moves(VillagerAnimationState.ENCH_BIND,
                new Cue(.18, Noise.ROBE, .5, 1), new Cue(.42, Noise.CLOTH, .5, .8),
                new Cue(.75, Noise.BOOK_SHUT, .6, .7), new Cue(.75, Noise.STEP, .35, 1),     // the hide slapped down
                new Cue(.95, Noise.TAP, .25, 1.3), new Cue(1.10, Noise.TAP, .35, 1.2), new Cue(1.20, Noise.PAGE, .3, 1.2),
                new Cue(1.95, Noise.CLOTH, .7, .7), new Cue(2.00, Noise.BRUSH, 2, .9),     // folded, and down the fold
                new Cue(2.70, Noise.TAP, .15, 1.8), new Cue(2.93, Noise.THREAD, .5, 1.2),
                new Cue(3.32, Noise.TAP, .15, 1.8), new Cue(3.61, Noise.THREAD, .5, 1.1),
                new Cue(4.23, Noise.THREAD_SNAP, .4, 1.4), new Cue(4.60, Noise.BOOK_SHUT, .8, 1.1), new Cue(4.60, Noise.STEP, .3, 1),
                new Cue(5.28, Noise.ROBE, .45, 1));
        moves(VillagerAnimationState.ENCH_FIT,
                new Cue(.10, Noise.ROBE, .4, 1), new Cue(1.05, Noise.TABLE, .4, 1.2), new Cue(1.25, Noise.PAGE, .4, 1.1),
                new Cue(1.95, Noise.QUILL, 1, .85),                                          // tears the writing off the page
                new Cue(2.45, Noise.NOTE, .2, .8), new Cue(2.55, Noise.NOTE, .22, .95),      // letter after letter into the tool
                new Cue(2.65, Noise.NOTE, .25, 1.1), new Cue(2.75, Noise.NOTE, .28, 1.25),
                new Cue(3.10, Noise.NOTE, .3, 1.4), new Cue(3.20, Noise.NOTE, .3, 1.6),
                new Cue(3.45, Noise.SPELL, .8, 1), new Cue(3.65, Noise.NOTE, .6, 1),         // the tap: it is in
                new Cue(3.80, Noise.BOOK_SHUT, .6, 1.2), new Cue(3.90, Noise.TAP, .5, .9),
                new Cue(4.24, Noise.WHOOSH, .15, 1.4), new Cue(4.64, Noise.ROBE, .4, 1.1));  // twirls it, puts it away

        // ---- the trance, heard by the player it has only
        moves(VillagerAnimationState.ENCH_OMEN,
                new Cue(.95, Noise.WHISPER, 2, .7));
        moves(VillagerAnimationState.ENCH_TAKEN,
                new Cue(0, Noise.FLUTTER, .16, .8), new Cue(.30, Noise.BOOK_SHUT, .5, .7), new Cue(.30, Noise.STEP, .35, 1),
                new Cue(.52, Noise.ROBE, .5, 1.1), new Cue(1.02, Noise.NOTE, .25, .6),       // it goes in at the shoulder
                new Cue(1.00, Noise.PAGE, .6, .8), new Cue(1.14, Noise.WINGS, .2, .9), new Cue(1.30, Noise.PAGE, .6, 1.1));
        moves(VillagerAnimationState.ENCH_HOLLOW,                                            // the hand writes in bursts, far too fast
                new Cue(0, Noise.QUILL, 1, 1.9), new Cue(.33, Noise.QUILL, 1, 2),
                new Cue(1.75, Noise.QUILL, 1, 1.9), new Cue(2.05, Noise.QUILL, 1, 2),
                new Cue(3.35, Noise.QUILL, 1, 1.8), new Cue(3.68, Noise.QUILL, 1, 1.9), new Cue(3.95, Noise.QUILL, 1, 2),
                new Cue(4.36, Noise.CLOTH, .35, .8),                                         // plucked up again
                new Cue(5.20, Noise.QUILL, 1, 1.9), new Cue(5.53, Noise.QUILL, 1, 1.8), new Cue(5.80, Noise.QUILL, 1, 2));
        moves(VillagerAnimationState.ENCH_TWITCH,
                new Cue(.15, Noise.BOOK_SHUT, .9, .7), new Cue(.55, Noise.BONE, .5, 1.3));   // its neck
        moves(VillagerAnimationState.ENCH_DROPPED,
                new Cue(.16, Noise.STEP, .7, .8), new Cue(.30, Noise.TABLE, .5, .9), new Cue(1.30, Noise.CLOTH, .25, 1.2),
                new Cue(1.66, Noise.BOOK_DOWN, 1, 1.1));
        moves(VillagerAnimationState.ENCH_SLAM,
                new Cue(0, Noise.INHALE, .8, 1.2), new Cue(.79, Noise.STEP, .6, .8),
                new Cue(2.38, Noise.ROBE, .5, 1), new Cue(2.74, Noise.CLOTH, .3, .9));
    }

    /** Added to both ends of a tick (in ticks), so neither falls right on a sound: rounding would lose it or play it twice. */
    private static final double HAIR = 0.0137;

    private EnchanterCues() {}

    private static void moves(VillagerAnimationState clip, Cue... cues) {
        Arrays.sort(cues, java.util.Comparator.comparingDouble(Cue::at));
        CUES.put(clip, List.of(cues));
    }

    /** What is heard in {@code clip}, in order. */
    public static List<Cue> of(VillagerAnimationState clip) {
        return CUES.getOrDefault(clip, List.of());
    }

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
        int first = clip.isEnchanterLoop() ? (int) Math.max(0, Math.floor(before / length)) : 0;
        int last = clip.isEnchanterLoop() ? (int) Math.floor(now / length) : 0;
        for (int round = first; round <= last; round++) {
            for (Cue cue : cues) {
                double at = cue.at() * 20 + round * length;
                if (at > before && at <= now) heard.accept(cue);
            }
        }
    }
}
