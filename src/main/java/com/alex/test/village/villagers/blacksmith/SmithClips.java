package com.alex.test.village.villagers.blacksmith;

import com.alex.test.animation.VillagerAnimationState;

import javax.annotation.Nullable;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * Which of the smith's clips (tools/smith) goes with a job, and how fast to play it so that it ends as the job does.
 * A job at the anvil takes 200 ticks for a beginner and 80 for a master, so its clips come with three, two or one set
 * of blows: the one that needs the least hurrying or stretching is played, once.
 */
public final class SmithClips {

    private static final VillagerAnimationState[] MAKE = {SMITH_MAKE_3, SMITH_MAKE_2, SMITH_MAKE_1};
    private static final VillagerAnimationState[] LIGHT = {SMITH_LIGHT_3, SMITH_LIGHT_2, SMITH_LIGHT_1};
    private static final VillagerAnimationState[] MELT = {SMITH_MELT_3, SMITH_MELT_2, SMITH_MELT_1};

    /** Hurried more than this a clip looks silly: with so little left of a job he just finishes it. */
    private static final float TOO_FAST = 1.8f;
    /** An ingot or two in a quick furnace: better taken out in a hurry than not at all. */
    private static final float TOO_FAST_TAKE_OUT = 2.1f;

    private SmithClips() {}

    /** A clip and the speed to play it at ({@code NpcEntity.startWorkAnimation}). */
    public record Play(VillagerAnimationState clip, float speed) {}

    /** Making something in {@code ticks}: netherite at the smithing table, a hot bar for a metal tool, else light work. */
    @Nullable
    public static Play making(boolean netherite, boolean metalTool, int ticks) {
        return netherite ? fit(ticks, SMITH_NETHERITE) : fit(ticks, metalTool ? MAKE : LIGHT);
    }

    /** Melting an old tool down in {@code ticks}. */
    @Nullable
    public static Play melting(int ticks) {
        return fit(ticks, MELT);
    }

    /** Fitting a book to a tool in {@code ticks}. */
    @Nullable
    public static Play book(int ticks) {
        return fit(ticks, SMITH_BOOK);
    }

    /** The one of {@code clips} that fits {@code ticks} best; null when even that would be a blur. */
    @Nullable
    static Play fit(int ticks, VillagerAnimationState... clips) {
        Play best = null;
        double least = Double.MAX_VALUE;
        for (VillagerAnimationState clip : clips) {
            float speed = length(clip) / (float) Math.max(1, ticks);
            double off = Math.abs(Math.log(speed));
            if (off >= least) continue;
            least = off;
            best = new Play(clip, speed);
        }
        return best == null || best.speed > TOO_FAST ? null : best;
    }

    /** Ticks from setting the clip to its end at normal speed, the blend in included (it is paced too). */
    static int length(VillagerAnimationState clip) {
        return WORK_BLEND_TICKS + cycleTicks(clip);
    }

    /**
     * A visit to the furnace, only ever whole clips (each has something in his hands halfway): ore in, he tends the fire,
     * and for a big load both again and again; then the ingots come out. A small load has no time for the fire, a single
     * ingot only comes out.
     *
     * @param rounds times he throws ore in and tends the fire; 0 when there is no time for the fire
     * @param feeds  whether ore goes in at all
     */
    public record Furnace(int rounds, boolean feeds, float speed) {

        /** The visit for a load that takes {@code ticks}: the one that needs the least hurrying; null when that is a blur. */
        @Nullable
        public static Furnace of(int ticks) {
            Furnace best = null;
            double least = Double.MAX_VALUE;
            for (int rounds = -1; ; rounds++) {   // -1: only the ingots
                Furnace visit = new Furnace(Math.max(0, rounds), rounds >= 0, 1f);
                float speed = visit.length() / (float) Math.max(1, ticks);
                double off = Math.abs(Math.log(speed));
                if (off >= least) break;          // longer still only gets worse
                least = off;
                best = new Furnace(visit.rounds, visit.feeds, speed);
            }
            return best.speed > (best.feeds ? TOO_FAST : TOO_FAST_TAKE_OUT) ? null : best;
        }

        /** Ticks the whole visit takes at normal speed. */
        private int length() {
            int in = SmithClips.length(SMITH_STOKE), tend = SmithClips.length(SMITH_TEND);
            return rounds * (in + tend) + (feeds && rounds == 0 ? in : 0) + SmithClips.length(SMITH_TAKE_OUT);
        }

        /** The clip that starts on this tick of the visit, or null. */
        @Nullable
        public Play startingOn(int tick) {
            float at = 0;
            for (int i = 0; i < Math.max(feeds ? 1 : 0, rounds); i++) {
                if (Math.round(at) == tick) return new Play(SMITH_STOKE, speed);
                at += SmithClips.length(SMITH_STOKE) / speed;
                if (rounds == 0) break;
                if (Math.round(at) == tick) return new Play(SMITH_TEND, speed);
                at += SmithClips.length(SMITH_TEND) / speed;
            }
            return Math.round(at) == tick ? new Play(SMITH_TAKE_OUT, speed) : null;
        }
    }
}
