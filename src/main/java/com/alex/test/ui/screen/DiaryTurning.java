package com.alex.test.ui.screen;

import java.util.HashSet;
import java.util.Set;

/**
 * Which day of the diary the player wants to see, and what has to be asked of the server for it (diary polish round 5,
 * docs/features/village-life/2026-12-28-diary-polish-review.plan.md). Quick clicks add up here at once; the page itself
 * follows when it is there, so an answer for a day the player has already left changes nothing on the screen.
 * Plain Java: days are page numbers, times are milliseconds.
 */
final class DiaryTurning {

    /** Nothing to ask for now. */
    static final long NOTHING = Long.MIN_VALUE;
    /** "Today, whichever day that is": what is asked first, before the book's days are known. */
    static final long NEWEST = -1L;
    /** Today's page is asked for again this long after it last came: the villager goes on writing. */
    static final long RENEW = 5_000L;
    /** A page that has not come by then is asked for once more. */
    static final long AGAIN = 5_000L;
    /** However often the player asks for a fresh page, it is not sent for more often than this. */
    private static final long LEAST = 1_000L;

    private long today = NEWEST, first = NEWEST, wanted = NEWEST;
    private boolean hasCover, cover;
    private long asked = NOTHING, askedAt, freshAt;
    /** Days whose page is here. */
    private final Set<Long> read = new HashSet<>();

    /** The first page has come: the book can be turned. */
    boolean isOpen() { return today != NEWEST; }
    long today() { return today; }
    long first() { return first; }
    /** The day the player wants; while the inside of the cover is open, the day behind it. */
    long wanted() { return wanted; }
    boolean atCover() { return cover; }
    boolean canGoBack() { return isOpen() && !cover && (wanted > first || hasCover); }
    boolean canGoOn() { return isOpen() && (cover || wanted < today); }
    /** The next page back is the inside of the cover. */
    boolean coverIsNext() { return hasCover && !cover && wanted <= first; }

    /** What the cover says has come. */
    void hasCover(boolean here) {
        hasCover = here;
        if (!here) cover = false;
    }

    /**
     * A page has come. True when the villager has begun a new page since the last one: every page kept so far may be out
     * of date then (the old "today" was not finished). Who was reading today's page goes along to the new one.
     */
    boolean answered(long day, long newToday, long newFirst, long now) {
        boolean newPage = isOpen() && newToday != today;
        boolean readsToday = wanted == today;
        if (newPage) read.clear();
        today = newToday;
        first = Math.min(newFirst, newToday);
        wanted = readsToday ? today : clamp(wanted);
        read.add(day);
        if (day == today) freshAt = now;
        if (asked == day || asked == NEWEST) asked = NOTHING;
        return newPage;
    }

    /** The day to ask the server for now, or {@link #NOTHING}. Counts as asked. */
    long toAsk(long now) {
        boolean missing = !isOpen() || !cover && !read.contains(wanted);
        boolean old = isOpen() && !cover && wanted == today && now - freshAt >= RENEW;
        if (!missing && !old) return NOTHING;
        if (asked == wanted && now - askedAt < AGAIN) return NOTHING;
        asked = wanted;
        askedAt = now;
        return asked;
    }

    /** The player came back to today's page: it is asked for again at the next look. */
    void freshen(long now) {
        if (now - askedAt >= LEAST) freshAt = now - RENEW;
    }

    /** Turns this many pages (back: below 0). One page before the first is the inside of the cover. False: nothing there. */
    boolean turn(int pages) {
        if (!isOpen() || pages == 0) return false;
        if (cover) {
            if (pages < 0) return false;
            cover = false;
            wanted = clamp(first + pages - 1);
            return true;
        }
        long to = wanted + pages;
        if (to < first && hasCover) {
            wanted = first;
            cover = true;
            return true;
        }
        return go(to);
    }

    /** Opens this day, from wherever the book is open. False: it was open already. */
    boolean open(long day) {
        if (!isOpen()) return false;
        if (!cover) return go(day);
        cover = false;
        wanted = clamp(day);
        return true;
    }

    /** To the inside of the cover, or from it back to the day that was open. False: no cover, or nothing changed. */
    boolean cover(boolean open) {
        if (!hasCover || cover == open) return false;
        cover = open;
        return true;
    }

    private boolean go(long day) {
        long to = clamp(day);
        if (to == wanted) return false;
        wanted = to;
        return true;
    }

    private long clamp(long day) {
        return Math.max(first, Math.min(today, day));
    }
}
