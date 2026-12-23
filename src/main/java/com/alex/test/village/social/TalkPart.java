package com.alex.test.village.social;

import com.alex.test.village.social.TalkMoves.Kind;
import com.alex.test.village.social.TalkMoves.Move;

import javax.annotation.Nullable;

/**
 * One villager's part in a talk: which move begins when. He makes a move with each line of his own, reacts a moment into
 * the other's, and listens in between. A move is never cut off: whoever drives the talk says how long he has
 * ({@code freeUntil}: his next own line, or the end of the talk), and a move that would not be over by then becomes a
 * short one of the same mood, or he just goes on listening.
 *
 * <p>Runs in world time. The clips do, while a talk's own clock can stand still or, for a sad villager, run slower.
 * No Minecraft in here (plain JUnit tests).
 */
public final class TalkPart {

    /** This far into the other's line he reacts, if his own move is over. */
    public static final int REACT_AFTER_TICKS = 20;
    /** A line of his own may wait this long for the move before it. */
    static final int LATE_TICKS = 12;
    /** The end of a reaction may be blended over by his next move: the body is all but back at rest there. */
    public static final int REACTION_TAIL_TICKS = 6;
    /** His own move is over this shortly before he would react: he does so at once, not after a blink of listening. */
    static final int SOON_TICKS = 10;

    private Move loop;
    private float pace = 1f;
    private boolean thing, close, mixed;
    /** Nothing before this: the two are still turning to each other. */
    private long readyAt;

    @Nullable private Move playing;
    private long startedAt, endsAt, listensAt = Long.MIN_VALUE;
    /** When his last own line began. */
    private long lineAt = Long.MIN_VALUE;
    @Nullable private Move next;
    private long nextAt;
    @Nullable private Move reaction;
    private long reactAt, reactBefore;
    @Nullable private Move lastSaid, lastReaction;

    public TalkPart(Move loop) { this.loop = loop; }

    /** How he listens, and how fast his moves are from the next one on. */
    public void manner(Move loop, float pace) {
        this.loop = loop;
        this.pace = pace;
    }

    /** Whether he holds up a thing for the other to see: then only moves that suit it, and he listens with his hands down. */
    public void thing(boolean held) { thing = held; }

    /** Whether the two are too near to each other for the big moves: then only small ones. */
    public void close(boolean near) { close = near; }

    /** Whether one of the two sits and the other stands: too near to each other, then fewer moves still. */
    public void mixed(boolean oneSits) { mixed = oneSits; }

    /** What he makes of {@code move} as he stands there now; null: none, he goes on listening. */
    @Nullable
    private Move fit(Move move) {
        Move suits = thing ? TalkMoves.withThing(move) : move;
        if (!close) return suits;
        suits = TalkMoves.whenClose(suits);
        if (!mixed || suits == null) return suits;
        Move clear = TalkMoves.whenMixed(suits);
        return thing && clear != suits ? null : clear;      // the moves put in for others are for empty hands
    }

    /**
     * When the next move of somebody can begin, or when the one he has just begun did: the one who listens reacts to that,
     * not to the bubble, which may come while the speaker is still at his move before.
     *
     * @param playing what he is doing, from {@code startedAt} to {@code endsAt}; null or listening: nothing
     * @param lineAt  when his last own line began, by his side of the talk, which may be a tick or two ahead: a move begun
     *                since then goes with that line, one begun before it is still the move of an earlier one
     */
    public static long nextMoveAt(@Nullable Move playing, long startedAt, long endsAt, long lineAt, long now) {
        if (playing == null || playing.kind() == Kind.LISTEN) return now;
        if (lineAt >= now - 2 && startedAt >= lineAt) return startedAt;
        return Math.max(now, playing.kind() == Kind.SPEAK ? endsAt : endsAt - REACTION_TAIL_TICKS);
    }

    /** The same for this one. */
    public long nextMoveAt(long now) { return nextMoveAt(playing, startedAt, endsAt, lineAt, now); }

    public void readyAt(long tick) { readyAt = tick; }

    /**
     * Until when the side {@code initiator} has time for what it does in line {@code index}: its next line, or the end of the
     * talk ({@code end}). Two lines of his own running (a hello, then what he came for) are one stretch: the first move plays
     * whole into the second line, whose move follows on, so there his line after that counts.
     *
     * @return in the same ticks as {@code script}'s
     */
    public static int freeUntil(ConversationScript script, int index, boolean initiator, int end) {
        int from = index + 1;
        if (script.line(index).initiator() == initiator && from < script.size() && script.line(from).initiator() == initiator) from++;
        for (int i = from; i < script.size(); i++)
            if (script.line(i).initiator() == initiator) return Math.min(script.startTick(i), (int) untilEnd(end));
        return (int) untilEnd(end);
    }

    /** The same for a talk that ends at {@code end}: no line of his own waits there for a late move, the end just cuts it. */
    public static long untilEnd(long end) { return end - LATE_TICKS + REACTION_TAIL_TICKS; }

    /** His own line begins: {@code move} goes with it. */
    public void speak(Move move, long now, long freeUntil) {
        reaction = null;
        lineAt = now;
        long start = Math.max(Math.max(now, readyAt), busyUntil());
        Move chosen = fit(move);
        if (chosen != null && chosen == lastSaid) {
            chosen = fit(TalkMoves.neighbour(chosen));
            if (chosen == lastSaid) chosen = null;
        }
        if (chosen == null || start + chosen.lasts(pace) > freeUntil + LATE_TICKS) {
            chosen = fit(TalkMoves.shortForm(move));
            if (chosen != null && chosen == lastReaction) chosen = fit(TalkMoves.neighbour(chosen));
            // A short form is a reaction: its end may be blended over too.
            if (chosen == null || chosen == lastReaction || start + chosen.lasts(pace) > freeUntil + LATE_TICKS + REACTION_TAIL_TICKS) chosen = null;
        }
        next = chosen;
        nextAt = start;
    }

    /**
     * The other's line begins: {@code move} is what he does about it, after what he still has to say himself.
     *
     * @param speaksAt when the other one's move with that line begins ({@link #nextMoveAt})
     */
    public void listen(Move move, long now, long freeUntil, long speaksAt) {
        reaction = move;
        reactAt = Math.max(Math.max(now, readyAt), speaksAt) + REACT_AFTER_TICKS;
        reactBefore = freeUntil + LATE_TICKS + REACTION_TAIL_TICKS;
    }

    /**
     * One tick of the talk.
     *
     * @param showing false: his last move is no longer on him, something else took over
     * @return the move to start now, or null to leave him as he is
     */
    @Nullable
    public Move tick(long now, boolean showing) {
        boolean spoke = playing != null && playing.kind() == Kind.SPEAK;
        if (playing != null && playing.kind() != Kind.LISTEN && now >= endsAt) playing = null;
        if (playing != null && !showing && now > startedAt) {
            playing = null;
            // Whatever put him to standing may do so every tick: his listening must not start over and over.
            listensAt = now + SOON_TICKS;
        }
        if (now < readyAt) return null;
        if (next != null && now >= nextAt) {
            Move move = next;
            next = null;
            return start(move, now);
        }
        if (reaction != null && now >= (spoke ? reactAt - SOON_TICKS : reactAt) && next == null && (playing == null || playing.kind() == Kind.LISTEN)) {
            Move move = fit(reaction);
            reaction = null;
            if (move != null && (move == lastReaction || now + move.lasts(pace) > reactBefore)) move = fit(Move.REACT_NOD);
            if (move != null && move != lastReaction && now + move.lasts(pace) <= reactBefore) return start(move, now);
        }
        Move loop = fit(this.loop);
        if (playing == null ? now < listensAt : playing.kind() != Kind.LISTEN || playing == loop) return null;
        return start(loop, now);
    }

    /** Nothing more to do: nobody sees it, or the talk is broken off. What was said still counts for what comes next. */
    public void clear() {
        playing = next = reaction = null;
    }

    /** A move the two make together begins, whatever he was doing; both at the clip's own pace, or their hands would miss. */
    public void together(Move move, long now) {
        next = reaction = null;
        start(move, now);
        endsAt = now + move.lasts(1f);
    }

    /** He makes a move of his own, or is about to; listening is none. */
    public boolean acts() {
        return next != null || playing != null && playing.kind() != Kind.LISTEN;
    }

    private long busyUntil() {
        if (playing == null || playing.kind() == Kind.LISTEN) return Long.MIN_VALUE;
        return playing.kind() == Kind.SPEAK ? endsAt : endsAt - REACTION_TAIL_TICKS;
    }

    private Move start(Move move, long now) {
        playing = move;
        startedAt = now;
        endsAt = now + move.lasts(pace);
        if (move.kind() == Kind.SPEAK) lastSaid = move;
        else if (move.kind() == Kind.REACT) lastReaction = move;
        return move;
    }
}
