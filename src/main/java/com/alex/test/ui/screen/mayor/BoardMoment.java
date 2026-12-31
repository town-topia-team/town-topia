package com.alex.test.ui.screen.mayor;

import com.alex.test.village.letters.BoardPath;
import com.alex.test.village.letters.Newcomer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * A job opens on the Village Board: the line fills, the face flashes white and gets its colour, and the last one of a
 * path does the same for its banner. One after the other. Only the timing, in milliseconds; {@link BoardTree} draws it.
 * No Minecraft: unit tested.
 */
final class BoardMoment {

    static final int LINE_MS = 500;
    static final int FLASH_MS = 700;
    static final int BANNER_MS = 900;
    /** More than this at once (an operator opened everything): the others are simply open. */
    static final int MOST = 3;

    enum Sound { NONE, JOB, PATH }

    private final Deque<Newcomer> waiting = new ArrayDeque<>();
    private final List<Newcomer> seen = new ArrayList<>();
    /** Everybody this window was ever told about, so one told twice plays once. */
    private final Set<Newcomer> told = EnumSet.noneOf(Newcomer.class);
    private final Set<Newcomer> open = EnumSet.noneOf(Newcomer.class);
    @Nullable private Newcomer now;
    private long since;
    private boolean rang;
    private boolean rangPath;

    /** {@code fresh}: open, and this player has not seen it yet; {@code open}: all that are. */
    void tell(Collection<Newcomer> fresh, Collection<Newcomer> open) {
        this.open.clear();
        this.open.addAll(open);
        List<Newcomer> added = new ArrayList<>(fresh);
        added.removeIf(who -> !told.add(who));
        added.sort(Comparator.comparing((Newcomer who) -> BoardPath.of(who)).thenComparing(who -> BoardPath.of(who).people().indexOf(who)));
        for (Newcomer who : added) (waiting.size() + (now == null ? 0 : 1) < MOST ? waiting : seen).add(who);
    }

    /** Whose turn began, or never comes, since the last call: the server may forget them. Closing the window early loses nobody else. */
    List<Newcomer> takeSeen() {
        List<Newcomer> out = List.copyOf(seen);
        seen.clear();
        return out;
    }

    /** Once per picture, while the paths are looked at. Says what is to be heard. */
    Sound step(long ms) {
        if (now != null && ms - since >= length(now)) now = null;
        if (now == null) {
            now = waiting.poll();
            if (now != null) seen.add(now);
            since = ms;
            rang = false;
            rangPath = false;
            return Sound.NONE;
        }
        if (!rang && ms - since >= LINE_MS) {
            rang = true;
            return Sound.JOB;
        }
        if (!rangPath && finishes(now) && ms - since >= LINE_MS + FLASH_MS) {
            rangPath = true;
            return Sound.PATH;
        }
        return Sound.NONE;
    }

    void skip() {
        now = null;
        seen.addAll(waiting);
        waiting.clear();
    }

    private int length(Newcomer who) { return LINE_MS + FLASH_MS + (finishes(who) ? BANNER_MS : 0); }

    /** With them the path is complete, and nobody of it still waits for their own turn. */
    private boolean finishes(Newcomer who) {
        BoardPath path = BoardPath.of(who);
        return path.isComplete(open) && waiting.stream().noneMatch(path.people()::contains);
    }

    /** Still drawn as it was before the job opened. */
    boolean isClosed(Newcomer who, long ms) { return waiting.contains(who) || who == now && ms - since < LINE_MS; }

    /** How much of the line to them is filled, or -1: nothing going on there. */
    float line(Newcomer who, long ms) { return who == now && ms - since < LINE_MS ? Math.max(0F, (ms - since) / (float) LINE_MS) : -1F; }

    /** How white their face is, 1 to 0. */
    float white(Newcomer who, long ms) { return who == now ? fade(ms - since - LINE_MS, FLASH_MS) : 0F; }

    /** The banner still without its colour. */
    boolean isClosed(BoardPath path, long ms) {
        return waiting.stream().anyMatch(path.people()::contains)
                || now != null && BoardPath.of(now) == path && finishes(now) && ms - since < LINE_MS + FLASH_MS;
    }

    float white(BoardPath path, long ms) {
        return now != null && BoardPath.of(now) == path && finishes(now) ? fade(ms - since - LINE_MS - FLASH_MS, BANNER_MS) : 0F;
    }

    private static float fade(long ms, int length) { return ms < 0 || ms >= length ? 0F : 1F - ms / (float) length; }
}
