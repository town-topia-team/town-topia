package com.alex.test.ui.screen;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a day's entries stand in the book (diary polish round 6): down the left page, on down the right one, then over to
 * the next leaf. An entry never comes apart, a heading always has its first entry under it, and the end of the day (what
 * it did, the haul, the last thought) stands under the last entry. Plain Java, in pixels.
 */
final class DiaryLeaves {

    /** What stays together: an entry, with the heading above it ({@code head}) when it is the first of its part of the day. */
    record Chunk(int height, boolean head) {}

    /**
     * One leaf: entries {@code from} to before {@code middle} on the left page, on to before {@code to} on the right one.
     * {@code last}: the day ends here. Its right page is free for the end of the day when no entry stands on it.
     */
    record Leaf(int from, int middle, int to, boolean last) {}

    /**
     * The height there is for entries: on the left page of the first leaf (under the title) and of the later ones (under
     * the day only), on the right page of the first leaf (under what the villager is about now) and of the later ones.
     * {@code card}: something else stands above the entries of that first right page, so they too say which part of the
     * day they are of. {@code foot}: what the end of the day takes from a right page with entries on it.
     */
    record Room(int left, int leftLater, int right, int rightLater, boolean card, int foot) {}

    /** Height of a heading; a leaf that begins in the middle of a part of the day has it once more. */
    private final int heading;
    private final int partGap, entryGap;

    DiaryLeaves(int heading, int partGap, int entryGap) {
        this.heading = heading;
        this.partGap = partGap;
        this.entryGap = entryGap;
    }

    /** At least one leaf, also for a day without entries. */
    List<Leaf> of(List<Chunk> chunks, Room room) {
        List<Leaf> leaves = new ArrayList<>();
        int from = 0, end = chunks.size();
        while (true) {
            boolean first = leaves.isEmpty();
            int middle = fill(chunks, from, room(chunks, from, first, room));
            // An entry taller than the page: alone on it, or it would never be seen.
            if (middle == from && from < end) middle++;
            if (middle >= end) {
                leaves.add(new Leaf(from, middle, middle, true));
                return leaves;
            }
            int right = !first ? room.rightLater() : room.right() - (room.card() && repeatsHeading(chunks, middle) ? heading : 0);
            if (fill(chunks, middle, right - room.foot()) >= end) {
                leaves.add(new Leaf(from, middle, end, true));
                return leaves;
            }
            int to = fill(chunks, middle, right);
            // Room for the entries, but not for the end of the day under them: that stands on a leaf with the day's last part.
            if (to >= end) to = lastPart(chunks, middle);
            leaves.add(new Leaf(from, middle, to, false));
            from = to;
        }
    }

    private int room(List<Chunk> chunks, int from, boolean first, Room room) {
        if (first) return room.left();
        return room.leftLater() - (repeatsHeading(chunks, from) ? heading : 0);
    }

    /** Entries that begin a leaf, or stand under a card, in the middle of a part of the day: it says again which one. */
    static boolean repeatsHeading(List<Chunk> chunks, int from) {
        return from > 0 && from < chunks.size() && !chunks.get(from).head();
    }

    /** The first entry that has no room any more in {@code height}, from {@code from} on. */
    private int fill(List<Chunk> chunks, int from, int height) {
        int used = 0, at = from;
        while (at < chunks.size()) {
            used += (at == from ? 0 : gap(chunks.get(at))) + chunks.get(at).height();
            if (used > height) break;
            at++;
        }
        return at;
    }

    int gap(Chunk chunk) {
        return chunk.head() ? partGap : entryGap;
    }

    /** Where the day's last part begins, after {@code middle}; its last entry when it has only the one part. */
    private static int lastPart(List<Chunk> chunks, int middle) {
        for (int at = chunks.size() - 1; at > middle; at--) if (chunks.get(at).head()) return at;
        return chunks.size() - 1;
    }
}
