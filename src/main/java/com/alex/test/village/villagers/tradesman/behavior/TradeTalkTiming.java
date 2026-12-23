package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.MerchantTalk;

import java.util.ArrayList;
import java.util.List;

/**
 * The pauses of a sales talk whose moves are longer than its lines. A line stays as long as it always was; the
 * pause after it grows until its move is over, so the next line never cuts it. No Minecraft classes, so the JUnit
 * tests can reach it.
 */
public final class TradeTalkTiming {

    /** Ticks a figure takes from the pose it stands in to a clip's first frame. The clip only runs after them. */
    public static final int JOIN = MerchantTalk.JOIN_TICKS;

    /** Ticks to spare a talk is begun with at least: the two may be pushed apart, a player may stop one of them. */
    private static final int SPARE = 100;

    private TradeTalkTiming() {}

    /** Ticks a line's move needs from the line's start: the longer of the two clips; 0 when both only listen. */
    public static int wants(int sellerClip, int merchantClip) {
        int clip = Math.max(sellerClip, merchantClip);
        return clip == 0 ? 0 : clip + JOIN;
    }

    /** Ticks a move still needs once its line is over. */
    public static int rest(int lineTicks, int wants) {
        return Math.max(0, wants - lineTicks);
    }

    /**
     * The pause before each line, and one more after the last so that its move ends too.
     *
     * @param wants what each line's move needs ({@link #wants})
     * @param asked the pause each line would have had anyway; the longer of the two holds
     */
    public static List<Integer> pauses(int lineTicks, List<Integer> wants, List<Integer> asked) {
        List<Integer> pauses = new ArrayList<>();
        int rest = 0;
        for (int i = 0; i < wants.size(); i++) {
            pauses.add(Math.max(asked.get(i), rest));
            rest = rest(lineTicks, wants.get(i));
        }
        pauses.add(rest);
        return pauses;
    }

    /**
     * Ticks a merchant still has for a talk: until he leaves or, if that is sooner, goes to his camp for the evening.
     *
     * @param untilLeave ticks to his leave time
     * @param clock      the time of day; from {@code evening} on he has none left
     */
    public static long left(long untilLeave, long clock, long evening) {
        return Math.max(0, Math.min(untilLeave, evening - clock));
    }

    /** Whether a talk of so many ticks is over, with some to spare, before the merchant has to go. */
    public static boolean fits(int total, long left) {
        return total + SPARE <= left;
    }

    /** Ticks of the whole talk, from what {@link #pauses} gave. */
    public static int total(int lineTicks, List<Integer> pauses) {
        int total = (pauses.size() - 1) * lineTicks;
        for (int pause : pauses) total += pause;
        return total;
    }
}
