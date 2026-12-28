package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.List;

/**
 * Hours that never happened. A world closed without saving (a crash, the game killed) opens again at its last save, but
 * a diary book is a file of its own and still holds the hours after that save. Played again, they stood in the book
 * twice, and the day's haul and meals counted double.
 *
 * <p>So the villager carries a bookmark, saved with it: the last {@link #MARK_LINES} lines it wrote (as hashes). When
 * its world is opened, {@link DiaryBook} cuts the book back to the bookmark ({@link #livedLines}). Books from before the
 * bookmark (2026-12-22) are left as they are; their days played twice are only skipped when a page is read
 * ({@link #lived}). Plain Java, no Minecraft classes.
 */
final class DiaryRewind {

    /** The line a book gets when its villager has no bookmark yet; the lines before it may hold hours played twice. Never shown. */
    static final String KIND = "BOOK";
    /** Lines the bookmark remembers: enough that the same ones never come twice. */
    static final int MARK_LINES = 6;

    private DiaryRewind() {}

    /** The bookmark once {@code line} is written too. */
    static int[] markAfter(int[] mark, String line) {
        int kept = Math.min(mark.length, MARK_LINES - 1);
        int[] next = new int[kept + 1];
        System.arraycopy(mark, mark.length - kept, next, 0, kept);
        next[kept] = line.hashCode();
        return next;
    }

    /** Whether the bookmark is at line {@code end} (exclusive). */
    static boolean marks(List<String> lines, int end, int[] mark) {
        if (mark.length == 0 || end < mark.length) return false;
        for (int i = 0; i < mark.length; i++) {
            if (lines.get(end - mark.length + i).hashCode() != mark[i]) return false;
        }
        return true;
    }

    /**
     * How many of the book's lines the villager lived through. All of them when the bookmark is at the end or nowhere, or
     * when nothing after it is later than {@code opened} (the time when the world was opened): then the world did not go
     * back, the villager is only an older copy of itself (brought back from a backup), and its days since are kept.
     */
    static int livedLines(List<String> lines, int[] mark, long opened) {
        boolean later = false;
        for (int end = lines.size(); end >= mark.length && mark.length > 0; end--) {
            if (marks(lines, end, mark)) return later ? end : lines.size();
            later |= timeOf(lines.get(end - 1)) > opened;
        }
        return lines.size();
    }

    /**
     * The book without the hours played twice before the villager had a bookmark. Most kinds of line are written the moment
     * they happen, so in the book their time only runs forward; where it goes back, an older save was opened, and what
     * was written for later than that is left out. Lines after the last {@link #KIND} line are never touched.
     */
    static List<String> lived(List<String> lines) {
        int old = lines.size() - 1;
        while (old >= 0 && !kindOf(lines.get(old)).equals(KIND)) old--;
        if (old < 0) return lines;
        List<String> lived = new ArrayList<>(lines.size());
        long latest = Long.MIN_VALUE;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (i <= old && writtenAtOnce(line)) {
                long time = timeOf(line);
                if (time < latest) lived.removeIf(earlier -> timeOf(earlier) > time);
                latest = time;
            }
            if (!kindOf(line).equals(KIND)) lived.add(line);
        }
        return lived;
    }

    /** Not the timeline's lines, dated back to when a thing began, nor the work line, dated when the last of it was done. */
    private static boolean writtenAtOnce(String line) {
        if (timeOf(line) == Long.MIN_VALUE) return false;
        return switch (kindOf(line)) {
            case KIND, "ATE", "BANK", "CHOSE", "FEEL", "TALKED", "EVENT", "FELT", "PLAN", "READ", "PLAYER", "MOMENT", "HOUSE" -> true;
            // Since 12-28 a trouble is written once it has lasted, dated back to when it began.
            case "WHY" -> !line.endsWith("\tHELD");
            case "DO" -> line.endsWith("\tDO\tSLEEP") || line.contains("\tDO\tWAKE\t");
            default -> false;
        };
    }

    /** The line's time on the village calendar ({@code DiaryBook.villageTime}), or {@code Long.MIN_VALUE} when it cannot be read. */
    static long timeOf(String line) {
        int first = line.indexOf('\t'), second = line.indexOf('\t', first + 1);
        if (first <= 0 || second < 0) return Long.MIN_VALUE;
        try {
            return Long.parseLong(line, 0, first, 10) * 24_000L + Long.parseLong(line, first + 1, second, 10);
        } catch (NumberFormatException broken) {
            return Long.MIN_VALUE;
        }
    }

    private static String kindOf(String line) {
        int first = line.indexOf('\t'), second = line.indexOf('\t', first + 1);
        if (first <= 0 || second < 0) return "";
        int third = line.indexOf('\t', second + 1);
        return line.substring(second + 1, third < 0 ? line.length() : third);
    }
}
