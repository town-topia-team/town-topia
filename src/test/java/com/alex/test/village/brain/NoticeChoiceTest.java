package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;
import com.alex.test.village.brain.NoticeChoice.Is;
import com.alex.test.village.brain.NoticeChoice.Meeting;
import com.alex.test.village.brain.NoticeChoice.Way;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NoticeChoiceTest {

    private static final UUID PLAYER = new UUID(1, 2);

    private static Way way(ShortMove move) {
        return new Way(move);
    }

    /** {@code times} meetings of one kind; fails when one of the last {@code apart} comes again. */
    private static Map<Way, Integer> run(Meeting meeting, int times, int apart) {
        NoticeChoice choice = NoticeChoice.create();
        Random dice = new Random(5);
        List<Way> shown = new ArrayList<>();
        Map<Way, Integer> count = new HashMap<>();
        for (int i = 0; i < times; i++) {
            Way way = choice.choose(PLAYER, meeting, dice::nextInt);
            assertNotNull(way, meeting.toString());
            assertFalse(shown.subList(Math.max(0, i - apart), i).contains(way), way + " again at " + i);
            shown.add(way);
            count.merge(way, 1, Integer::sum);
        }
        return count;
    }

    @Test
    void aLotOfThemAndNoneAgainSoon() {
        assertTrue(run(Meeting.of(), 4000, 10).size() >= 20, "on its feet");
        assertTrue(run(Meeting.of(Is.SEATED, Is.TABLE), 4000, 8).size() >= 17, "on a chair");
        assertTrue(run(Meeting.of(Is.WALKS), 4000, 9).size() >= 18, "on its way");
    }

    @Test
    void everyGeneralOneIsAsLikelyAsTheOthers() {
        for (Meeting m : new Meeting[]{Meeting.of(), Meeting.of(Is.WALKS)}) {
            Map<Way, Integer> count = run(m, 40_000, 5);
            double each = 40_000.0 / count.size();
            count.forEach((way, times) -> assertEquals(each, times, each * 0.15, way + " in " + m));
        }
    }

    /** 12-27: from 12500 on everybody greeted as if worn out, and the raised mug never came. */
    @Test
    void theEveningIsNotTiredBeforeItIsLate() {
        assertFalse(NoticeChoice.isLate(12_500, false));
        assertFalse(NoticeChoice.isLate(14_499, false));
        assertTrue(NoticeChoice.isLate(14_500, false));
        assertFalse(NoticeChoice.isLate(17_000, true), "with a tankard");
        Map<Way, Integer> tavern = run(Meeting.of(Is.SEATED, Is.TABLE, Is.TOOL, Is.DRINK), 3000, 3);
        assertTrue(tavern.size() >= 9, "kinds " + tavern.size());
        assertTrue(tavern.getOrDefault(way(ShortMove.SEAT_MUG), 0) >= 100, "mugs " + tavern.get(way(ShortMove.SEAT_MUG)));
    }

    /** 12-27: who said good morning at 23400 said it again at sunrise. */
    @Test
    void theGreetingDayBeginsWhenTheVillageGetsUp() {
        long up = WakeTimes.WAKE_TIME;
        assertEquals(Math.floorDiv(NoticeChoice.greetingTime(up), 24_000L), Math.floorDiv(NoticeChoice.greetingTime(24_000 + 12_000), 24_000L));
        assertEquals(Math.floorDiv(NoticeChoice.greetingTime(up - 1), 24_000L) + 1, Math.floorDiv(NoticeChoice.greetingTime(up), 24_000L));
    }

    /** 12-27: a look back, or a nod over a load, used up the big first one. */
    @Test
    void onlyABigOneUsesUpTheBigOne() {
        assertTrue(NoticeChoice.takesABigOne(Meeting.of(Is.FIRST)));
        assertTrue(NoticeChoice.takesABigOne(Meeting.of(Is.FIRST, Is.WALKS)));
        for (Is not : new Is[]{Is.PAST, Is.LOADED, Is.SAD, Is.WEARY, Is.HIT}) assertFalse(NoticeChoice.takesABigOne(Meeting.of(Is.FIRST, not)), "" + not);
    }

    /** 12-27: where few kinds fit, the one of its own came once and never again. */
    @Test
    void itsOwnComesBackWhereFewFit() {
        Map<Way, Integer> guard = run(Meeting.of(Is.TOOL, Is.SWORD, Is.SHIELD), 3000, 0);
        assertTrue(guard.getOrDefault(way(ShortMove.BLADE), 0) > 60, "salutes " + guard);
        Map<Way, Integer> walking = run(Meeting.of(Is.WALKS, Is.TOOL, Is.SWORD, Is.SHIELD), 3000, 0);
        assertTrue(walking.getOrDefault(way(ShortMove.PASS_BLADE), 0) > 60, "salutes on its way " + walking);
    }

    @Test
    void theyDoNotComeRoundInTheSameOrder() {
        NoticeChoice choice = NoticeChoice.create();
        Random dice = new Random(9);
        List<Way> first = new ArrayList<>(), second = new ArrayList<>();
        int size = NoticeChoice.general(Meeting.of(Is.WALKS)).size();
        for (int i = 0; i < size; i++) first.add(choice.choose(PLAYER, Meeting.of(Is.WALKS), dice::nextInt));
        for (int i = 0; i < size; i++) second.add(choice.choose(PLAYER, Meeting.of(Is.WALKS), dice::nextInt));
        assertNotEquals(first, second);
    }

    @Test
    void anotherPlayerHasItsOwnRow() {
        NoticeChoice choice = NoticeChoice.create();
        assertEquals(choice.choose(PLAYER, Meeting.of(), n -> 0), choice.choose(new UUID(3, 4), Meeting.of(), n -> 0));
    }

    @Test
    void everyWayIsReachedAndFitsItsMoment() {
        Set<ShortMove> met = EnumSet.noneOf(ShortMove.class);
        Random random = new Random(1);
        Is[] all = Is.values();
        List<ShortMove> jobs = new ArrayList<>();
        for (ShortMove move : ShortMove.values()) if (move.name().startsWith("JOB_")) jobs.add(move);
        for (int i = 0; i < 60_000; i++) {
            Set<Is> is = EnumSet.noneOf(Is.class);
            for (Is one : all) if (random.nextInt(5) == 0) is.add(one);
            Meeting m = new Meeting(is, random.nextBoolean() ? jobs.get(random.nextInt(jobs.size())) : null);
            boolean tool = m.is(Is.TOOL), shield = m.is(Is.SHIELD);
            List<Way> ways = new ArrayList<>(NoticeChoice.own(m));
            ways.addAll(NoticeChoice.general(m));
            for (Way way : ways) if (way.move() != null) {
                if (m.is(Is.WALKS)) assertEquals(ShortMove.Where.WALKING, way.move().where, way + " " + m);
                else assertTrue(way.move().fits(m.is(Is.SEATED), tool, shield), way + " " + m);
                assertTrue(way.move().handFits(NoticeChoice.right(way, m, random::nextInt), tool, shield), way + " " + m);
                met.add(way.move());
            }
        }
        for (ShortMove move : ShortMove.values()) if (move.greets()) assertTrue(met.contains(move), move + " is never shown");
    }

    @Test
    void whoWasHitOnlyShrinksBackAndWhoIsSadIsNotJolly() {
        Meeting hit = Meeting.of(Is.HIT, Is.FIRST, Is.MORNING, Is.MISSED);
        assertEquals(List.of(way(ShortMove.AWAY)), NoticeChoice.own(hit));
        assertTrue(NoticeChoice.general(hit).isEmpty());
        NoticeChoice choice = NoticeChoice.create();
        for (int i = 0; i < 3; i++) assertEquals(ShortMove.AWAY, choice.choose(PLAYER, hit, n -> 0).move());
        for (Is low : new Is[]{Is.SAD, Is.WEARY}) {
            Meeting sad = Meeting.of(low, Is.FIRST, Is.MISSED);
            Set<Way> ways = new HashSet<>(NoticeChoice.general(sad));
            ways.addAll(NoticeChoice.own(sad));
            for (ShortMove jolly : new ShortMove[]{ShortMove.WIDE, ShortMove.CHEER, ShortMove.CLAP, ShortMove.SIZE, ShortMove.HIGH}) assertFalse(ways.contains(way(jolly)));
            assertFalse(ways.contains(way(null)));
            assertNull(choice.choose(PLAYER, Meeting.of(low, Is.WALKS), n -> 0), "it only looks");
        }
    }

    /** Seen on the walk through the city, 12-25: six of 24 called from afar, two of them in a row. */
    @Test
    void fromAfarNoneComesTwice() {
        NoticeChoice choice = NoticeChoice.create();
        Set<Way> shown = new HashSet<>();
        int size = NoticeChoice.own(Meeting.of(Is.FAR)).size();
        for (int i = 0; i < size; i++) assertTrue(shown.add(choice.choose(PLAYER, Meeting.of(Is.FAR), n -> 0)), "again at " + i);
        assertNull(choice.choose(PLAYER, Meeting.of(Is.FAR), n -> 0), "all were just seen: it waits until the player is near");
        assertNotNull(choice.choose(PLAYER, Meeting.of(), n -> 0));
        assertEquals(List.of(way(ShortMove.FAR)), NoticeChoice.own(Meeting.of(Is.FAR, Is.SAD)));
    }

    @Test
    void goneInAMomentIsAShortOne() {
        for (Is[] is : new Is[][]{{Is.HURRIED}, {Is.HURRIED, Is.SEATED}, {Is.HURRIED, Is.WALKS}, {Is.HURRIED, Is.WALKS, Is.TOOL, Is.SHIELD}}) {
            Meeting m = new Meeting(Meeting.of(is).is(), null, 20);
            List<Way> ways = new ArrayList<>(NoticeChoice.general(m));
            assertFalse(ways.isEmpty(), m.toString());
            ways.addAll(NoticeChoice.own(m));
            for (Way way : ways) assertTrue(way.move() != null && way.move().ticks <= (m.is(Is.WALKS) ? 24 : 40), way + " " + m);
        }
    }

    /** Review of 12-26: both on their way there was time for four of them only. */
    @Test
    void onTheWayItTakesOneThereIsTimeFor() {
        int before = 0;
        for (int ticks = 20; ticks <= 45; ticks += 5) {
            EnumSet<Is> is = EnumSet.of(Is.WALKS);
            if (ticks < 32) is.add(Is.HURRIED);
            Meeting m = new Meeting(is, null, ticks);
            List<Way> ways = NoticeChoice.general(m);
            for (Way way : ways) assertTrue(way.move().ticks <= ticks + 6, way + " in " + ticks);
            assertTrue(ways.size() >= (ticks < 32 ? 4 : 8), ways.size() + " in " + ticks);
            if (ticks < 32) before = ways.size();
        }
        assertTrue(before >= 6, "30 ticks: " + before);
        assertEquals(18, NoticeChoice.general(new Meeting(EnumSet.of(Is.WALKS), null, 45)).size());
    }

    @Test
    void whoIsNewGetsABigOne() {
        for (Is why : new Is[]{Is.FIRST, Is.MISSED}) for (Is where : new Is[]{Is.CLOSE, Is.WALKS}) {
            Set<Way> own = new HashSet<>(NoticeChoice.own(Meeting.of(why, where)));
            for (int seed = 0; seed < 50; seed++)
                assertTrue(own.contains(NoticeChoice.create().choose(PLAYER, Meeting.of(why, where), new Random(seed)::nextInt)), why + " " + where);
        }
    }

    @Test
    void besideThemTheHandAtTheirSideOrNone() {
        for (Way way : NoticeChoice.general(Meeting.of(Is.WALKS, Is.ASIDE, Is.RIGHT, Is.TOOL)))
            assertEquals(ShortMove.Hands.NONE, way.move().hands, way + "");
        assertTrue(NoticeChoice.general(Meeting.of(Is.WALKS, Is.ASIDE, Is.TOOL)).contains(way(ShortMove.PASS_HIGH)), "the left hand is free, and at that side");
    }

    @Test
    void afterThemOnTheSideTheyWentBy() {
        Meeting past = Meeting.of(Is.WALKS, Is.PAST, Is.RIGHT);
        assertEquals(Set.of(way(ShortMove.PASS_AFTER), way(ShortMove.PASS_SHOULDER)), new HashSet<>(NoticeChoice.own(past)));
        assertTrue(NoticeChoice.right(way(ShortMove.PASS_SHOULDER), past, n -> 0));
        assertFalse(NoticeChoice.right(way(ShortMove.PASS_SHOULDER), Meeting.of(Is.WALKS, Is.PAST), n -> 0));
        // A hoe in the right hand: it cannot wave with that one.
        assertEquals(List.of(way(ShortMove.PASS_SHOULDER)), NoticeChoice.own(Meeting.of(Is.WALKS, Is.PAST, Is.RIGHT, Is.TOOL)));
    }

    @Test
    void theArmsFullOnlyTheHeadNods() {
        Meeting loaded = Meeting.of(Is.WALKS, Is.LOADED, Is.WET, Is.MORNING);
        assertEquals(List.of(way(ShortMove.PASS_LOAD)), NoticeChoice.own(loaded));
        assertTrue(NoticeChoice.general(loaded).isEmpty());
    }

    @Test
    void oldFriendsGreetQuietlyMoreOften() {
        Set<ShortMove> quiet = EnumSet.of(ShortMove.NOD, ShortMove.CHIN, ShortMove.TILT, ShortMove.SMALL, ShortMove.HAT, ShortMove.BROW);
        int[] of = new int[2];
        for (int friend = 0; friend < 2; friend++)
            for (Map.Entry<Way, Integer> e : run(friend == 1 ? Meeting.of(Is.FRIEND) : Meeting.of(), 5000, 0).entrySet())
                if (e.getKey().move() != null && quiet.contains(e.getKey().move())) of[friend] += e.getValue();
        assertTrue(of[1] > of[0] * 3 / 2, of[1] + " against " + of[0]);
    }

    @Test
    void whoSitsWithThePlayerToItsSideHoldsNoHandOut() {
        Meeting aside = Meeting.of(Is.SEATED, Is.ASIDE, Is.TABLE);
        assertEquals(Set.of(way(ShortMove.NOD), way(ShortMove.TWICE), way(ShortMove.CHIN), way(ShortMove.TILT)), new HashSet<>(NoticeChoice.general(aside)));
        assertEquals(List.of(way(ShortMove.SEAT_OVER)), NoticeChoice.own(aside));
    }

    @Test
    void theFreeHandGreets() {
        Way hat = way(ShortMove.HAT);
        assertFalse(NoticeChoice.right(hat, Meeting.of(Is.TOOL), n -> 0));
        assertTrue(NoticeChoice.right(hat, Meeting.of(Is.SHIELD), n -> 1));
        assertTrue(NoticeChoice.right(hat, Meeting.of(Is.WALKS, Is.RIGHT), n -> 1), "at the player's side");
        assertFalse(NoticeChoice.right(hat, Meeting.of(Is.WALKS), n -> 0));
        assertTrue(NoticeChoice.right(hat, Meeting.of(), n -> 0));
        assertFalse(NoticeChoice.right(hat, Meeting.of(), n -> 1), "either");
        assertFalse(NoticeChoice.general(Meeting.of(Is.TOOL, Is.SHIELD)).contains(hat), "none free");
    }
}
