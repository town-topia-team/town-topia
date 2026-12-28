package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

import static com.alex.test.animation.ShortMove.*;

/**
 * Which way a villager notices the player: those that fit the moment, every one equally likely, but for the half of them
 * the player has seen last. The user, 12-25: a lot of different ones, for whoever plays for long.
 *
 * <p>No Minecraft types in here: it is unit tested (NoticeChoiceTest).
 */
public final class NoticeChoice {

    /** So many of the last ones a player saw are remembered. */
    public static final int REMEMBERS = 24;
    /** A way that belongs to the moment, the job or the mood goes before the general ones once in so many. */
    static final int OWN_ONE_IN = 2;
    /** And not again within so many greetings. */
    static final int OWN_RESTS = 8;
    /** An old friend's greeting is a quiet one once in so many. */
    static final int QUIET_ONE_IN = 3;
    /** On its way the end of a greeting, the hand going down, may come so many ticks after they have passed. */
    private static final int TAIL = 6;

    /** How it stands with the two. */
    public enum Is {
        CHILD, SEATED,
        /** At a table. */
        TABLE,
        /** Something is in its right hand; that is a sword; that is a drink. */
        TOOL, SWORD, DRINK,
        /** A shield on its left arm. */
        SHIELD,
        /** Both arms carry something. */
        LOADED,
        SAD,
        /** Tired, hurt or hungry. */
        WEARY,
        /** This player hit it today. */
        HIT,
        /** It never met this player before; has them around every day; has not seen them for days. */
        FIRST, FRIEND, MISSED,
        /** Further off than anybody greets. */
        FAR,
        /** The player is at its back; and there within arm's reach. */
        BEHIND, CLOSE,
        /** The player is well to its side: it sits, or walks on beside them. */
        ASIDE,
        /** The player is on its right. */
        RIGHT,
        /** It is on its way somewhere and goes on; the player has just gone by. */
        WALKS, PAST,
        /** The player is gone in a moment. */
        HURRIED,
        MORNING, WET, COLD
    }

    /**
     * @param job   the greeting only its job has, or null
     * @param ticks both on their way: they have each other for so long
     */
    public record Meeting(Set<Is> is, @Nullable ShortMove job, int ticks) {

        public Meeting(Set<Is> is, @Nullable ShortMove job) {
            this(is, job, Passage.AHEAD);
        }

        public static Meeting of(Is... is) {
            EnumSet<Is> all = EnumSet.noneOf(Is.class);
            Collections.addAll(all, is);
            return new Meeting(all, null);
        }

        public boolean is(Is what) {
            return is.contains(what);
        }
    }

    /** What a villager does: a move, or (null) the wave of the talks. */
    public record Way(@Nullable ShortMove move) {}

    /** The wave the talks have (NpcEntity.waveTo) is one of the general ways too. */
    private static final Way TALKS_WAVE = new Way(null);

    private static final List<ShortMove> GENERAL = List.of(NOD, HEART, SMALL, BIG, BROW, BOW, WIDE, CLAP, TWICE, HAT, CHIN, POINT,
            CHEER, NECK, HIGH, THUMP, BECKON, TILT, FLOURISH, HIPS, SWAY, LEAN, SEAT_RISE, SEAT_SLAP, SEAT_LEAN, SEAT_OPEN),
            PASSING = List.of(PASS_NOD, PASS_SMALL, PASS_BIG, PASS_BROW, PASS_HEART, PASS_HAT, PASS_TWO, PASS_HIGH, PASS_POINT,
                    PASS_CHEER, PASS_FLOURISH, PASS_NECK, PASS_BOTH, PASS_CLAP, PASS_BOW, PASS_CHIN, PASS_TWICE, PASS_SWAY),
            KIDS = List.of(KID_JUMP, KID_SHY, KID_POINT), PASSING_KIDS = List.of(PASS_KID_PLANE, PASS_KID_WAVE, PASS_KID_PEEK),
            LOW = List.of(NOD, SMALL, CHIN, TILT),
            /** Over in a moment, on the way somewhere and on the spot. */
            QUICK_PASSING = List.of(QUICK_NOD, QUICK_HAND, QUICK_FLICK, PASS_CHIN), QUICK = List.of(NOD, CHIN, SMALL, BROW, CHEER, THUMP),
            /** To somebody it meets for the first time, or has not seen for days. */
            GRAND = List.of(WIDE, BIG, HIGH, BOW, FLOURISH, SEAT_RISE, SEAT_OPEN), GLAD = List.of(WIDE, BIG, HIGH, CLAP, POINT, CHEER, SEAT_SLAP, SEAT_OPEN),
            PASSING_GLAD = List.of(PASS_BOTH, PASS_HIGH, PASS_POINT, PASS_BIG, PASS_CLAP);
    /** Seated with the player well to its side, where a hand held out would greet the room: the head and the face do it. */
    private static final Set<ShortMove> SEAT_ASIDE = EnumSet.of(NOD, TWICE, CHIN, TILT, SEAT_OVER, TIRED, SAD, AWAY),
            /** The same walking beside them: also a hand that goes up at that side. */
            WALK_ASIDE = EnumSet.of(PASS_NOD, PASS_CHIN, PASS_TWICE, PASS_SWAY, PASS_SMALL, PASS_BIG, PASS_HAT, PASS_TWO, PASS_BROW, PASS_HIGH,
                    PASS_CHEER, PASS_NECK, PASS_TOOL, PASS_TIP, PASS_LOAD, PASS_SHOULDER, PASS_AFTER, QUICK_NOD, QUICK_HAND, QUICK_FLICK),
            /** What old friends do. */
            QUIET = EnumSet.of(NOD, CHIN, TILT, SMALL, HAT, BROW, PASS_NOD, PASS_CHIN, PASS_SWAY, PASS_TWO, PASS_SMALL, PASS_HAT);

    private final Map<UUID, Deque<Way>> seen = new HashMap<>();
    /** The last {@link #OWN_RESTS} greetings of each player as they came, the same one twice too: where few fit, eight different ones never come together. */
    private final Map<UUID, Deque<Way>> lately = new HashMap<>();

    private NoticeChoice() {}

    public static NoticeChoice create() {
        return new NoticeChoice();
    }

    /** From this time of the day on it is tired: the evening's guests are, not those who have just sat down in the tavern. */
    static final long LATE = 14500;
    /** The village gets up this long before the clock's new day ({@link WakeTimes#WAKE_TIME}). */
    private static final long BEFORE_SUNRISE = 24_000 - WakeTimes.WAKE_TIME;

    /** Late in the evening. {@code drinks}: with a tankard in its hand nobody is too tired to raise it. */
    static boolean isLate(long timeOfDay, boolean drinks) {
        return timeOfDay >= LATE && !drinks;
    }

    /** The clock moved on, so that its day begins when the village gets up. */
    static long greetingTime(long dayTime) {
        return dayTime + BEFORE_SUNRISE;
    }

    /** Whether who is new, or was long away, gets its big one in this meeting (as long as one is not out of hands). */
    static boolean takesABigOne(Meeting m) {
        return !low(m) && !m.is(Is.HIT) && !m.is(Is.PAST) && !m.is(Is.LOADED);
    }

    /** The ways of this very moment, job or mood. */
    static List<Way> own(Meeting m) {
        List<ShortMove> ways = new ArrayList<>();
        if (m.is(Is.WALKS)) {
            if (m.is(Is.HIT) || low(m)) return List.of();
            if (m.is(Is.LOADED)) ways.add(PASS_LOAD);
            else if (m.is(Is.PAST)) ways.addAll(List.of(PASS_AFTER, PASS_SHOULDER));
            else if (!m.is(Is.HURRIED)) {
                if (m.is(Is.CHILD)) ways.addAll(PASSING_KIDS);
                else ways.addAll(List.of(PASS_TOOL, PASS_TIP));
                if (m.is(Is.SWORD)) ways.add(PASS_BLADE);
                ways.add(PASS_SHIELD);
                if (m.is(Is.MORNING)) ways.add(PASS_SLEEPY);
                if (m.is(Is.WET)) ways.add(PASS_RAIN);
                if (m.is(Is.MISSED) || m.is(Is.FIRST) && !m.is(Is.CHILD)) ways.addAll(PASSING_GLAD);
            }
        } else if (m.is(Is.HIT)) ways.add(AWAY);
        else if (m.is(Is.FAR)) {
            ways.add(FAR);
            // Big enough to be seen from there.
            if (!low(m)) ways.addAll(List.of(BIG, WIDE, HIGH));
        } else {
            if (m.is(Is.BEHIND)) ways.add(m.is(Is.CLOSE) ? STARTLED : BACK);
            if (m.is(Is.SAD)) ways.add(SAD);
            else if (m.is(Is.WEARY)) ways.add(TIRED);
            else if (!m.is(Is.BEHIND) && !m.is(Is.HURRIED)) {
                if (m.is(Is.CHILD)) ways.addAll(KIDS);
                else {
                    ways.add(m.is(Is.SEATED) ? m.is(Is.DRINK) ? SEAT_MUG : TOOL : TOOL);
                    if (m.is(Is.SWORD)) ways.add(BLADE);
                    ways.add(SHIELD);
                    if (m.job != null) ways.add(m.job);
                    if (m.is(Is.FIRST)) { ways.add(SIZE); ways.addAll(GRAND); }
                }
                if (m.is(Is.ASIDE)) ways.add(SEAT_OVER);
                else if (m.is(Is.TABLE)) ways.add(SEAT_TAP);
                if (m.is(Is.MORNING)) ways.add(SLEEPY);
                if (m.is(Is.WET)) ways.add(RAIN);
                if (m.is(Is.COLD)) ways.add(COLD);
                if (m.is(Is.MISSED)) ways.addAll(GLAD);
            }
        }
        return fitting(ways, m);
    }

    static List<Way> general(Meeting m) {
        if (m.is(Is.HIT) || m.is(Is.FAR)) return List.of();
        if (m.is(Is.WALKS)) {
            // Sad or tired on its way: no hand comes up, it only looks (client/PlayerGlance).
            if (low(m) || m.is(Is.PAST) || m.is(Is.LOADED)) return List.of();
            List<Way> ways = fitting(PASSING, m);
            if (m.is(Is.HURRIED)) for (Way way : fitting(QUICK_PASSING, m)) if (!ways.contains(way)) ways.add(way);
            return ways;
        }
        List<Way> ways = fitting(low(m) ? LOW : m.is(Is.HURRIED) ? QUICK : GENERAL, m);
        if (!low(m) && !m.is(Is.HURRIED) && !m.is(Is.TOOL) && !m.is(Is.SHIELD) && !m.is(Is.ASIDE)) ways.add(TALKS_WAVE);
        return ways;
    }

    private static boolean low(Meeting m) {
        return m.is(Is.SAD) || m.is(Is.WEARY);
    }

    private static List<Way> fitting(Collection<ShortMove> moves, Meeting m) {
        List<Way> ways = new ArrayList<>();
        boolean tool = m.is(Is.TOOL), shield = m.is(Is.SHIELD), right = m.is(Is.RIGHT);
        for (ShortMove move : moves) {
            if (m.is(Is.ASIDE) && !(m.is(Is.WALKS) ? WALK_ASIDE : SEAT_ASIDE).contains(move)) continue;
            // Its side is the player's, and so is the hand of one who walks beside them: that hand must be free.
            boolean sided = move.is(Tag.SIDED) || m.is(Is.WALKS) && m.is(Is.ASIDE) && move.is(Tag.TWIN);
            if (sided && move.hands == Hands.LEFT && (right ? tool : shield)) continue;
            // They would be past before the hand is up.
            if (m.is(Is.WALKS) && !m.is(Is.PAST) && !m.is(Is.LOADED) && !QUICK_PASSING.contains(move) && move.ticks > m.ticks + TAIL) continue;
            boolean fits = m.is(Is.WALKS) ? move.where == Where.WALKING && move.handsFit(tool, shield) : move.fits(m.is(Is.SEATED), tool, shield);
            Way way = new Way(move);
            if (fits && !ways.contains(way)) ways.add(way);
        }
        return ways;
    }

    /**
     * The way for this meeting, remembered as seen by {@code player}; null when none fits, or from afar when that player
     * saw all of those lately (the villager then waits until the player is near).
     *
     * @param dice a number from 0 up to below what it is given
     */
    @Nullable
    public Way choose(UUID player, Meeting meeting, IntUnaryOperator dice) {
        Deque<Way> last = seen.computeIfAbsent(player, id -> new ArrayDeque<>());
        Deque<Way> latest8 = lately.computeIfAbsent(player, id -> new ArrayDeque<>());
        List<Way> own = new ArrayList<>(own(meeting)), general = general(meeting);
        if (!general.isEmpty()) {
            // There are few of its own: none of them again soon, or every farmer would do the same.
            own.removeAll(latest8);
        }
        // New to it, or missed: a big one, as long as there is one the player did not see lately.
        boolean big = meeting.is(Is.FIRST) || meeting.is(Is.MISSED);
        List<Way> ways = general.isEmpty() || !own.isEmpty() && (big || dice.applyAsInt(OWN_ONE_IN) == 0) ? own : general;
        if (meeting.is(Is.FRIEND) && !meeting.is(Is.MISSED) && !general.isEmpty() && dice.applyAsInt(QUIET_ONE_IN) == 0) {
            List<Way> quiet = new ArrayList<>(general);
            quiet.removeIf(way -> way.move == null || !QUIET.contains(way.move));
            if (!quiet.isEmpty()) ways = quiet;
        }
        ways = rested(ways, last, meeting.is(Is.FAR));
        if (ways.isEmpty()) return null;
        Way way = ways.get(dice.applyAsInt(ways.size()));
        last.remove(way);
        last.addLast(way);
        if (last.size() > REMEMBERS) last.removeFirst();
        latest8.addLast(way);
        if (latest8.size() > OWN_RESTS) latest8.removeFirst();
        return way;
    }

    /** {@code ways} without those seen last: half of them stays, or ({@code strictly}) only what was not seen at all. */
    private static List<Way> rested(List<Way> ways, Deque<Way> last, boolean strictly) {
        List<Way> left = new ArrayList<>(ways);
        int stays = strictly ? 0 : (ways.size() + 1) / 2;
        for (Iterator<Way> latest = last.descendingIterator(); latest.hasNext() && left.size() > stays; ) left.remove(latest.next());
        return left;
    }

    /** With which hand, or to which side: true for the right one. */
    static boolean right(Way way, Meeting m, IntUnaryOperator dice) {
        ShortMove move = way.move;
        if (move == null || !move.is(Tag.TWIN)) return false;
        if (move.hands == Hands.NONE || move.is(Tag.SIDED)) return m.is(Is.RIGHT);
        if (m.is(Is.TOOL)) return false;
        if (m.is(Is.SHIELD)) return true;
        return m.is(Is.WALKS) || m.is(Is.ASIDE) ? m.is(Is.RIGHT) : dice.applyAsInt(2) == 0;
    }

    /** That player is gone for good, or the world is. */
    void forget(UUID player) {
        seen.remove(player);
        lately.remove(player);
    }
}
