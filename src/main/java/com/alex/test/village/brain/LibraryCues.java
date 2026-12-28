package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * What is heard in each move of a reader ({@link LibraryMoves}), and when, in seconds of the clip. Each client plays them by
 * the clip it shows ({@code client.LibrarySounds}), so they stay with the hands. A library is quiet: few sounds, and soft
 * ones. No Minecraft in here, so JUnit can run it.
 */
public final class LibraryCues {

    /** What makes the sound; which of Minecraft's own it is, is in {@code client.LibrarySounds}. */
    public enum Noise {
        PAGE(8), PAT(8), BRUSH(8), DUST(8), TAKE(10), PUT(10), WHOOSH(10), SHUT(12),
        HMM(8, true), SIGH(8, true), GIGGLE(8, true), SNIFF(10, true), YAWN(10, true), AHA(10, true), UGH(10, true),
        GASP(12, true), SNORE(12, true), SHH(12, true), YELP(16, true), LAUGH(16, true);

        /** Blocks at which it can no longer be heard. */
        public final int reach;
        /** Made with the mouth. */
        public final boolean voice;

        Noise(int reach) { this(reach, false); }
        Noise(int reach, boolean voice) {
            this.reach = reach;
            this.voice = voice;
        }
    }

    /** One sound: the second of the clip it starts at, how loud and how high. */
    public record Cue(double at, Noise noise, float volume, float pitch) {
        private Cue(double at, Noise noise, double volume, double pitch) {
            this(at, noise, (float) volume, (float) pitch);
        }
    }

    /** By move: standing, and on a chair where the moments are others there. */
    private static final Map<VillagerAnimationState, List<Cue>> STANDING = new EnumMap<>(VillagerAnimationState.class),
            SEATED = new EnumMap<>(VillagerAnimationState.class);

    static {
        // The moments are from the makers of the clips (tools/library/PROGRESS.md). Not every one of them makes a sound.
        // ---- at the shelf
        both(LIB_BROWSE, new Cue(2.15, Noise.PAT, .1, 1.3), new Cue(2.36, Noise.PAT, .1, 1.4), new Cue(2.70, Noise.HMM, .2, 1.05), new Cue(3.70, Noise.PAT, .08, 1.3));
        both(LIB_PULL_HIGH, new Cue(.94, Noise.PAT, .1, 1.3), new Cue(1.34, Noise.TAKE, .4, 1), new Cue(1.65, Noise.PAT, .15, 1), new Cue(2.15, Noise.BRUSH, .12, 1.2));
        both(LIB_PULL_LOW, new Cue(1.12, Noise.TAKE, .4, .95), new Cue(1.50, Noise.DUST, .25, 1.5));
        both(LIB_PULL_STUCK, new Cue(1.24, Noise.PAT, .15, .9), new Cue(1.86, Noise.PAT, .2, .9), new Cue(2.02, Noise.PAT, .2, .85), new Cue(2.21, Noise.PAT, .25, .8),
                new Cue(2.30, Noise.TAKE, .45, .9), new Cue(2.42, Noise.GASP, .25, 1.2), new Cue(2.90, Noise.PAT, .25, 1), new Cue(3.28, Noise.DUST, .3, 1.5),
                new Cue(4.17, Noise.PAT, .12, 1.2));
        both(LIB_WRONG, new Cue(.55, Noise.TAKE, .4, 1), new Cue(1.10, Noise.PAGE, .22, 1.1), new Cue(2.00, Noise.UGH, .2, 1.15), new Cue(2.50, Noise.UGH, .14, 1),
                new Cue(2.68, Noise.SHUT, .35, 1.2), new Cue(3.32, Noise.PUT, .4, 1.1), new Cue(3.52, Noise.PAT, .15, 1), new Cue(4.05, Noise.BRUSH, .1, 1.1),
                new Cue(4.30, Noise.BRUSH, .1, 1.2));
        both(LIB_PUT_HIGH, new Cue(.82, Noise.PAT, .15, 1.1), new Cue(1.40, Noise.PUT, .4, 1), new Cue(1.66, Noise.PAT, .1, 1.2), new Cue(1.86, Noise.PAT, .1, 1.3));
        both(LIB_PUT_LOW, new Cue(1.40, Noise.PUT, .4, .95), new Cue(1.68, Noise.PAT, .12, 1.2), new Cue(1.88, Noise.PAT, .12, 1.3));

        // ---- reading
        standing(LIB_SETTLE, new Cue(.60, Noise.PAGE, .22, .9), new Cue(1.05, Noise.PAGE, .2, 1.1), new Cue(1.35, Noise.PAGE, .2, 1.2));
        seated(LIB_SETTLE, new Cue(1.96, Noise.PAT, .2, .7), new Cue(2.10, Noise.SIGH, .16, .85), new Cue(2.46, Noise.PAT, .12, 1.1), new Cue(2.70, Noise.PAT, .12, 1.2),
                new Cue(3.00, Noise.PAGE, .22, .9));
        both(LIB_CALM, new Cue(11.70, Noise.PAGE, .22, 1));
        both(LIB_CALM_LATE, new Cue(3.70, Noise.PAGE, .22, 1));
        both(LIB_DEEP, new Cue(4.95, Noise.GASP, .15, 1.15), new Cue(5.75, Noise.SIGH, .14, .9), new Cue(6.35, Noise.PAGE, .25, 1.1));
        standing(LIB_EASY, new Cue(1.75, Noise.PAT, .06, 1.2), new Cue(2.05, Noise.PAT, .06, 1.2), new Cue(2.37, Noise.PAT, .06, 1.2), new Cue(3.30, Noise.PAT, .06, 1.2),
                new Cue(3.55, Noise.PAT, .06, 1.2), new Cue(4.75, Noise.PAGE, .22, .95), new Cue(4.90, Noise.PAT, .12, .8));
        seated(LIB_EASY, new Cue(4.75, Noise.PAGE, .22, .95), new Cue(5.80, Noise.PAT, .08, 1.3), new Cue(6.05, Noise.PAT, .08, 1.4));
        both(LIB_THINK, new Cue(1.10, Noise.PAT, .08, 1.4), new Cue(1.27, Noise.PAT, .08, 1.4), new Cue(1.67, Noise.PAT, .08, 1.3), new Cue(2.70, Noise.AHA, .18, 1.05));
        both(LIB_LOST, new Cue(.30, Noise.HMM, .2, 1.2), new Cue(1.55, Noise.PAGE, .2, 1.1), new Cue(1.95, Noise.PAGE, .2, 1.15), new Cue(2.25, Noise.PAGE, .2, 1.2),
                new Cue(2.75, Noise.PAGE, .2, 1.1), new Cue(3.60, Noise.PAT, .1, 1.3), new Cue(3.75, Noise.AHA, .2, 1.1), new Cue(4.70, Noise.PAGE, .2, 1),
                new Cue(5.00, Noise.PAGE, .2, 1.05));
        both(LIB_LINE, new Cue(3.75, Noise.PAT, .06, 1.5), new Cue(4.10, Noise.PAT, .06, 1.5));
        standing(LIB_SHIFT, new Cue(1.15, Noise.PAT, .06, .9), new Cue(2.20, Noise.PAT, .06, 1));
        seated(LIB_SHIFT, new Cue(1.05, Noise.BRUSH, .08, .8), new Cue(1.65, Noise.BRUSH, .08, .9), new Cue(2.30, Noise.PAT, .1, .7));
        both(LIB_ROUND, new Cue(3.10, Noise.SIGH, .08, 1.1));
        both(LIB_STRETCH, new Cue(2.10, Noise.YAWN, .22, .75), new Cue(3.05, Noise.SIGH, .16, .85), new Cue(4.35, Noise.PAGE, .15, 1));

        // ---- what is in the book
        standing(LIB_FUNNY, new Cue(.67, Noise.GIGGLE, .1, 1.5), new Cue(.97, Noise.GIGGLE, .12, 1.5), new Cue(1.75, Noise.LAUGH, .35, 1.2), new Cue(2.35, Noise.LAUGH, .28, 1.3),
                new Cue(2.60, Noise.PAT, .15, 1), new Cue(2.86, Noise.PAT, .15, .8), new Cue(3.20, Noise.PAT, .1, 1), new Cue(4.73, Noise.GIGGLE, .12, 1.6),
                new Cue(5.05, Noise.GIGGLE, .1, 1.6));
        seated(LIB_FUNNY, new Cue(.67, Noise.GIGGLE, .1, 1.5), new Cue(.97, Noise.GIGGLE, .12, 1.5), new Cue(1.75, Noise.LAUGH, .35, 1.2), new Cue(1.86, Noise.SHUT, .25, 1.1),
                new Cue(2.00, Noise.PAT, .15, 1), new Cue(2.28, Noise.PAT, .15, 1), new Cue(2.35, Noise.LAUGH, .28, 1.3), new Cue(2.70, Noise.PAT, .15, 1),
                new Cue(2.96, Noise.PAT, .12, 1), new Cue(4.73, Noise.GIGGLE, .12, 1.6), new Cue(5.05, Noise.GIGGLE, .1, 1.6));
        standing(LIB_SCARY, new Cue(.50, Noise.GASP, .18, 1.2), new Cue(3.40, Noise.YELP, .35, 1.35), new Cue(3.60, Noise.SHUT, .4, 1.1), new Cue(3.70, Noise.PAT, .25, .8),
                new Cue(3.75, Noise.PAT, .2, .7), new Cue(4.40, Noise.GASP, .14, 1.3), new Cue(4.85, Noise.PAGE, .15, .8), new Cue(5.48, Noise.SHUT, .28, 1.2));
        seated(LIB_SCARY, new Cue(.50, Noise.GASP, .18, 1.2), new Cue(3.40, Noise.YELP, .35, 1.35), new Cue(3.60, Noise.SHUT, .4, 1.1), new Cue(3.75, Noise.PAT, .25, .8),
                new Cue(4.40, Noise.GASP, .14, 1.3), new Cue(4.85, Noise.PAGE, .15, .8), new Cue(5.48, Noise.SHUT, .28, 1.2));
        standing(LIB_ADVENTURE, new Cue(.68, Noise.WHOOSH, .15, 1.3), new Cue(1.08, Noise.WHOOSH, .15, 1.2), new Cue(1.50, Noise.WHOOSH, .18, 1.3), new Cue(1.85, Noise.WHOOSH, .18, 1.1),
                new Cue(2.36, Noise.SHUT, .4, .8), new Cue(3.05, Noise.WHOOSH, .2, 1), new Cue(4.92, Noise.HMM, .16, 1.2), new Cue(5.13, Noise.HMM, .16, 1.1),
                new Cue(5.78, Noise.WHOOSH, .1, 1.4), new Cue(6.12, Noise.PAT, .1, 1.1));
        seated(LIB_ADVENTURE, new Cue(1.00, Noise.WHOOSH, .15, 1.3), new Cue(1.37, Noise.WHOOSH, .15, 1.2), new Cue(1.84, Noise.WHOOSH, .18, 1.1), new Cue(1.84, Noise.PAT, .2, .8),
                new Cue(2.36, Noise.SHUT, .4, .8), new Cue(3.05, Noise.WHOOSH, .2, 1), new Cue(4.92, Noise.HMM, .16, 1.2), new Cue(5.13, Noise.HMM, .16, 1.1),
                new Cue(5.78, Noise.WHOOSH, .1, 1.4), new Cue(6.12, Noise.PAT, .1, 1.1));
        standing(LIB_SAD, new Cue(1.50, Noise.SNIFF, .45, .9), new Cue(2.86, Noise.SNIFF, .45, .85), new Cue(3.20, Noise.SHUT, .2, .9), new Cue(3.94, Noise.SNIFF, .3, .9),
                new Cue(5.10, Noise.SIGH, .18, .75), new Cue(5.35, Noise.PAGE, .15, .9), new Cue(6.24, Noise.SNIFF, .3, 1));
        seated(LIB_SAD, new Cue(1.50, Noise.SNIFF, .45, .9), new Cue(2.86, Noise.SNIFF, .45, .85), new Cue(3.00, Noise.SHUT, .2, .9),
                new Cue(5.10, Noise.SIGH, .18, .75), new Cue(5.50, Noise.PAGE, .15, .9), new Cue(6.24, Noise.SNIFF, .3, 1));
        standing(LIB_CLEVER, new Cue(1.18, Noise.BRUSH, .1, 1.3), new Cue(1.60, Noise.BRUSH, .1, 1.4), new Cue(2.06, Noise.BRUSH, .1, 1.3), new Cue(2.75, Noise.BRUSH, .1, .9),
                new Cue(4.72, Noise.AHA, .28, 1.2), new Cue(4.86, Noise.PAT, .15, .8), new Cue(5.10, Noise.PAT, .15, .8), new Cue(5.60, Noise.PAT, .1, 1.1));
        seated(LIB_CLEVER, new Cue(.26, Noise.PAT, .1, .9), new Cue(2.30, Noise.BRUSH, .1, .9), new Cue(4.72, Noise.AHA, .28, 1.2), new Cue(4.90, Noise.PAT, .12, .8),
                new Cue(5.25, Noise.PAT, .12, .8), new Cue(5.60, Noise.PAT, .1, 1.1));
        standing(LIB_DULL, new Cue(1.30, Noise.GASP, .15, 1.1), new Cue(2.75, Noise.SNORE, .4, .9), new Cue(3.60, Noise.GASP, .22, 1.15), new Cue(3.70, Noise.PAT, .12, 1),
                new Cue(3.86, Noise.PAT, .12, 1.1), new Cue(4.00, Noise.SHUT, .45, .95), new Cue(4.65, Noise.PAGE, .15, 1), new Cue(6.40, Noise.GASP, .1, 1.1));
        // on a chair the book is never shut: it sinks on to the table
        seated(LIB_DULL, new Cue(.16, Noise.SIGH, .16, .8), new Cue(1.34, Noise.GASP, .15, 1.1), new Cue(3.14, Noise.PAT, .2, .8), new Cue(3.20, Noise.SNORE, .4, .9),
                new Cue(3.65, Noise.GASP, .22, 1.15), new Cue(4.24, Noise.PAT, .15, 1), new Cue(6.38, Noise.GASP, .1, 1.1));

        // ---- the end, and two together
        standing(LIB_DONE, new Cue(1.85, Noise.SHUT, .35, 1), new Cue(2.65, Noise.SIGH, .16, .85), new Cue(3.67, Noise.PAT, .12, 1.1));
        seated(LIB_DONE, new Cue(1.85, Noise.SHUT, .35, 1), new Cue(3.10, Noise.SIGH, .16, .85), new Cue(3.35, Noise.PAT, .12, 1.1), new Cue(3.68, Noise.PAT, .12, 1.2));
        for (VillagerAnimationState show : List.of(LIB_SHOW_L, LIB_SHOW_R))
            both(show, new Cue(.90, Noise.PAT, .12, 1.1), new Cue(1.15, Noise.PAT, .12, 1.2), new Cue(2.00, Noise.PAT, .1, 1.3), new Cue(2.20, Noise.PAT, .1, 1.4),
                    new Cue(3.20, Noise.GIGGLE, .1, 1.4), new Cue(3.42, Noise.LAUGH, .25, 1.15), new Cue(4.50, Noise.PAGE, .15, 1), new Cue(4.68, Noise.GIGGLE, .1, 1.5));
        for (VillagerAnimationState lean : List.of(LIB_LEAN_L, LIB_LEAN_R))
            both(lean, new Cue(.96, Noise.HMM, .18, 1.2), new Cue(2.80, Noise.GIGGLE, .12, 1.5), new Cue(3.10, Noise.LAUGH, .25, 1.3), new Cue(3.70, Noise.PAT, .12, 1),
                    new Cue(4.05, Noise.PAT, .12, 1), new Cue(4.34, Noise.SNIFF, .25, 1), new Cue(4.86, Noise.GIGGLE, .1, 1.6));
        for (VillagerAnimationState shh : List.of(LIB_SHH_L, LIB_SHH_R)) {
            standing(shh, new Cue(1.05, Noise.PAT, .12, .8), new Cue(1.05, Noise.SHH, .12, 1.9));
            seated(shh, new Cue(1.05, Noise.SHH, .12, 1.9));
        }
    }

    /** Ticks into the funny move, its blend not counted, when it bursts out. */
    public static final int LAUGH_AT = 35;

    /**
     * Ticks into {@code move}, its blend not counted, when it is so loud that a neighbour may say "shh!" ({@link LibraryActivity}):
     * the laugh, the yelp over a scary book, the blow on the book in an adventure, the book clapped shut on waking up
     * (standing only). Below any clip tick for a move that disturbs nobody.
     */
    public static int loudAt(VillagerAnimationState move, boolean seated) {
        return switch (move) {
            case LIB_FUNNY -> LAUGH_AT;
            case LIB_SCARY -> 68;
            case LIB_ADVENTURE -> 47;
            case LIB_DULL -> seated ? Integer.MIN_VALUE : 80;
            default -> Integer.MIN_VALUE;
        };
    }

    /** How loud {@code cue} is for an ear {@code far} blocks away: less and less up to its own reach, not to Minecraft's 16. */
    public static double heard(Cue cue, double far) {
        return cue.volume() * Math.max(0, 1 - far / cue.noise().reach);
    }

    /** One player's ear in a room full of readers: when there is much to hear already, the small sounds are left out. */
    public static final class Ear {
        /** How much is heard at once, how much of it is left a tick later, and from which loudness on a sound always comes. */
        private static final double MOST = 0.8, LEFT = 0.95, ALWAYS = 0.25;
        private double now;
        private long at;

        /** Whether a sound that arrives this loud ({@link #heard}) is played on {@code tick}. */
        public boolean takes(long tick, double loudness) {
            now = tick < at ? 0 : now * Math.pow(LEFT, tick - at);
            at = tick;
            if (loudness <= 0.005 || loudness < ALWAYS && now + loudness > MOST) return false;
            now += loudness;
            return true;
        }
    }

    private LibraryCues() {}

    private static void both(VillagerAnimationState move, Cue... cues) {
        standing(move, cues);
        seated(move, cues);
    }

    private static void standing(VillagerAnimationState move, Cue... cues) { STANDING.put(move, inOrder(cues)); }
    private static void seated(VillagerAnimationState move, Cue... cues) { SEATED.put(move, inOrder(cues)); }

    private static List<Cue> inOrder(Cue... cues) {
        return Arrays.stream(cues).sorted((a, b) -> Double.compare(a.at(), b.at())).toList();
    }

    /** The sounds of a move in order; none for one that is not a reader's. */
    public static List<Cue> of(VillagerAnimationState move, boolean seated) {
        return (seated ? SEATED : STANDING).getOrDefault(LibraryMoves.shown(move), List.of());
    }

    /** A hair more, so that rounding never puts a cue on neither side of a tick. */
    private static final double HAIR = 0.0137;

    /**
     * Every sound of a move that starts after clip tick {@code before} and not after {@code now}, a loop's round by round. Both
     * count from the end of the blend in; {@code before} is negative for a clip that has just begun.
     */
    public static void between(VillagerAnimationState move, boolean seated, double before, double now, Consumer<Cue> heard) {
        before += HAIR;
        now += HAIR;
        if (now < 0) return;
        int length = LibraryMoves.ticks(move, seated);
        boolean loop = LibraryMoves.shown(move).isLibraryLoop();
        int first = loop ? (int) Math.max(0, Math.floor(before / length)) : 0, last = loop ? (int) Math.floor(now / length) : 0;
        for (int round = first; round <= last; round++) {
            for (Cue cue : of(move, seated)) {
                double at = cue.at() * 20 + round * length;
                if (at > before && at <= now) heard.accept(cue);
            }
        }
    }
}
