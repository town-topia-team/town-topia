package com.alex.test.ui.screen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiPredicate;

/**
 * Which of a page's lines about what a player did ({@code ticks PLAYER kind name...}) are told: at most two, the strongest
 * ones, and no two of a kind (docs/features/village-life/2026-12-28-honest-diary.plan.md round 3). Plain Java. Entries are
 * the page's, in order of time.
 */
final class DiaryPlayerLines {

    static final int MOST = 2;
    /** A trouble that ends with the gift is written within this many ticks of it. */
    private static final int SAME_MOMENT = 100;

    private DiaryPlayerLines() {}

    /** The indexes of the lines to tell. {@code mends}: whether a thing (its id) is what a trouble (its reason) asked for. */
    static Set<Integer> shown(List<String> entries, BiPredicate<String, String> mends) {
        // The best line of each kind; of two jobs or two names on one day only the last one is still true.
        Map<String, Integer> best = new HashMap<>();
        Map<Integer, Integer> ranks = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            String[] part = entries.get(i).split("\t");
            if (part.length < 4 || !part[1].equals("PLAYER")) continue;
            int rank = rank(part, needed(entries, i, mends));
            if (rank < 0) continue;
            ranks.put(i, rank);
            Integer before = best.get(part[2]);
            boolean last = part[2].equals("HIRED") || part[2].equals("NAMED");
            if (before == null || last || rank < ranks.get(before)) best.put(part[2], i);
        }
        Set<Integer> shown = new TreeSet<>();
        best.values().stream().sorted((a, b) -> ranks.get(a).equals(ranks.get(b)) ? a - b : ranks.get(a) - ranks.get(b))
                .limit(MOST).forEach(shown::add);
        return shown;
    }

    /** Whether the line at {@code index} brought what the villager had asked for earlier on this page. */
    static boolean needed(List<String> entries, int index, BiPredicate<String, String> mends) {
        String[] gift = entries.get(index).split("\t");
        if (gift.length < 3) return false;
        boolean bed = gift[2].equals("BED"), thing = gift[2].equals("GIFT") && gift.length > 4;
        if (!bed && !thing) return false;
        for (int i = 0; i < index; i++) {
            String[] part = entries.get(i).split("\t");
            if (part.length < 3 || !part[1].equals("WHY")) continue;
            if ((bed ? part[2].equals("NO_BED") : mends.test(part[2], gift[4])) && !overBefore(entries, i, index, part[2])) return true;
        }
        return false;
    }

    /** Whether the trouble at {@code from} was over well before the gift: by this gift itself it is over at about the same time. */
    private static boolean overBefore(List<String> entries, int from, int gift, String reason) {
        for (int i = from + 1; i < gift; i++) {
            String[] part = entries.get(i).split("\t");
            if (part.length > 2 && part[1].equals("SORTED") && part[2].equals(reason)
                    && ticks(entries.get(gift)) - ticks(entries.get(i)) > SAME_MOMENT) return true;
        }
        return false;
    }

    private static long ticks(String entry) {
        try {
            return Long.parseLong(entry.substring(0, entry.indexOf('\t')));
        } catch (NumberFormatException | IndexOutOfBoundsException broken) {
            return 0L;
        }
    }

    /** The smaller the stronger; -1 for a line this version does not know, or one that is cut short. */
    private static int rank(String[] part, boolean needed) {
        boolean more = part.length > 4;
        return switch (part[2]) {
            case "FREED" -> 0;
            case "HIT" -> 1;
            case "GIFT" -> !more ? -1 : needed ? 2 : part.length > 5 && part[5].equals("FOOD") ? 10 : 6;
            case "BED" -> !more ? -1 : needed ? 2 : 5;
            case "HIRED" -> more ? 3 : -1;
            case "NAMED" -> part.length > 5 ? 4 : -1;
            case "BACK" -> more ? 7 : -1;
            case "KNOWN" -> 8;
            case "BLOCKS" -> more ? 9 : -1;
            case "RINSED" -> 9;
            default -> -1;
        };
    }
}
