package com.alex.test.village.social;

import com.alex.test.village.social.TalkMoves.Kind;
import com.alex.test.village.social.TalkMoves.Move;
import com.alex.test.village.social.TalkTouch.Bond;
import com.alex.test.village.social.TalkTouch.Meeting;
import com.alex.test.village.social.TalkTouch.Planned;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which talks have a moment where the two touch, and whether there is time for it. */
class TalkTouchTest {

    private static final Set<TalkTouch> ALL = EnumSet.allOf(TalkTouch.class);
    private static final ThoughtIcon HI = ThoughtIcon.EMOTE_GREETING;

    @Test
    void wideHatsKeepTheirDistance() {
        assertEquals(ALL, TalkTouch.Hat.PLAIN.leaves(ALL));
        assertEquals(EnumSet.complementOf(EnumSet.of(TalkTouch.PAT)), TalkTouch.Hat.WIDE.leaves(ALL));
        assertEquals(EnumSet.of(TalkTouch.SHAKE), TalkTouch.Hat.WIDEST.leaves(ALL));
        // Either of the two may wear it, and what has no clip does not come back.
        assertEquals(EnumSet.of(TalkTouch.SHAKE), TalkTouch.Hat.WIDE.leaves(TalkTouch.Hat.WIDEST.leaves(ALL)));
        assertTrue(TalkTouch.Hat.WIDEST.leaves(EnumSet.of(TalkTouch.HUG)).isEmpty());
        assertTrue(TalkTouch.Hat.PLAIN.leaves(EnumSet.noneOf(TalkTouch.class)).isEmpty());
    }

    private static ConversationScript talk(ThoughtIcon... icons) {
        List<ConversationScript.Line> lines = new ArrayList<>();
        for (int i = 0; i < icons.length; i++) lines.add(new ConversationScript.Line(i % 2 == 0, icons[i]));
        return new ConversationScript(lines, 40);
    }

    /** Mostly icons that call for a touch. */
    private static ConversationScript random(Random random) {
        ThoughtIcon[] likely = {HI, ThoughtIcon.STATUS_SAD, ThoughtIcon.EMOTE_LOVE, ThoughtIcon.EMOTE_CELEBRATION, ThoughtIcon.EMOTE_LAUGHTER,
                ThoughtIcon.STATUS_LONELY, ThoughtIcon.EMOTE_APOLOGY};
        List<ConversationScript.Line> lines = new ArrayList<>();
        List<Integer> pauses = new ArrayList<>();
        boolean who = true;
        for (int i = 0, n = 2 + random.nextInt(16); i < n; i++) {
            lines.add(new ConversationScript.Line(who, i < 2 && random.nextBoolean() ? HI : random.nextInt(3) == 0
                    ? ThoughtIcon.values()[random.nextInt(ThoughtIcon.values().length)] : likely[random.nextInt(likely.length)]));
            pauses.add(i > 0 && random.nextInt(4) == 0 ? 10 + random.nextInt(11) : 0);
            if (random.nextInt(8) != 0) who = !who;
        }
        return new ConversationScript(lines, 40, pauses, List.of());
    }

    @Test
    void bothSidesAgreeAndTheLimitsHold() {
        Random random = new Random(5);
        int touches = 0, twice = 0;
        for (int round = 0; round < 5000; round++) {
            ConversationScript script = random(random);
            // Cut short as the Mayor's talks are, now and then.
            int duration = script.durationTicks() - (random.nextInt(4) == 0 ? random.nextInt(30) : 0);
            Meeting meeting = new Meeting(Bond.values()[random.nextInt(3)], random.nextBoolean(), random.nextBoolean(), ALL);
            long a = random.nextLong(), b = random.nextLong(), when = random.nextInt(1_000_000);
            List<Planned> plan = TalkTouch.plan(script, duration, meeting, a, b, when);
            assertEquals(plan, TalkTouch.plan(script, duration, meeting, b, a, when), "whoever works it out");
            assertTrue(plan.size() <= TalkTouch.MOST);
            assertEquals(plan.size(), plan.stream().map(Planned::touch).distinct().count(), "never two of the same");
            for (int i = 1; i < plan.size(); i++) assertTrue(plan.get(i).line() - plan.get(i - 1).covers() >= TalkTouch.LINES_BETWEEN);
            touches += plan.size();
            if (plan.size() == 2) twice++;
            for (Planned planned : plan) inTime(script, duration, planned);
        }
        assertTrue(touches > 1000 && twice > 50, touches + " touches, " + twice + " talks with two");
    }

    /** Played as the game does it: over before the talk is, and nobody's next line waits longer for it than for any other move. */
    private static void inTime(ConversationScript script, int duration, Planned planned) {
        int start = script.startTick(planned.line()) + (planned.line() == 0 ? TalkTouch.STEP_TICKS : 0);
        assertTrue(start + planned.touch().lasts() <= duration, planned + ": " + script.describe());
        for (boolean side : new boolean[] {true, false}) {
            TalkPart part = new TalkPart(Move.LISTEN_A);
            Move move = planned.touch().move(script.line(planned.line()).initiator() == side);
            part.together(move, start);
            assertTrue(part.acts());
            int line = script.indexAt(start), said = -1, begun = -1;
            for (int t = start; t < duration; t++) {
                int index = script.indexAt(t);
                if (index > line) {
                    line = index;
                    if (index > planned.covers() && script.line(index).initiator() == side && said < 0) {
                        said = t;
                        part.speak(Move.TALK_CHAT_A, t, t + 1000);
                    }
                }
                Move now = part.tick(t, true);
                if (now != null && now.kind() == Kind.SPEAK && begun < 0) begun = t;
                if (now != null) assertTrue(t >= start + move.lasts(1f) - TalkPart.REACTION_TAIL_TICKS, "cut off");
            }
            // The one who says hello and goes straight on: that line waits for the hello, wave or handshake (TalkPart.freeUntil).
            boolean goesOn = planned.line() == 0 && planned.covers() == 0 && script.size() > 1 && script.line(1).initiator() == side;
            if (said >= 0 && begun >= 0 && !goesOn) assertTrue(begun - said <= TalkPart.LATE_TICKS, planned + " late by " + (begun - said) + ": " + script.describe());
        }
    }

    private static int count(TalkTouch touch, int line, Meeting meeting, ConversationScript script) {
        int found = 0;
        for (int i = 0; i < 6000; i++)
            for (Planned planned : TalkTouch.plan(script, script.durationTicks(), meeting, 77, 1234567, i))
                if (planned.touch() == touch && planned.line() == line) found++;
        return found;
    }

    private static void about(double share, int found) { assertEquals(share, found / 6000.0, 0.04); }

    @Test
    void hellos() {
        // The usual shape: he says hello and goes straight on.
        ConversationScript script = new ConversationScript(List.of(new ConversationScript.Line(true, HI),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_WEATHER), new ConversationScript.Line(false, ThoughtIcon.EMOTE_AGREE),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_BOREDOM), new ConversationScript.Line(false, ThoughtIcon.EMOTE_IDEA)), 40);
        about(1 / 3.0, count(TalkTouch.SHAKE, 0, new Meeting(Bond.OTHERS, true, false, ALL), script));
        about(0, count(TalkTouch.HUG, 0, new Meeting(Bond.OTHERS, true, false, ALL), script));
        about(1 / 6.0, count(TalkTouch.SHAKE, 0, new Meeting(Bond.FRIENDS, true, false, ALL), script));
        about(1 / 6.0, count(TalkTouch.HUG, 0, new Meeting(Bond.FRIENDS, true, false, ALL), script));
        assertEquals(0, count(TalkTouch.SHAKE, 0, new Meeting(Bond.OTHERS, false, false, ALL), script), "they have met today");
        // The Mayor only shakes hands, a friend's too.
        Meeting mayor = new Meeting(Bond.FRIENDS, true, false, EnumSet.of(TalkTouch.SHAKE));
        about(1 / 3.0, count(TalkTouch.SHAKE, 0, mayor, script));
        assertEquals(0, count(TalkTouch.HUG, 0, mayor, script));
        // Nothing to play: nothing planned.
        assertEquals(0, count(TalkTouch.SHAKE, 0, new Meeting(Bond.OTHERS, true, false, EnumSet.noneOf(TalkTouch.class)), script));
        // Housemates never say hello.
        ConversationScript home = talk(ThoughtIcon.TOPIC_HOME, ThoughtIcon.EMOTE_AGREE, ThoughtIcon.EMOTE_PRIDE, ThoughtIcon.EMOTE_ENVY);
        about(1 / 4.0, count(TalkTouch.HUG, 0, new Meeting(Bond.HOUSEMATES, true, false, ALL), home));
        assertEquals(0, count(TalkTouch.HUG, 0, new Meeting(Bond.HOUSEMATES, false, false, ALL), home));
        assertEquals(0, count(TalkTouch.HUG, 0, new Meeting(Bond.HOUSEMATES, true, false, ALL), talk(ThoughtIcon.STATUS_STARVING, ThoughtIcon.EMOTE_AGREE,
                ThoughtIcon.EMOTE_PRIDE, ThoughtIcon.EMOTE_ENVY)));
    }

    @Test
    void aHelloAnsweredWithAHelloIsOneHandshake() {
        ConversationScript visit = talk(HI, HI, ThoughtIcon.TOPIC_FOOD, ThoughtIcon.EMOTE_QUESTION, ThoughtIcon.TOPIC_COOKING, ThoughtIcon.EMOTE_LOVE,
                ThoughtIcon.EMOTE_IDEA, ThoughtIcon.EMOTE_GRATITUDE);
        int shaken = 0;
        for (int i = 0; i < 500; i++) for (Planned planned : TalkTouch.plan(visit, visit.durationTicks(), new Meeting(Bond.OTHERS, false, true, ALL), 1, 2, i))
            if (planned.line() == 0) {
                assertEquals(1, planned.covers());
                shaken++;
            }
        assertTrue(shaken > 100);
    }

    @Test
    void comfortCheerAndGoodbye() {
        Meeting met = new Meeting(Bond.OTHERS, false, false, ALL), visit = new Meeting(Bond.OTHERS, false, true, ALL);
        for (ThoughtIcon sad : List.of(ThoughtIcon.STATUS_SAD, ThoughtIcon.STATUS_LONELY, ThoughtIcon.EMOTE_HEARTBREAK))
            for (ThoughtIcon kind : List.of(ThoughtIcon.EMOTE_APOLOGY, ThoughtIcon.EMOTE_LOVE, ThoughtIcon.EMOTE_IDEA))
                about(0.5, count(TalkTouch.PAT, 1, met, talk(sad, kind, ThoughtIcon.EMOTE_GRATITUDE, ThoughtIcon.EMOTE_AGREE)));
        assertEquals(0, count(TalkTouch.PAT, 1, met, talk(ThoughtIcon.STATUS_SAD, ThoughtIcon.EMOTE_ANGER, ThoughtIcon.EMOTE_APOLOGY, ThoughtIcon.EMOTE_AGREE)));
        about(0.5, count(TalkTouch.FIVE, 1, met, talk(ThoughtIcon.EMOTE_CELEBRATION, ThoughtIcon.EMOTE_LAUGHTER, ThoughtIcon.EMOTE_AGREE)));
        about(0.5, count(TalkTouch.FIVE, 1, met, talk(ThoughtIcon.EMOTE_CELEBRATION, ThoughtIcon.EMOTE_CELEBRATION, ThoughtIcon.EMOTE_AGREE)));
        ConversationScript talk = talk(ThoughtIcon.TOPIC_FOOD, ThoughtIcon.EMOTE_AGREE, ThoughtIcon.TOPIC_HOME, ThoughtIcon.EMOTE_GRATITUDE);
        about(1 / 3.0, count(TalkTouch.HUG, 3, visit, talk) + count(TalkTouch.SHAKE, 3, visit, talk));
        assertEquals(0, count(TalkTouch.HUG, 3, met, talk) + count(TalkTouch.SHAKE, 3, met, talk), "no visit");
        // The comforter is the one who answers.
        assertSame(Move.PAIR_PAT, TalkTouch.PAT.move(true));
        assertSame(Move.PAIR_PATTED, TalkTouch.PAT.move(false));
    }

    @Test
    void everyPairMoveIsUsedAndBothSidesEndTogether() {
        Set<Move> used = EnumSet.noneOf(Move.class);
        for (TalkTouch touch : TalkTouch.values()) {
            used.add(touch.move(true));
            used.add(touch.move(false));
            assertEquals(touch.move(true).ticks(), touch.move(false).ticks(), touch.name());
        }
        for (Move move : Move.values()) assertEquals(move.kind() == Kind.PAIR, used.contains(move), move.name());
    }

    @Test
    void aBrokenTouchLeavesHimListening() {
        TalkPart part = new TalkPart(Move.LISTEN_A);
        part.manner(Move.LISTEN_A, TalkManner.Pace.SLOW.speed);
        part.speak(Move.TALK_SAD, 0, 80);
        assertSame(Move.TALK_SAD, part.tick(0, true));
        part.together(Move.PAIR_PATTED, 40);                    // over what he was doing, and at the clip's own pace
        assertNull(part.tick(40, true));
        assertNull(part.tick(40 + Move.PAIR_PATTED.lasts(1f) - 1, true));
        assertSame(Move.LISTEN_A, part.tick(40 + Move.PAIR_PATTED.lasts(1f), true));
        part.together(Move.PAIR_HUG, 200);
        part.clear();
        assertFalse(part.acts());
        assertNotEquals(Move.PAIR_HUG, part.tick(210, false));
    }

    @Test
    void timeToTheNextOwnLine() {
        ConversationScript script = talk(HI, HI, ThoughtIcon.TOPIC_FOOD);
        assertEquals(80, TalkTouch.ticksToOwnLine(script, 0, true, 150));
        assertEquals(40, TalkTouch.ticksToOwnLine(script, 0, false, 150));
        assertEquals(50, TalkTouch.ticksToOwnLine(script, 100, true, 150));
        assertEquals(30, TalkTouch.ticksToOwnLine(script, 10, true, 40));
    }
}
