package com.alex.test.village.social;

import com.alex.test.animation.HeadTurn;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.social.TalkMoves.Kind;
import com.alex.test.village.social.TalkMoves.Move;
import com.alex.test.village.social.TalkMoves.Temper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a villager does with his body in a talk, and when. */
class TalkMovesTest {

    private static final float SAD = TalkManner.Pace.SLOW.speed, LIVELY = TalkManner.Pace.LIVELY.speed;

    @Test
    void everyBubbleHasAMoveAndEveryMoveIsUsed() {
        assertEquals(66, ThoughtIcon.values().length);
        Set<Move> used = EnumSet.noneOf(Move.class);
        for (ThoughtIcon icon : ThoughtIcon.values()) {
            assertSame(Kind.SPEAK, TalkMoves.of(icon).kind(), icon.name());
            assertSame(Kind.REACT, TalkMoves.reaction(icon).kind(), icon.name());
            used.add(TalkMoves.of(icon));
        }
        used.add(Move.TALK_BYE);        // by its place in the talk
        used.add(Move.TALK_CHAT_B);     // when he has just made the first
        for (Move move : Move.values()) if (move.kind() == Kind.SPEAK) assertTrue(used.contains(move), move + " is never made");
    }

    @Test
    void everyMoveIsAStateAndTheOtherWayRound() {
        Set<Integer> ids = new java.util.HashSet<>();
        for (Move move : Move.values()) {
            VillagerAnimationState state = move.state();
            assertTrue(state.isTalk(), move.name());
            assertSame(move, TalkMoves.of(state));
            assertSame(state, VillagerAnimationState.byId(state.getId()), "another state has the number of " + move);
            assertEquals(move.ticks(), VillagerAnimationState.cycleTicks(state));
            assertTrue(ids.add(state.getId()));
        }
        for (VillagerAnimationState state : VillagerAnimationState.values())
            if (state.isTalk()) assertNotNull(TalkMoves.of(state), state.name()); else assertNull(TalkMoves.of(state), state.name());
    }

    @Test
    void lengthsAreWhatATalkHasTimeFor() {
        for (Move move : Move.values()) {
            switch (move.kind()) {
                case SPEAK -> assertTrue(move.ticks() >= 40 && move.ticks() <= TalkMoves.LONGEST_MOVE_TICKS, move.name());
                case REACT -> assertTrue(move.ticks() >= 16 && move.ticks() <= 28, move.name());
                case LISTEN -> assertTrue(move.ticks() >= 80 && move.ticks() <= 120, move.name());
                case PAIR -> assertTrue(move.ticks() >= 24 && move.ticks() <= 52, move.name());      // TalkTouchTest: and it fits
            }
            // Slowed by sadness it is still over before his own next line, two lines later (and the little a line may wait).
            if (move.kind() == Kind.SPEAK) assertTrue(move.lasts(SAD) <= 80 + TalkPart.LATE_TICKS, move.name());
        }
    }

    @Test
    void neighboursAreOthersOfTheSameKind() {
        for (Move move : Move.values()) {
            if (move.kind() == Kind.LISTEN || move.kind() == Kind.PAIR) continue;
            assertSame(move.kind(), TalkMoves.neighbour(move).kind(), move.name());
            if (move != Move.REACT_NOD) assertNotEquals(move, TalkMoves.neighbour(move));
            assertSame(Kind.REACT, TalkMoves.shortForm(move).kind(), move.name());
        }
    }

    @Test
    void greetingsByTheirPlace() {
        // strangers: a hello first, a goodbye last, in between he only talks
        assertSame(Move.TALK_HELLO, TalkMoves.greeting(0, 6, false, true));
        assertSame(Move.TALK_CHAT_A, TalkMoves.greeting(1, 6, false, true));
        assertSame(Move.TALK_BYE, TalkMoves.greeting(5, 6, false, true));
        // housemates never wave
        assertSame(Move.TALK_CHAT_A, TalkMoves.greeting(0, 6, false, false));
        assertSame(Move.TALK_CHAT_A, TalkMoves.greeting(5, 6, false, false));
        // a visit: the opening pair and the last two lines
        assertSame(Move.TALK_HELLO, TalkMoves.greeting(1, 14, true, false));
        assertSame(Move.TALK_CHAT_A, TalkMoves.greeting(7, 14, true, false));
        assertSame(Move.TALK_BYE, TalkMoves.greeting(12, 14, true, false));
    }

    @Test
    void temperShows() {
        assertSame(Temper.PLAIN, Temper.of("FOODIE"));
        assertSame(Temper.PLAIN, Temper.of(""));
        assertSame(Move.TALK_NO, Temper.of("GRUMBLER").says(ThoughtIcon.EMOTE_TALKING, Move.TALK_CHAT_A, () -> true));
        assertSame(Move.TALK_HELLO, Temper.GRUMBLER.says(ThoughtIcon.EMOTE_GREETING, Move.TALK_HELLO, () -> true));
        assertSame(Move.REACT_LAUGH, Temper.JOKER.reacts(ThoughtIcon.TOPIC_FOOD, Move.REACT_NOD, () -> true));
        assertSame(Move.REACT_AWW, Temper.JOKER.reacts(ThoughtIcon.STATUS_SAD, Move.REACT_AWW, () -> true));
        assertSame(Move.REACT_GASP, Temper.WORRIER.reacts(ThoughtIcon.TOPIC_GUARDING, Move.REACT_NOD, () -> false));
        assertSame(Move.REACT_NOD, Temper.PLAIN.reacts(ThoughtIcon.TOPIC_GUARDING, Move.REACT_NOD, () -> true));
    }

    @Test
    void mannerTravelsInOneNumber() {
        int style = 0;
        for (TalkManner.Pace pace : TalkManner.Pace.values()) for (boolean small : new boolean[] {false, true})
            for (boolean faces : new boolean[] {false, true}) {
                TalkManner manner = new TalkManner(small, pace, faces);
                int next = manner.next(style), again = manner.next(next);
                assertNotEquals(style, next);
                assertNotEquals(next, again, "the same move twice must start afresh");
                assertEquals(pace.speed, TalkManner.speed(again));
                assertEquals(small ? TalkManner.SMALL_SIZE : 1f, TalkManner.size(again));
                assertEquals(faces, TalkManner.faces(again));
                style = again;
            }
        assertNotEquals(-1, new TalkManner(true, TalkManner.Pace.LIVELY, true).next(Integer.MAX_VALUE));
    }

    /** One move as it was played. */
    private record Played(Move move, long from, long until) {}

    /** Runs both sides of a talk on the same script, as ConverseActivity does, and checks what each of them did. */
    private static List<List<Played>> play(ConversationScript script, int duration, float[] pace, long square) {
        TalkPart[] parts = {new TalkPart(Move.LISTEN_A), new TalkPart(Move.LISTEN_B)};
        List<List<Played>> played = List.of(new ArrayList<>(), new ArrayList<>());
        for (int i = 0; i < 2; i++) {
            parts[i].manner(i == 0 ? Move.LISTEN_A : Move.LISTEN_B, pace[i]);
            parts[i].readyAt(square);
        }
        int line = -1;
        boolean answered = false;
        for (int t = 0; t < duration; t++) {
            int index = script.indexAt(t);
            if (index >= 0 && index != line) {
                line = index;
                answered = false;
                ThoughtIcon icon = script.line(index).icon();
                for (int i = 0; i < 2; i++) {
                    int next = TalkPart.freeUntil(script, index, i == 0, duration);
                    if (script.line(index).initiator() == (i == 0)) parts[i].speak(TalkMoves.of(icon), t, next);
                    else parts[i].listen(TalkMoves.reaction(icon), t, next, parts[1 - i].nextMoveAt(t));
                }
            }
            for (int i = 0; i < 2; i++) {
                Move move = parts[i].tick(t, true);
                if (move == null) continue;
                played.get(i).add(new Played(move, t, t + move.lasts(pace[i])));
                if (move.kind() == Kind.LISTEN || line < 0) continue;
                boolean speaker = script.line(line).initiator() == (i == 0);
                // Sooner it is the short form of a line of his own that had to wait.
                if (!speaker && move.kind() == Kind.REACT && t > script.startTick(line) + TalkPart.LATE_TICKS) answered = true;
                if (speaker) assertFalse(answered, "a reaction to what is not acted yet, at " + t + ": " + script.describe());
            }
        }
        return played;
    }

    private static ConversationScript random(Random random, boolean pauses) {
        List<ConversationScript.Line> lines = new ArrayList<>();
        List<Integer> breaks = new ArrayList<>();
        boolean who = true;
        for (int i = 0, n = 2 + random.nextInt(16); i < n; i++) {
            lines.add(new ConversationScript.Line(who, ThoughtIcon.values()[random.nextInt(ThoughtIcon.values().length)]));
            breaks.add(pauses && i > 0 ? random.nextInt(21) : 0);
            if (random.nextInt(6) != 0) who = !who;        // now and then the same one goes on
        }
        return new ConversationScript(lines, 40, breaks, List.of());
    }

    @Test
    void noMoveIsCutOffAndNoneComesTwiceRunning() {
        Random random = new Random(12);
        float[] paces = {1f, SAD, LIVELY};
        for (int round = 0; round < 3000; round++) {
            ConversationScript script = random(random, random.nextBoolean());
            float[] pace = {paces[random.nextInt(3)], paces[random.nextInt(3)]};
            int square = random.nextInt(13);
            for (List<Played> side : play(script, script.durationTicks(), pace, square)) {
                assertFalse(side.isEmpty());
                Move said = null, reacted = null;
                for (int i = 0; i < side.size(); i++) {
                    Played now = side.get(i);
                    assertTrue(now.from >= square, "a move before they are turned to each other");
                    if (now.move.kind() == Kind.SPEAK) {
                        assertNotEquals(said, now.move, script.describe());
                        said = now.move;
                    } else if (now.move.kind() == Kind.REACT) {
                        assertNotEquals(reacted, now.move, script.describe());
                        reacted = now.move;
                    }
                    if (now.move.kind() == Kind.LISTEN) continue;
                    long cut = i + 1 < side.size() ? side.get(i + 1).from : script.durationTicks();
                    int may = i + 1 == side.size() ? 2 * TalkPart.REACTION_TAIL_TICKS
                            : now.move.kind() == Kind.REACT ? TalkPart.REACTION_TAIL_TICKS : 0;
                    assertTrue(cut >= now.until - may, now + " was cut at " + cut + ": " + script.describe());
                }
            }
        }
    }

    @Test
    void inAnOrdinaryTalkEveryLineHasItsMoveAndTheOtherReacts() {
        ConversationScript script = new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING), new ConversationScript.Line(false, ThoughtIcon.EMOTE_LAUGHTER),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_WEATHER), new ConversationScript.Line(false, ThoughtIcon.STATUS_SAD),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_LOVE)), 40);
        List<List<Played>> played = play(script, script.durationTicks(), new float[] {1f, 1f}, 0);
        // The last one is over with the talk itself, to the tick.
        assertEquals(List.of(Move.TALK_HELLO, Move.REACT_LAUGH, Move.MIME_WEATHER, Move.REACT_AWW, Move.TALK_LOVE),
                played.get(0).stream().map(Played::move).toList());
        assertEquals(script.durationTicks(), com.alex.test.compat.J21.last(played.get(0)).until);
        assertEquals(List.of(Move.LISTEN_B, Move.REACT_NOD, Move.TALK_LAUGH, Move.LISTEN_B, Move.TALK_SAD, Move.REACT_AWW, Move.LISTEN_B),
                played.get(1).stream().map(Played::move).toList());
        for (Played now : played.get(0)) if (now.move == Move.REACT_LAUGH)
            assertTrue(now.from > 40 + TalkPart.REACT_AFTER_TICKS - TalkPart.SOON_TICKS && now.from <= 40 + TalkPart.REACT_AFTER_TICKS);
    }

    /** The pace at which the longest move with the blend before it takes {@code ticks}, every other less: stands for clips of another length. */
    private static float paceFor(int ticks) { return (TalkMoves.BLEND_TICKS + TalkMoves.LONGEST_MOVE_TICKS) / (float) ticks; }

    /** The one who walks up for a touch does so after his own last move, begun two lines before it (TalkTouches.approach). */
    @Test
    void thereIsTimeToWalkUpBeforeATouch() {
        for (Move move : Move.values()) if (move.kind() == Kind.SPEAK) {
            assertTrue(move.lasts(1f) <= 80 - TalkTouch.STEP_TICKS, move.name());
            assertTrue(TalkPart.LATE_TICKS + move.lasts(1f) <= 80 - 8, move + ", begun late: still 0.8 blocks");
        }
    }

    private static List<Move> said(List<Played> side) {
        return side.stream().map(Played::move).filter(move -> move.kind() == Kind.SPEAK).toList();
    }

    private static ConversationScript script(List<Integer> pauses, Object... lines) {
        List<ConversationScript.Line> all = new ArrayList<>();
        for (int i = 0; i < lines.length; i += 2) all.add(new ConversationScript.Line(lines[i].equals("A"), (ThoughtIcon) lines[i + 1]));
        return new ConversationScript(all, 40, pauses, List.of());
    }

    /** The shape of most talks with a hello (ConversationScripts.build): he says hello and goes straight on. */
    @Test
    void aHelloIsWavedAndWhatFollowsItIsActedToo() {
        ConversationScript talk = script(List.of(), "A", ThoughtIcon.EMOTE_GREETING, "A", ThoughtIcon.STATUS_STARVING,
                "B", ThoughtIcon.STATUS_SAD, "A", ThoughtIcon.EMOTE_GRATITUDE, "B", ThoughtIcon.EMOTE_AGREE, "A", ThoughtIcon.EMOTE_LOVE);
        for (int length = 44; length <= TalkMoves.LONGEST_MOVE_TICKS; length++) for (int square = 0; square <= 12; square++) {
            float pace = paceFor(length + TalkMoves.BLEND_TICKS);
            List<Played> his = play(talk, talk.durationTicks(), new float[] {pace, pace}, square).get(0);
            assertEquals(List.of(Move.TALK_HELLO, Move.MIME_HUNGRY, Move.TALK_THANKS, Move.TALK_LOVE), said(his), length + " ticks, turned at " + square);
            assertTrue(his.get(1).from - his.get(0).until <= 1, "the second follows straight on");
        }
        // A sad one has no time for two whole ones: the hello whole, then the short form.
        for (int square = 0; square <= 12; square++) {
            List<Played> sad = play(talk, talk.durationTicks(), new float[] {SAD, 1f}, square).get(0);
            assertSame(Move.TALK_HELLO, sad.get(0).move);
            assertSame(Move.REACT_AWW, sad.get(1).move, "turned at " + square);
        }
    }

    /** A nomad and a villager in the evening (TravelerTalk, VisitorChat): every line has its whole move, the last ends about with its bubble. */
    @Test
    void aChatWithANomadIsActedWhole() {
        Object[][] chats = {
                {"B", ThoughtIcon.EMOTE_GREETING, "B", ThoughtIcon.TOPIC_COOKING, "A", ThoughtIcon.EMOTE_GRATITUDE, "A", ThoughtIcon.EMOTE_LOVE},
                {"A", ThoughtIcon.EMOTE_GREETING, "B", ThoughtIcon.STATUS_SAD, "A", ThoughtIcon.EMOTE_LAUGHTER, "B", ThoughtIcon.EMOTE_GRATITUDE},
                {"B", ThoughtIcon.EMOTE_PRIDE, "A", ThoughtIcon.EMOTE_ADMIRATION, "B", ThoughtIcon.STATUS_HAPPY, "A", ThoughtIcon.EMOTE_AGREE},
                {"A", ThoughtIcon.EMOTE_QUESTION, "A", ThoughtIcon.EMOTE_TALKING, "B", ThoughtIcon.EMOTE_AGREE, "A", ThoughtIcon.EMOTE_SURPRISED},
                {"A", ThoughtIcon.EMOTE_GREETING, "A", ThoughtIcon.TOPIC_NATURE, "A", ThoughtIcon.TOPIC_HOME, "B", ThoughtIcon.EMOTE_IDEA}};
        for (Object[] lines : chats) {
            ConversationScript chat = new ConversationScript(script(List.of(), lines).lines(), 50);
            int lasts = chat.startTick(chat.size()) + 10;
            List<List<Played>> played = play(chat, lasts, new float[] {1f, 1f}, 0);
            for (int i = 0; i < 2; i++) {
                boolean visitor = i == 0;
                List<Move> own = chat.lines().stream().filter(line -> line.initiator() == visitor).map(line -> TalkMoves.of(line.icon())).toList();
                assertEquals(own, said(played.get(i)), chat.describe());
                for (Played one : played.get(i))
                    // Two lines of his at the end run on a moment; a villager, held to then, never has two there.
                    if (one.move.kind() != Kind.LISTEN) assertTrue(one.until <= lasts + (visitor ? 6 : 0), chat.describe() + " " + one);
            }
        }
    }

    /** BookFitting.askScript and thanksScript: two lines of one side in a row, also as the very last. */
    @Test
    void bookFittingIsActedWhole() {
        ConversationScript ask = script(List.of(0, 6, 8, 10, 14, 6), "B", ThoughtIcon.EMOTE_GREETING, "A", ThoughtIcon.EMOTE_GREETING,
                "B", ThoughtIcon.TOPIC_ENCHANTING, "B", ThoughtIcon.TOPIC_TOOLS, "A", ThoughtIcon.TOPIC_SMITHING, "A", ThoughtIcon.EMOTE_AGREE);
        ConversationScript thanks = script(List.of(0, 8, 6), "A", ThoughtIcon.TOPIC_TOOLS, "B", ThoughtIcon.EMOTE_CELEBRATION, "B", ThoughtIcon.EMOTE_GRATITUDE);
        for (int length = 44; length <= TalkMoves.LONGEST_MOVE_TICKS; length++) {
            float pace = paceFor(length + TalkMoves.BLEND_TICKS);
            var asking = play(ask, ask.durationTicks(), new float[] {pace, pace}, 0);
            assertEquals(List.of(Move.TALK_HELLO, Move.MIME_HAMMER, Move.TALK_YES), said(asking.get(0)), length + " ticks");
            assertEquals(List.of(Move.TALK_HELLO, Move.MIME_MAGIC, Move.MIME_HAMMER), said(asking.get(1)), length + " ticks");
            assertEquals(List.of(Move.TALK_CHEER, Move.TALK_THANKS), said(play(thanks, thanks.durationTicks(), new float[] {pace, pace}, 0).get(1)), length + " ticks");
        }
    }

    @Test
    void theHeadTurnsWithinItsLimits() {
        assertEquals(60f, HeadTurn.aim(90f, 1f, HeadTurn.MOST_YAW));
        assertEquals(-42f, HeadTurn.aim(-90f, HeadTurn.SPEAKING, HeadTurn.MOST_YAW), 0.01f);
        assertEquals(60f, HeadTurn.besideClip(60f, 0f, false));
        assertEquals(35f, HeadTurn.besideClip(60f, 40f, false));         // the clip turns the same way: together 75
        assertEquals(60f, HeadTurn.besideClip(60f, -40f, false));        // the clip looks away: that still reads
        assertEquals(0f, HeadTurn.besideClip(60f, 100f, false));         // never back against the clip
        assertEquals(-35f, HeadTurn.besideClip(-60f, -40f, false));
        float now = 0f, before = 0f;
        for (int i = 0; i < 40; i++) {
            before = now;
            now = HeadTurn.ease(now, 60f);
            assertTrue(now >= before && now - before <= 9.01f && now <= 60f);
        }
        assertEquals(60f, now);
        for (int i = 0; i < 40; i++) now = HeadTurn.ease(now, 0f);
        assertEquals(0f, now);                                           // back at rest exactly: nothing is laid over anyone
    }

    /** The moves that carry a thing in the right hand well. */
    private static final Set<Move> CARRY = EnumSet.of(Move.TALK_ASK, Move.TALK_THANKS, Move.TALK_CHAT_A, Move.TALK_CHAT_B,
            Move.REACT_NOD, Move.LISTEN_A);

    @Test
    void withAThingInHandOnlyMovesThatSuitIt() {
        for (Move move : Move.values()) {
            if (move.kind() == Kind.PAIR) continue;         // empty hands only (TalkTouches.why)
            Move carried = TalkMoves.withThing(move);
            assertTrue(CARRY.contains(carried), move.name());
            assertSame(move.kind(), carried.kind(), move.name());
            assertSame(carried, TalkMoves.withThing(carried), move.name());
            if (carried.kind() == Kind.SPEAK) assertNotEquals(carried, TalkMoves.withThing(TalkMoves.neighbour(carried)), move.name());
        }
        // The sales and the cleric's food: held out, and thanked for.
        assertSame(Move.TALK_ASK, TalkMoves.withThing(TalkMoves.of(ThoughtIcon.TOPIC_FOOD)));
        assertSame(Move.TALK_ASK, TalkMoves.withThing(TalkMoves.of(ThoughtIcon.TOPIC_ENCHANTING)));
        assertSame(Move.TALK_ASK, TalkMoves.withThing(TalkMoves.of(ThoughtIcon.TOPIC_TRADING)));
        assertSame(Move.TALK_THANKS, TalkMoves.withThing(TalkMoves.of(ThoughtIcon.EMOTE_GRATITUDE)));
        // Whatever comes, in whatever order: never another move, never the same twice.
        TalkPart part = new TalkPart(Move.LISTEN_B);
        part.thing(true);
        Move last = null;
        int t = 0;
        for (int round = 0; round < 3; round++) for (ThoughtIcon icon : ThoughtIcon.values()) {
            part.speak(TalkMoves.of(icon), t, t + 80);
            for (int end = t + 40; t < end; t++) last = carried(part.tick(t, true), last);
            part.listen(TalkMoves.reaction(icon), t, t + 40, t);
            for (int end = t + 40; t < end; t++) last = carried(part.tick(t, true), last);
        }
    }

    private static Move carried(Move move, Move lastSaid) {
        if (move == null) return lastSaid;
        assertTrue(CARRY.contains(move), move.name());
        if (move.kind() != Kind.SPEAK) return lastSaid;
        assertNotEquals(lastSaid, move);
        return move;
    }

    /** The moves that stay out of somebody one block away who listens; measured from the clips. No nod, no question, no bow of the head. */
    private static final Set<Move> SMALL = EnumSet.of(Move.TALK_HELLO, Move.TALK_BYE, Move.TALK_CHAT_A, Move.TALK_CHAT_B, Move.TALK_IDEA,
            Move.TALK_PUZZLED, Move.TALK_YES, Move.TALK_LAUGH, Move.TALK_THANKS, Move.TALK_LOVE, Move.TALK_SHOCK, Move.TALK_SCARED,
            Move.TALK_PROUD, Move.TALK_YUCK, Move.MIME_SLEEP, Move.MIME_HOUSE, Move.MIME_FIDDLE, Move.MIME_MAYOR, Move.MIME_BABY,
            Move.MIME_WEATHER, Move.LISTEN_A, Move.REACT_LAUGH, Move.REACT_GASP, Move.REACT_AWW);

    @Test
    void tooNearOnlySmallMoves() {
        for (Move move : Move.values()) {
            Move small = TalkMoves.whenClose(move);
            if (move.kind() == Kind.PAIR) {                 // made for one block
                assertSame(move, small);
                continue;
            }
            if (move == Move.REACT_NOD) {
                assertNull(small);
                continue;
            }
            assertTrue(SMALL.contains(small), move.name());
            assertSame(move.kind(), small.kind(), move.name());
            assertSame(small, TalkMoves.whenClose(small), move.name());
            if (small.kind() == Kind.SPEAK) assertNotEquals(small, TalkMoves.whenClose(TalkMoves.neighbour(small)), move.name());
            Move carried = TalkMoves.whenClose(TalkMoves.withThing(move));
            assertTrue(carried == null ? move.kind() == Kind.REACT : CARRY.contains(carried) && SMALL.contains(carried), move.name());
        }
        // Whatever comes, with or without a thing in his hand: small, and never the same twice.
        for (boolean thing : new boolean[] {false, true}) for (Move loop : new Move[] {Move.LISTEN_A, Move.LISTEN_B}) {
            TalkPart part = new TalkPart(loop);
            part.close(true);
            part.thing(thing);
            Move last = null;
            int t = 0;
            for (int round = 0; round < 3; round++) for (ThoughtIcon icon : ThoughtIcon.values()) for (int again = 0; again < 2; again++) {
                part.speak(TalkMoves.of(icon), t, t + 80);
                for (int end = t + 40; t < end; t++) last = small(part.tick(t, true), last);
                part.listen(TalkMoves.reaction(icon), t, t + 40, t);
                for (int end = t + 40; t < end; t++) last = small(part.tick(t, true), last);
            }
        }
    }

    private static Move small(Move move, Move lastSaid) {
        if (move == null) return lastSaid;
        assertTrue(SMALL.contains(move), move.name());
        if (move.kind() != Kind.SPEAK) return lastSaid;
        assertNotEquals(lastSaid, move);
        return move;
    }

    @Test
    void afterATouchNoNodUntilTheyHaveSteppedBack() {
        TalkPart part = new TalkPart(Move.LISTEN_B);
        part.close(true);
        assertSame(Move.LISTEN_A, part.tick(0, true));
        part.listen(Move.REACT_NOD, 0, 80, 0);
        for (int t = 1; t < 40; t++) assertNull(part.tick(t, true));
        // He has stepped back before the time to react comes: he nods as ever.
        part.listen(Move.REACT_NOD, 40, 120, 40);
        assertNull(part.tick(41, true));
        part.close(false);
        assertSame(Move.LISTEN_B, part.tick(42, true));
        assertSame(Move.REACT_NOD, part.tick(40 + TalkPart.REACT_AFTER_TICKS, true));
    }

    /** Two lines of one speaker in a row: his second move waits for the first, and so does what the other one does about it. */
    @Test
    void theReactionWaitsForTheSpeakersMove() {
        TalkPart speaker = new TalkPart(Move.LISTEN_A), listener = new TalkPart(Move.LISTEN_A);
        speaker.speak(Move.TALK_HELLO, 0, 160);
        assertSame(Move.TALK_HELLO, speaker.tick(0, true));
        assertEquals(0, speaker.nextMoveAt(1));             // begun this moment
        listener.tick(0, true);
        speaker.speak(Move.TALK_LOVE, 40, 160);
        long begins = Move.TALK_HELLO.lasts(1f);
        assertEquals(begins, speaker.nextMoveAt(40));
        listener.listen(Move.REACT_AWW, 40, 160, speaker.nextMoveAt(40));
        for (long t = 40; t < begins + TalkPart.REACT_AFTER_TICKS; t++) assertNull(listener.tick(t, true), "at " + t);
        assertSame(Move.REACT_AWW, listener.tick(begins + TalkPart.REACT_AFTER_TICKS, true));
        // A third line right after the second move began: that one is not the third line's.
        speaker.tick(begins, true);
        speaker.speak(Move.TALK_YES, begins + 1, 300);
        assertEquals(begins + Move.TALK_LOVE.lasts(1f), speaker.nextMoveAt(begins + 1));
        // His own line comes too soon after that: none at all.
        listener = new TalkPart(Move.LISTEN_A);
        listener.tick(0, true);
        listener.listen(Move.REACT_AWW, 40, 80, begins);
        for (long t = 40; t < 120; t++) assertNull(listener.tick(t, true), "at " + t);
    }

    /** One sits, the other stands, one block apart: whatever comes, only moves whose hands stay on his own side. */
    @Test
    void oneSeatedOneStandingKeepTheirHandsToThemselves() {
        for (Move move : Move.values()) {
            Move clear = TalkMoves.whenMixed(move);
            if (clear == null) continue;
            assertSame(move.kind(), clear.kind(), move.name());
            assertSame(clear, TalkMoves.whenMixed(clear), move.name());
            if (move.kind() != Kind.PAIR) assertSame(clear, TalkMoves.whenClose(clear), move.name());
        }
        for (boolean thing : new boolean[] {false, true}) for (Move loop : new Move[] {Move.LISTEN_A, Move.LISTEN_B}) {
            TalkPart part = new TalkPart(loop);
            part.close(true);
            part.mixed(true);
            part.thing(thing);
            Move said = null;
            int t = 0, acted = 0;
            for (int round = 0; round < 3; round++) for (ThoughtIcon icon : ThoughtIcon.values()) for (int again = 0; again < 2; again++) {
                part.speak(TalkMoves.of(icon), t, t + 80);
                for (int end = t + 80; t < end; t++) {
                    if (t == end - 40) part.listen(TalkMoves.reaction(icon), t, end, t);
                    Move move = part.tick(t, true);
                    if (move == null) continue;
                    assertSame(move, TalkMoves.whenMixed(move), move.name());
                    if (thing) assertSame(Move.LISTEN_A, move);     // what he holds up speaks for itself
                    if (move.kind() == Kind.LISTEN) continue;
                    acted++;
                    if (move.kind() != Kind.SPEAK) continue;
                    assertNotEquals(said, move);
                    said = move;
                }
            }
            assertTrue(thing || acted > 200, "he still acts: " + acted);
        }
        // Further apart nothing changes.
        TalkPart part = new TalkPart(Move.LISTEN_A);
        part.mixed(true);
        part.speak(Move.TALK_HELLO, 0, 80);
        assertSame(Move.TALK_HELLO, part.tick(0, true));
    }

    @Test
    void furtherApartHeMovesAsEver() {
        TalkPart part = new TalkPart(Move.LISTEN_A);
        part.close(true);
        part.speak(Move.TALK_SORRY, 0, 80);
        assertSame(Move.TALK_THANKS, part.tick(0, true));
        part.close(false);
        part.speak(Move.TALK_SORRY, 80, 160);
        assertSame(Move.TALK_SORRY, part.tick(80, true));
    }

    @Test
    void aThingTakenUpWhileListeningBringsTheHandDown() {
        TalkPart part = new TalkPart(Move.LISTEN_B);
        assertSame(Move.LISTEN_B, part.tick(0, true));
        part.thing(true);
        assertSame(Move.LISTEN_A, part.tick(1, true));
        assertNull(part.tick(2, true));
        part.thing(false);
        assertSame(Move.LISTEN_B, part.tick(3, true));
    }

    @Test
    void whatTookOverIsNoticed() {
        TalkPart part = new TalkPart(Move.LISTEN_A);
        assertSame(Move.LISTEN_A, part.tick(0, false));
        assertNull(part.tick(1, true));
        assertNull(part.tick(2, false));                    // something set him idle
        assertNull(part.tick(3, false));
        assertSame(Move.LISTEN_A, part.tick(2 + TalkPart.SOON_TICKS, false));       // he listens again, not at once
        part.speak(Move.TALK_YES, 13, 93);
        assertSame(Move.TALK_YES, part.tick(13, true));
        part.clear();
        part.speak(Move.TALK_YES, 100, 180);                // clear keeps what he said last
        assertSame(Move.TALK_RELIEF, part.tick(100, false));
    }
}
