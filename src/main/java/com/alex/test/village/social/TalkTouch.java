package com.alex.test.village.social;

import com.alex.test.village.social.TalkMoves.Move;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The moments two who talk touch: which lines of a talk get one, and which. Worked out once for the whole talk, when it is
 * made; {@code brain/TalkTouches} brings the two together and plays it, if there is room.
 *
 * <p>No Minecraft in here (plain JUnit tests).
 */
public enum TalkTouch {
    SHAKE(Move.PAIR_SHAKE, Move.PAIR_SHAKE),
    FIVE(Move.PAIR_FIVE, Move.PAIR_FIVE),
    /** The first side comforts the other. */
    PAT(Move.PAIR_PAT, Move.PAIR_PATTED),
    HUG(Move.PAIR_HUG, Move.PAIR_HUG);

    /** The clips are made for two who stand this far apart, middle to middle. */
    public static final double APART = 1.0;
    /** The most time for stepping up to each other: before the line, or into the first line of a talk. */
    public static final int STEP_TICKS = 14;
    /** The most in one talk, and never the same one twice. */
    public static final int MOST = 2;
    /** From one to the next at least this many lines: what is said between them wants its own moves. */
    static final int LINES_BETWEEN = 3;

    private final Move doer, other;

    TalkTouch(Move doer, Move other) {
        this.doer = doer;
        this.other = other;
    }

    /** The move of the one whose line it is ({@code doer}), or of the other one. */
    public Move move(boolean doer) { return doer ? this.doer : other; }

    /** From the word go until both clips are over. */
    public int lasts() { return Math.max(doer.lasts(1f), other.lasts(1f)); }

    /** What stands out from a head, for these moves bring the heads together. */
    public enum Hat {
        /** None, or one that stays clear of the other one but for a pixel or two in a pat (up to four outside the Modern set). */
        PLAIN,
        /** One that goes further into the other one's head in a pat. */
        WIDE,
        /** Eight: through an arm in a high five and a head in a pat or a hug too. */
        WIDEST;

        /** Which of {@code can} its wearer makes, and whoever stands before him. A handshake is clear of every hat. */
        public Set<TalkTouch> leaves(Set<TalkTouch> can) {
            return can.stream().filter(touch -> switch (this) {
                case PLAIN -> true;
                case WIDE -> touch != PAT;
                case WIDEST -> touch == SHAKE;
            }).collect(Collectors.toCollection(() -> EnumSet.noneOf(TalkTouch.class)));
        }
    }

    /** How well the two know each other. */
    public enum Bond {
        OTHERS,
        /** They talk with each other more than with nearly anybody else. */
        FRIENDS,
        /** They live together. */
        HOUSEMATES
    }

    /**
     * What a talk is.
     *
     * @param firstToday the two have not talked yet today
     * @param visit      a guest and his host
     * @param can        the touches that may be: not every clip may be there, and the Mayor only shakes hands
     */
    public record Meeting(Bond bond, boolean firstToday, boolean visit, Set<TalkTouch> can) {}

    /**
     * One touch of a talk.
     *
     * @param line   it takes the place of what the two do in this line
     * @param covers ... and in the lines up to this one (the answer in a first line)
     */
    public record Planned(TalkTouch touch, int line, int covers) {}

    /**
     * The touches of a talk of {@code duration} ticks, in order. The same for both sides: it hangs on nothing but these, and
     * not on whose number ({@code idA}, {@code idB}) comes first. {@code salt}: when the talk began.
     */
    public static List<Planned> plan(ConversationScript script, int duration, Meeting meeting, long idA, long idB, long salt) {
        long seed = (idA ^ idB) * 31 + salt;
        for (ConversationScript.Line line : script.lines()) seed = seed * 31 + line.icon().ordinal();
        // Well stirred: Random gives nearly the same first numbers for seeds close together, and talks begin at close times.
        seed = (seed ^ seed >>> 30) * 0xbf58476d1ce4e5b9L;
        seed = (seed ^ seed >>> 27) * 0x94d049bb133111ebL;
        Random random = new Random(seed ^ seed >>> 31);
        List<Planned> plan = new ArrayList<>(MOST);
        for (int line = 0; line < script.size() && plan.size() < MOST; line++) {
            TalkTouch touch = pick(script, line, meeting, plan, random);
            if (touch == null || !meeting.can.contains(touch) || uses(plan, touch)) continue;
            if (!plan.isEmpty() && line - plan.get(plan.size() - 1).covers < LINES_BETWEEN) continue;
            // The answer to a hello is in it; so is the answer to a housemate's first word, there is no time for a move of its own.
            boolean answered = line == 0 && script.size() > 1 && (isHello(script, 1) || meeting.bond == Bond.HOUSEMATES);
            Planned planned = new Planned(touch, line, answered ? 1 : line);
            if (fits(script, planned, duration)) plan.add(planned);
        }
        return List.copyOf(plan);
    }

    private static TalkTouch pick(ConversationScript script, int line, Meeting meeting, List<Planned> before, Random random) {
        ThoughtIcon icon = script.line(line).icon();
        if (line == 0) {
            if (meeting.bond == Bond.HOUSEMATES)
                // They never say hello: now and then a hug as they first talk that day, if it does not begin with trouble.
                return meeting.firstToday && !icon.isNegative() && random.nextInt(4) == 0 ? HUG : null;
            if (!isHello(script, 0) || !meeting.visit && !meeting.firstToday || random.nextInt(3) != 0) return null;
            return meeting.bond == Bond.FRIENDS && meeting.can.contains(HUG) && random.nextBoolean() ? HUG : SHAKE;
        }
        ConversationScript.Line last = script.line(line - 1);
        if (last.initiator() == script.line(line).initiator()) return null;
        if (isSad(last.icon()) && isKind(icon)) return random.nextBoolean() ? PAT : null;
        if (last.icon() == ThoughtIcon.EMOTE_CELEBRATION && (icon == ThoughtIcon.EMOTE_CELEBRATION || icon == ThoughtIcon.EMOTE_LAUGHTER)
                && random.nextBoolean()) return FIVE;
        if (meeting.visit && line == script.size() - 1 && !icon.isNegative() && random.nextInt(3) == 0) {
            TalkTouch goodbye = meeting.bond == Bond.OTHERS && random.nextInt(3) != 0 ? SHAKE : HUG;
            return meeting.can.contains(goodbye) && !uses(before, goodbye) ? goodbye : goodbye == HUG ? SHAKE : HUG;
        }
        return null;
    }

    private static boolean uses(List<Planned> plan, TalkTouch touch) {
        for (Planned planned : plan) if (planned.touch == touch) return true;
        return false;
    }

    private static boolean isHello(ConversationScript script, int line) {
        return line < script.size() && script.line(line).icon() == ThoughtIcon.EMOTE_GREETING;
    }

    private static boolean isSad(ThoughtIcon icon) {
        return icon == ThoughtIcon.STATUS_SAD || icon == ThoughtIcon.STATUS_LONELY || icon == ThoughtIcon.EMOTE_HEARTBREAK;
    }

    private static boolean isKind(ThoughtIcon icon) {
        return icon == ThoughtIcon.EMOTE_APOLOGY || icon == ThoughtIcon.EMOTE_LOVE || icon == ThoughtIcon.EMOTE_IDEA;
    }

    /** The latest tick of the talk {@code planned} begins at: with its line, or once the two have stepped up in the first one. */
    static int latestStart(ConversationScript script, Planned planned) {
        return script.startTick(planned.line) + (planned.line == 0 ? STEP_TICKS : 0);
    }

    /** Whether it is over in time for what either of them says next, and before the talk ends. */
    static boolean fits(ConversationScript script, Planned planned, int duration) {
        int until = latestStart(script, planned) + planned.touch.lasts();
        if (until > duration) return false;
        for (boolean side : new boolean[] {true, false})
            if (until - TalkPart.REACTION_TAIL_TICKS > TalkPart.freeUntil(script, planned.covers, side, duration) + TalkPart.LATE_TICKS) return false;
        return true;
    }

    /** Ticks until the side {@code initiator} speaks next, or the talk is over. */
    public static int ticksToOwnLine(ConversationScript script, int ticks, boolean initiator, int duration) {
        for (int i = 0; i < script.size(); i++)
            if (script.line(i).initiator() == initiator && script.startTick(i) > ticks) return Math.min(script.startTick(i), duration) - ticks;
        return duration - ticks;
    }
}
