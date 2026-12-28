package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.brain.HomeMoments.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A home that is lived in, and children tucked in (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, rounds 8
 * and 9): when the next small thing comes, which one, how long it lasts, and what a household remembers for one night.
 */
class HomeMomentsTest {

    private static final Set<Kind> ALL = EnumSet.allOf(Kind.class);

    /** 12-26: the whole house used to wave good night on one and the same tick. */
    @Test
    void theHouseWavesGoodNightOneAfterAnother() {
        Random r = new Random(26);
        Set<Integer> gaps = new HashSet<>();
        for (int night = 0; night < 500; night++) {
            int[] at = HomeMoments.waveTimes(5, r::nextInt);
            assertEquals(5, at.length);
            assertTrue(at[0] >= HomeMoments.WAVE_FIRST && at[0] <= HomeMoments.WAVE_FIRST + HomeMoments.WAVE_FIRST_MORE);
            for (int i = 1; i < at.length; i++) {
                int gap = at[i] - at[i - 1];
                assertTrue(gap >= HomeMoments.WAVE_NEXT && gap <= HomeMoments.WAVE_NEXT + HomeMoments.WAVE_NEXT_MORE);
                gaps.add(gap);
            }
        }
        assertTrue(gaps.size() > 10, "not always the same pause");
        assertEquals(0, HomeMoments.waveTimes(0, r::nextInt).length);
    }

    /** All of them get to see the one going to bed on the same tick, long after their turns have come. */
    @Test
    void whoeverHadToWaitStillWavesOneAfterAnother() {
        Random r = new Random(27);
        HomeMoments.Farewell farewell = new HomeMoments.Farewell();
        List<Integer> began = new ArrayList<>();
        for (int tick = 0; tick < 200; tick++)
            for (int waver = 0; waver < 4 - began.size(); waver++)
                if (farewell.begin(5000L + tick, r::nextInt)) began.add(tick);
        assertEquals(4, began.size());
        assertEquals(0, began.get(0));
        for (int i = 1; i < 4; i++) assertTrue(began.get(i) - began.get(i - 1) >= HomeMoments.WAVE_NEXT, began.toString());
    }

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    @BeforeEach
    void nobodyRemembersAnything() {
        HomeMoments.forgetAll();
    }

    // -------------------------------------------------------------------------
    // When, and how long
    // -------------------------------------------------------------------------

    @Test
    void theNextOneComesAfterTwentyToFortySeconds() {
        int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE;
        Set<Integer> seen = new HashSet<>();
        for (UUID villager : villagers(50)) {
            for (long n = 0; n < 200; n++) {
                int gap = HomeMoments.nextGap(villager, n);
                assertTrue(gap >= 400 && gap <= 800, "gap " + gap);
                assertEquals(gap, HomeMoments.nextGap(villager, n), "the same roll gives the same gap");
                least = Math.min(least, gap);
                most = Math.max(most, gap);
                seen.add(gap);
            }
        }
        assertEquals(400, HomeMoments.GAP_MIN);
        assertEquals(800, HomeMoments.GAP_MAX);
        assertTrue(least <= 405 && most >= 795, "the whole window is used: " + least + ".." + most);
        assertTrue(seen.size() > 350, "many different gaps: " + seen.size());
    }

    @Test
    void twoVillagersDoNotMoveAsOne() {
        UUID[] ids = villagers(40);
        int same = 0;
        for (int i = 0; i + 1 < ids.length; i += 2) {
            if (HomeMoments.nextGap(ids[i], 7_000) == HomeMoments.nextGap(ids[i + 1], 7_000)) same++;
        }
        assertTrue(same <= 1, "housemates roll their own gaps");
        UUID one = ids[0];
        Set<Integer> gaps = new HashSet<>();
        for (long n = 0; n < 40; n++) gaps.add(HomeMoments.nextGap(one, n));
        assertTrue(gaps.size() > 30, "and one villager a new gap each time");
    }

    @Test
    void readingLastsFifteenToTwentyFiveSeconds() {
        int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE;
        for (UUID villager : villagers(40)) {
            for (long n = 0; n < 100; n++) {
                int ticks = HomeMoments.ticks(Kind.READ, villager, n);
                assertTrue(ticks >= 300 && ticks <= 500, "read " + ticks);
                assertEquals(ticks, HomeMoments.readTicks(villager, n));
                least = Math.min(least, ticks);
                most = Math.max(most, ticks);
            }
        }
        assertTrue(least <= 305 && most >= 495, least + ".." + most);
    }

    @Test
    void warmingAndTheWindowLastAsLongAsTheirClipsWithTheBlendIn() {
        UUID villager = villagers(1)[0];
        assertEquals(BedMoves.HOME_WARM + 8, HomeMoments.WARM_TICKS);
        assertEquals(BedMoves.HOME_WINDOW + 8, HomeMoments.WINDOW_TICKS);
        assertEquals(108, HomeMoments.ticks(Kind.WARM, villager, 3));
        assertEquals(128, HomeMoments.ticks(Kind.WINDOW, villager, 3));
        // What the game itself waits for these two states: the blend in, then the clip.
        assertEquals(HomeMoments.WARM_TICKS, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.HOME_WARM)
                + VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_WARM));
        assertEquals(HomeMoments.WINDOW_TICKS, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.HOME_WINDOW)
                + VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_WINDOW));
    }

    /** Its own quiet move since round 9 (bed_tuck_in, state HOME_TUCK_IN): a home moment, timed as the fire and the window are. */
    @Test
    void bendingOverTheBedLastsAsLongAsItsClipWithTheBlendIn() {
        assertEquals(BedMoves.TUCK_IN + 8, HomeMoments.TUCK_IN_TICKS);
        assertEquals(108, HomeMoments.TUCK_IN_TICKS);
        // What the game itself waits for the state: the blend in, then the clip. No slowing for a sad villager.
        assertEquals(HomeMoments.TUCK_IN_TICKS, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.HOME_TUCK_IN)
                + VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_TUCK_IN));
        assertTrue(VillagerAnimationState.HOME_TUCK_IN.isHomeMoment());
        // Its own clock ends the state only after the adult has straightened up (a safety net, as for the other two).
        assertTrue(VillagerAnimationState.getDuration(VillagerAnimationState.HOME_TUCK_IN) > HomeMoments.TUCK_IN_TICKS);
    }

    @Test
    void nothingBeginsThatBedtimeWouldCutShort() {
        assertEquals(200, HomeMoments.LEAVE_MARGIN, "about 10 seconds");
        // Reading needs no walk: its length and the margin.
        assertTrue(HomeMoments.fits(Kind.READ, 400, 600));
        assertFalse(HomeMoments.fits(Kind.READ, 400, 599));
        // The others walk there and back first.
        int walked = HomeMoments.WARM_TICKS + HomeMoments.WALK_ALLOWANCE + HomeMoments.LEAVE_MARGIN;
        assertTrue(HomeMoments.fits(Kind.WARM, HomeMoments.WARM_TICKS, walked));
        assertFalse(HomeMoments.fits(Kind.WARM, HomeMoments.WARM_TICKS, walked - 1));
        assertFalse(HomeMoments.fits(Kind.WINDOW, HomeMoments.WINDOW_TICKS, walked));
        assertFalse(HomeMoments.fits(Kind.READ, 300, 0), "bedtime is now");
        assertFalse(HomeMoments.fits(Kind.READ, 300, -50), "bedtime has passed");
        for (int i = 0; i < 40; i++) {
            UUID id = new UUID(i, 7);
            int plenty = HomeMoments.tableTicks(id, i, 5000);
            assertTrue(plenty == 320 || plenty == 480, "two or three rounds at the table");
            assertEquals(320, HomeMoments.tableTicks(id, i, 520), "no time for three");
            assertEquals(160, HomeMoments.tableTicks(id, i, 519), "one round before bed");
            assertEquals(160, HomeMoments.tableTicks(id, i, 360));
            assertEquals(0, HomeMoments.tableTicks(id, i, 359));
        }
        int tuck = HomeMoments.TUCK_IN_TICKS;
        assertTrue(HomeMoments.tuckInFits(tuck, tuck + HomeMoments.WALK_ALLOWANCE + HomeMoments.LEAVE_MARGIN));
        assertFalse(HomeMoments.tuckInFits(tuck, tuck + HomeMoments.WALK_ALLOWANCE + HomeMoments.LEAVE_MARGIN - 1));
    }

    // -------------------------------------------------------------------------
    // Which one: equal chances, shuffled rounds
    // -------------------------------------------------------------------------

    /** 12-25: the child was in bed before the grown-up's first pause was over, so no story was ever told. */
    @Test
    void aStoryOutOfTurnIsToldOnceAndCountsForTheRound() {
        HomeMoments.Round round = new HomeMoments.Round(villagers(1)[0], 12);
        assertFalse(round.toldStory());
        round.tellStory();
        assertTrue(round.toldStory());
        assertEquals(Kind.STORY, round.last());
        for (int i = 1; i < ALL.size(); i++) assertNotEquals(Kind.STORY, round.next(ALL), "again in the same round");
        HomeMoments.Round other = new HomeMoments.Round(villagers(1)[0], 12);
        while (other.next(ALL) != Kind.STORY) assertFalse(other.toldStory());
        assertTrue(other.toldStory(), "in its turn counts too");
    }

    @Test
    void aRoundGoesThroughEveryKindBeforeOneRepeats() {
        for (UUID villager : villagers(60)) {
            HomeMoments.Round round = new HomeMoments.Round(villager, 12);
            Kind last = null;
            for (int r = 0; r < 20; r++) {
                Set<Kind> inRound = EnumSet.noneOf(Kind.class);
                for (int i = 0; i < ALL.size(); i++) {
                    Kind kind = round.next(ALL);
                    assertNotEquals(last, kind, "never the same twice in a row, across rounds either");
                    assertTrue(inRound.add(kind), "round " + r + " repeats " + kind);
                    last = kind;
                }
                assertEquals(ALL, inRound);
            }
        }
    }

    @Test
    void everyKindIsAsLikelyAsTheOthers() {
        Map<Kind, Integer> first = new EnumMap<>(Kind.class), all = new EnumMap<>(Kind.class);
        Set<List<Kind>> orders = new HashSet<>();
        UUID[] ids = villagers(900);
        for (UUID villager : ids) {
            HomeMoments.Round round = new HomeMoments.Round(villager, 3);
            List<Kind> order = new ArrayList<>();
            for (int i = 0; i < ALL.size(); i++) {
                Kind kind = round.next(ALL);
                order.add(kind);
                all.merge(kind, 1, Integer::sum);
            }
            first.merge(order.get(0), 1, Integer::sum);
            orders.add(order);
        }
        for (Kind kind : Kind.values()) {
            assertEquals(ids.length, all.get(kind), "one of each a round");
            int n = first.get(kind);
            assertTrue(n > 75 && n < 155, kind + " opens " + n + " of 900 rounds");
        }
        assertTrue(orders.size() > 850, "hardly two villagers alike: " + orders.size());
    }

    @Test
    void theOrderChangesFromNightToNightAndStaysTheSameWithinOne() {
        UUID villager = villagers(1)[0];
        Set<List<Kind>> orders = new HashSet<>();
        for (long day = 0; day < 40; day++) {
            List<Kind> a = new ArrayList<>(), b = new ArrayList<>();
            HomeMoments.Round one = new HomeMoments.Round(villager, day), again = new HomeMoments.Round(villager, day);
            for (int i = 0; i < 6; i++) {
                a.add(one.next(ALL));
                b.add(again.next(ALL));
            }
            assertEquals(a, b, "the same night gives the same order");
            orders.add(a);
        }
        assertTrue(orders.size() >= 6, "not the same order every night: " + orders.size());
    }

    @Test
    void withTwoKindsTheyTakeTurnsAndWithOneItComesEveryTime() {
        for (UUID villager : villagers(30)) {
            Set<Kind> two = EnumSet.of(Kind.WARM, Kind.WINDOW);
            HomeMoments.Round round = new HomeMoments.Round(villager, 5);
            Kind last = null;
            int warm = 0;
            for (int i = 0; i < 40; i++) {
                Kind kind = round.next(two);
                assertTrue(two.contains(kind));
                assertNotEquals(last, kind);
                if (kind == Kind.WARM) warm++;
                last = kind;
            }
            assertEquals(20, warm);

            HomeMoments.Round alone = new HomeMoments.Round(villager, 5);
            for (int i = 0; i < 5; i++) assertSame(Kind.READ, alone.next(EnumSet.of(Kind.READ)));
        }
    }

    @Test
    void aHouseWithNothingGivesNothing() {
        HomeMoments.Round round = new HomeMoments.Round(villagers(1)[0], 5);
        assertNull(round.next(EnumSet.noneOf(Kind.class)));
        assertNull(round.next(Set.of()));
        // and asking in vain uses nothing up
        Set<Kind> inRound = EnumSet.noneOf(Kind.class);
        for (int i = 0; i < ALL.size(); i++) inRound.add(round.next(ALL));
        assertEquals(ALL, inRound);
    }

    @Test
    void aKindThatCannotBeDoneRightNowKeepsItsTurn() {
        Set<Kind> three = EnumSet.of(Kind.READ, Kind.WARM, Kind.WINDOW);
        for (UUID villager : villagers(80)) {
            HomeMoments.Round round = new HomeMoments.Round(villager, 9);
            Kind first = round.next(three);
            // One of the two that are left is busy (its tile is taken): the other one comes ...
            List<Kind> rest = new ArrayList<>(three);
            rest.remove(first);
            Kind busy = rest.get(0), free = rest.get(1);
            assertSame(free, round.next(EnumSet.of(first, free)));
            // ... and the busy one right after, before anything repeats.
            assertSame(busy, round.next(three));
            // The next round does not open with what was done last.
            assertNotEquals(busy, round.next(three));
        }
    }

    @Test
    void neverTwiceInARowWhateverTheHouseAllowsFromOneTimeToTheNext() {
        Random random = new Random(8);
        List<Set<Kind>> choices = new ArrayList<>();
        for (Kind a : Kind.values()) {
            choices.add(EnumSet.of(a));
            for (Kind b : Kind.values()) if (a != b) choices.add(EnumSet.of(a, b));
        }
        choices.add(ALL);
        for (UUID villager : villagers(40)) {
            HomeMoments.Round round = new HomeMoments.Round(villager, 2);
            Kind last = null;
            for (int i = 0; i < 200; i++) {
                Set<Kind> allowed = choices.get(random.nextInt(choices.size()));
                Kind kind = round.next(allowed);
                assertTrue(allowed.contains(kind));
                if (allowed.size() > 1) assertNotEquals(last, kind, "step " + i + " of " + allowed);
                last = kind;
            }
        }
    }

    @Test
    void theFirstMomentWaitsAGapAndSoDoesEveryNextOne() {
        for (UUID villager : villagers(30)) {
            HomeMoments.Round round = new HomeMoments.Round(villager, 4);
            long sat = 50_000;
            assertFalse(round.due(sat), "not the moment it sits down");
            int first = HomeMoments.nextGap(villager, sat);
            assertFalse(round.due(sat + first - 1));
            assertTrue(round.due(sat + first));
            assertTrue(round.due(sat + first + 300), "still due while a chat keeps it busy");
            // It ended one (or found nothing to do) 150 ticks later: the next pause starts there.
            long ended = sat + first + 150;
            round.rest(ended);
            int next = HomeMoments.nextGap(villager, ended);
            assertFalse(round.due(ended));
            assertFalse(round.due(ended + next - 1));
            assertTrue(round.due(ended + next));
            assertTrue(next >= HomeMoments.GAP_MIN && next <= HomeMoments.GAP_MAX);
        }
    }

    @Test
    void tonightsRoundIsKeptAndTomorrowStartsAFreshOne() {
        UUID villager = villagers(1)[0];
        HomeMoments.Round tonight = HomeMoments.round(villager, 20);
        assertSame(tonight, HomeMoments.round(villager, 20), "a chat or a meal in between does not start the round again");
        assertNotEquals(tonight, HomeMoments.round(villager, 21));
        assertNotEquals(HomeMoments.round(villager, 21), HomeMoments.round(villagers(2)[1], 21));
    }

    // -------------------------------------------------------------------------
    // Good night
    // -------------------------------------------------------------------------

    @Test
    void aHousemateIsWavedGoodNightOnceANight() {
        UUID[] ids = villagers(3);
        assertTrue(HomeMoments.firstGoodNight(ids[0], ids[1], 30));
        assertFalse(HomeMoments.firstGoodNight(ids[0], ids[1], 30), "it got up again and goes to bed a second time");
        assertTrue(HomeMoments.firstGoodNight(ids[2], ids[1], 30), "another housemate waves too");
        assertTrue(HomeMoments.firstGoodNight(ids[0], ids[2], 30), "and the next one to go is waved to as well");
        assertTrue(HomeMoments.firstGoodNight(ids[1], ids[0], 30), "the other way round is another wave");
        assertTrue(HomeMoments.firstGoodNight(ids[0], ids[1], 31), "the next night again");
        assertFalse(HomeMoments.firstGoodNight(ids[0], ids[1], 31));
    }

    @Test
    void oldNightsAreForgotten() {
        UUID[] ids = villagers(40);
        for (long day = 0; day < 30; day++) {
            for (UUID a : ids) for (UUID b : ids) if (a != b) HomeMoments.firstGoodNight(a, b, day);
            for (UUID child : ids) HomeMoments.takeTuckIn(child, ids[0], day, day * 24_000);
            for (UUID villager : ids) HomeMoments.round(villager, day);
        }
        assertTrue(HomeMoments.remembered() <= 3 * (40 * 39 + 40 + 40), "kept: " + HomeMoments.remembered());
        assertFalse(HomeMoments.firstGoodNight(ids[0], ids[1], 29), "tonight's are still known");
    }

    // -------------------------------------------------------------------------
    // Tucking a child in
    // -------------------------------------------------------------------------

    @Test
    void oneAdultForOneChild() {
        UUID[] ids = villagers(4);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_000));
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, 1_000));
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_001));
        assertFalse(HomeMoments.takeTuckIn(child, father, 8, 1_001), "never two adults for one child");
        assertFalse(HomeMoments.takeTuckIn(child, mother, 8, 1_002), "nor the same one twice");
        assertTrue(HomeMoments.takeTuckIn(ids[3], father, 8, 1_001), "another child is another matter");
    }

    @Test
    void onceAChildANight() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, 1_000));
        HomeMoments.tuckedIn(child, mother, 8);
        for (long now = 1_000; now < 12_000; now += 500) {
            assertFalse(HomeMoments.tuckInOpen(child, 8, now));
            assertFalse(HomeMoments.takeTuckIn(child, father, 8, now));
        }
        // Giving up afterwards (she was interrupted while bent over the bed) does not open it again.
        HomeMoments.gaveUpTuckIn(child, mother, 8, 1_100);
        assertFalse(HomeMoments.tuckInOpen(child, 8, 5_000));
        assertTrue(HomeMoments.takeTuckIn(child, father, 9, 25_000), "the next night it is tucked in again");
    }

    @Test
    void anAdultWhoIsCalledAwayOnTheWayLeavesItToWhoeverIsFreeLater() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, 1_000));
        HomeMoments.gaveUpTuckIn(child, mother, 8, 1_050);
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_051), "not at once: whatever was in the way is still there");
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_050 + HomeMoments.TUCK_RETRY - 1));
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_050 + HomeMoments.TUCK_RETRY));
        assertTrue(HomeMoments.takeTuckIn(child, father, 8, 1_050 + HomeMoments.TUCK_RETRY));
        HomeMoments.gaveUpTuckIn(child, father, 8, 2_000);
        assertEquals(2, HomeMoments.TUCK_TRIES);
        assertFalse(HomeMoments.tuckInOpen(child, 8, 9_000), "two tries a night, then it is left");
        assertFalse(HomeMoments.takeTuckIn(child, mother, 8, 9_000));
    }

    @Test
    void onlyWhoIsOnTheWayCanGiveUpOrFinish() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, 1_000));
        HomeMoments.gaveUpTuckIn(child, father, 8, 1_010);
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_010 + HomeMoments.TUCK_RETRY), "she is still on her way");
        HomeMoments.tuckedIn(child, father, 8);
        HomeMoments.gaveUpTuckIn(child, mother, 8, 1_020);
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_020 + HomeMoments.TUCK_RETRY), "his 'done' did not count");
        HomeMoments.gaveUpTuckIn(child, mother, 9, 1_030);
        HomeMoments.tuckedIn(villagers(4)[3], mother, 8);
    }

    @Test
    void anAdultThatNeverSaysHowItEndedDoesNotHoldTheChildForGood() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, 1_000));
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_000 + HomeMoments.TUCK_HOLD_MAX));
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_001 + HomeMoments.TUCK_HOLD_MAX));
        assertTrue(HomeMoments.takeTuckIn(child, father, 8, 1_001 + HomeMoments.TUCK_HOLD_MAX));
        assertTrue(HomeMoments.TUCK_HOLD_MAX >= HomeMoments.WALK_MAX + HomeMoments.TUCK_IN_TICKS + 40,
                "longer than the longest walk, the last step onto the tile and the bend");
    }

    /**
     * The tuck-in is made for the two tiles beside the pillow. Where neither is free the adult does not set off, and
     * that look is one of the night's two tries: a bed whose pillow can never be reached is not looked at all evening.
     */
    @Test
    void aBedNobodyCanStandBesideIsLookedAtTwiceANightAndThenLeft() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_000));
        HomeMoments.noPlaceForTuckIn(child, 8, 1_000);
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_001), "not looked at again at once");
        assertFalse(HomeMoments.tuckInOpen(child, 8, 1_000 + HomeMoments.TUCK_RETRY - 1));
        assertFalse(HomeMoments.takeTuckIn(child, mother, 8, 1_040), "nor does anybody set off meanwhile");
        // A look that comes too early changes nothing: it is neither a try nor a new wait.
        HomeMoments.noPlaceForTuckIn(child, 8, 1_040);
        assertTrue(HomeMoments.tuckInOpen(child, 8, 1_000 + HomeMoments.TUCK_RETRY), "the second look, 200 ticks later");
        HomeMoments.noPlaceForTuckIn(child, 8, 1_000 + HomeMoments.TUCK_RETRY);
        for (long now = 1_000; now < 14_000; now += 40) {
            assertFalse(HomeMoments.tuckInOpen(child, 8, now), "two looks a night, then the bed is left: " + now);
            assertFalse(HomeMoments.takeTuckIn(child, father, 8, now));
        }
        assertTrue(HomeMoments.tuckInOpen(child, 9, 25_000), "the next night it is looked at again");
    }

    /** A tile that was only taken for a moment: the second look finds it free and the child is tucked in after all. */
    @Test
    void aTileTakenForAMomentGetsItsSecondChance() {
        UUID[] ids = villagers(3);
        UUID child = ids[0], mother = ids[1], father = ids[2];
        HomeMoments.noPlaceForTuckIn(child, 8, 1_000);
        long later = 1_000 + HomeMoments.TUCK_RETRY;
        assertTrue(HomeMoments.takeTuckIn(child, mother, 8, later), "the second and last try of the night");
        HomeMoments.tuckedIn(child, mother, 8);
        assertFalse(HomeMoments.tuckInOpen(child, 8, later + 5_000), "tucked in");
        // And one that set off first and found the tile taken on arrival: one try left, for a look or a walk.
        UUID other = villagers(4)[3];
        assertTrue(HomeMoments.takeTuckIn(other, father, 8, 1_000));
        HomeMoments.gaveUpTuckIn(other, father, 8, 1_100);
        HomeMoments.noPlaceForTuckIn(other, 8, 1_100 + HomeMoments.TUCK_RETRY);
        assertFalse(HomeMoments.tuckInOpen(other, 8, 9_000), "a walk given up and a look without a place: both tries used");
        // A child somebody is on the way to is left alone by a look.
        UUID third = new UUID(77L, 78L);
        assertTrue(HomeMoments.takeTuckIn(third, mother, 8, 1_000));
        HomeMoments.noPlaceForTuckIn(third, 8, 1_010);
        HomeMoments.tuckedIn(third, mother, 8);
        assertFalse(HomeMoments.tuckInOpen(third, 8, 9_000), "her tuck-in still counted");
        assertEquals(2, HomeMoments.TUCK_TRIES);
        assertEquals(200, HomeMoments.TUCK_RETRY);
    }

    // -------------------------------------------------------------------------
    // Where: windows in the outer wall, the tiles beside a bed, the last step onto a tile
    // -------------------------------------------------------------------------

    /** A room of 3 x 3 floor tiles at y 64 (x 0..2, z 0..2), a second room of the same house behind a wall at x 4..6. */
    private static boolean floor(int x, int y, int z) {
        return y == 64 && z >= 0 && z <= 2 && (x >= 0 && x <= 2 || x >= 4 && x <= 6);
    }

    @Test
    void aWindowIsGlassInTheOuterWall() {
        // From the tile (0, 64, 1) looking west: the wall at x -1, outside behind it.
        assertTrue(HomeMoments.inOuterWall(0, 64, 1, -1, 0, HomeMomentsTest::floor));
        assertTrue(HomeMoments.inOuterWall(1, 64, 0, 0, -1, HomeMomentsTest::floor));
        // Looking east from (2, 64, 1): the wall at x 3 parts two rooms of this house. No window to look out of.
        assertFalse(HomeMoments.inOuterWall(2, 64, 1, 1, 0, HomeMomentsTest::floor));
        // Glass standing in the room itself (floor on its own column): a showcase, not a window.
        assertFalse(HomeMoments.inOuterWall(0, 64, 1, 1, 0, HomeMomentsTest::floor));
        // The house's floor one step up or down behind the glass still is inside the house.
        assertFalse(HomeMoments.inOuterWall(2, 65, 1, 1, 0, HomeMomentsTest::floor));
        assertFalse(HomeMoments.inOuterWall(2, 63, 1, 1, 0, HomeMomentsTest::floor));
        assertTrue(HomeMoments.inOuterWall(2, 67, 1, 1, 0, HomeMomentsTest::floor), "a floor well below is another storey");
    }

    /** Since round 9 only the two tiles beside the pillow: the tuck-in clip is made for standing there, square to the bed. */
    @Test
    void anAdultStandsBesideTheChildsPillowAndNowhereElse() {
        // A bed whose head lies north of its foot (the step from foot to head is 0, -1): offsets from the head block.
        assertArrayEquals(new int[][] {{1, 0}, {-1, 0}}, HomeMoments.bedsideTiles(0, -1));
        assertArrayEquals(new int[][] {{-1, 0}, {1, 0}}, HomeMoments.bedsideTiles(0, 1));
        assertArrayEquals(new int[][] {{0, 1}, {0, -1}}, HomeMoments.bedsideTiles(1, 0));
        assertArrayEquals(new int[][] {{0, -1}, {0, 1}}, HomeMoments.bedsideTiles(-1, 0));
        for (int[] step : new int[][] {{0, -1}, {0, 1}, {1, 0}, {-1, 0}}) {
            int[][] tiles = HomeMoments.bedsideTiles(step[0], step[1]);
            assertEquals(2, tiles.length, "one on each side of the pillow");
            for (int[] tile : tiles) {
                assertEquals(1, Math.abs(tile[0]) + Math.abs(tile[1]), "shares a side with the pillow block");
                assertEquals(0, tile[0] * step[0] + tile[1] * step[1], "level with the pillow: not past it, not beside the legs");
                // The same tile the hop into bed calls beside the pillow half (BedMoves.tile), so "square to the bed"
                // is the step from the tile to the pillow block.
                assertSame(BedMoves.Tile.SIDE_HEAD, BedMoves.tile(0, 0, step[0], step[1], tile[0], tile[1]));
                assertArrayEquals(new int[] {-tile[0], -tile[1]}, BedMoves.towardBed(0, 0, step[0], step[1], tile[0], tile[1]));
            }
            assertFalse(tiles[0][0] == tiles[1][0] && tiles[0][1] == tiles[1][1], "two different tiles");
        }
    }

    @Test
    void theLastStepOntoATileNeverBrushesSomethingThatHurts() {
        double half = 0.3;
        HomeMoments.Tiles all = (x, z) -> true;
        // Standing on the tile already, or straight beside it.
        assertTrue(HomeMoments.stepIsSafe(5.4, 5.6, 5, 5, half, (x, z) -> x == 5 && z == 5));
        assertTrue(HomeMoments.stepIsSafe(4.5, 5.5, 5, 5, half, (x, z) -> z == 5 && (x == 4 || x == 5)));
        // The tile it stands on, or the one it goes to, hurts (it was pushed onto a fire): no.
        assertFalse(HomeMoments.stepIsSafe(4.5, 5.5, 5, 5, half, (x, z) -> x != 4));
        assertFalse(HomeMoments.stepIsSafe(4.5, 5.5, 5, 5, half, (x, z) -> x != 5));
        // From a corner the body brushes both tiles beside its line: a campfire in either, no.
        assertTrue(HomeMoments.stepIsSafe(4.5, 4.5, 5, 5, half, all));
        assertFalse(HomeMoments.stepIsSafe(4.5, 4.5, 5, 5, half, (x, z) -> !(x == 4 && z == 5)));
        assertFalse(HomeMoments.stepIsSafe(4.5, 4.5, 5, 5, half, (x, z) -> !(x == 5 && z == 4)));
        // A fire beside the way that the body does not reach is no matter: along z 5.5 it spans z 5.2 to 5.8.
        assertTrue(HomeMoments.stepIsSafe(3.6, 5.5, 5, 5, half, (x, z) -> z == 5));
        // Off the middle of its tile, towards the next row, the body reaches into that row.
        assertFalse(HomeMoments.stepIsSafe(3.6, 5.75, 5, 5, half, (x, z) -> z == 5));
        // Pressed against the thing beside it (the body ends exactly on the line between two tiles) is not in it.
        assertTrue(HomeMoments.stepIsSafe(4.7, 5.5, 4, 5, half, (x, z) -> x == 4));
        // Further than two blocks from the tile's middle: the walk did not get there.
        assertEquals(2.0, HomeMoments.LAST_STEP_MAX, 1e-9);
        assertTrue(HomeMoments.stepIsSafe(3.6, 5.5, 5, 5, half, all));
        assertFalse(HomeMoments.stepIsSafe(3.4, 5.5, 5, 5, half, all));
        assertFalse(HomeMoments.stepIsSafe(5.5, 7.6, 5, 5, half, all));
    }
}
