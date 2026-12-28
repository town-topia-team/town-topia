package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A reader in the library: which book, which moves in what order, and that the shortest evening still teaches enough. */
class LibraryMovesTest {

    /** 25 awards (ReadingLedger): 0.5 intelligence. */
    private static final int ENOUGH = 25 * ReadingLedger.TICKS_PER_AWARD;

    /** Every move of a reader who has {@code ticks} for it, calm reading and the settling left out. */
    private static List<VillagerAnimationState> moves(BookReader reader, int ticks) {
        List<VillagerAnimationState> moves = new ArrayList<>();
        reader.begin(true);
        for (int left = ticks; left > 0; left--) {
            VillagerAnimationState now = reader.tick(left);
            if (now != null && !LibraryMoves.isCalm(now) && now != LIB_SETTLE) moves.add(now);
        }
        return moves;
    }

    @Test
    void everyKindOfBookIsEquallyLikely() {
        int[] count = new int[LibraryMoves.Kind.values().length];
        for (int i = 0; i < 6_000; i++) count[LibraryMoves.kindOf(new UUID(i * 77_191L, i), i % 40).ordinal()]++;
        for (int c : count) assertEquals(1_000, c, 130);
        UUID one = new UUID(5, 6);
        HashSet<LibraryMoves.Kind> seen = new HashSet<>();
        for (long day = 0; day < 60; day++) seen.add(LibraryMoves.kindOf(one, day));
        assertEquals(6, seen.size(), "the same villager reads other things on other nights");
        assertEquals(LibraryMoves.kindOf(one, 3), LibraryMoves.kindOf(new UUID(5, 6), 3));
    }

    @Test
    void theGeneralMovesComeInRoundsAndAreEquallyLikely() {
        Map<VillagerAnimationState, Integer> all = new EnumMap<>(VillagerAnimationState.class);
        for (int seed = 0; seed < 400; seed++) {
            LibraryMoves.Kind kind = LibraryMoves.Kind.values()[seed % 6];
            List<VillagerAnimationState> moves = moves(new BookReader(seed, kind, seed % 2 == 0), 16_000);
            for (int i = 1; i < moves.size(); i++) assertNotEquals(moves.get(i - 1), moves.get(i), "twice running");
            List<VillagerAnimationState> general = moves.stream().filter(m -> m != kind.act()).toList();
            assertTrue(LibraryMoves.GENERAL.containsAll(general));
            for (int i = 1; i < general.size(); i++) assertNotEquals(general.get(i - 1), general.get(i));
            for (int whole = LibraryMoves.GENERAL.size(), round = 0; round + whole <= general.size(); round += whole)
                assertEquals(whole, new HashSet<>(general.subList(round, round + whole)).size(), "one came again before the others had a turn");
            // the short visits see only the first ones: these have to be fair too
            general.stream().limit(2).forEach(m -> all.merge(m, 1, Integer::sum));
        }
        for (VillagerAnimationState move : LibraryMoves.GENERAL) assertEquals(100, all.get(move), 40, move.name());
    }

    @Test
    void withoutABookOfItsOwnItOnlyMakesQuietMoves() {
        List<VillagerAnimationState> moves = moves(new BookReader(3, null, true), 6_000);
        assertTrue(moves.size() > 10);
        assertTrue(LibraryMoves.QUIET.containsAll(moves));
    }

    @Test
    void itReadsOnePageOrTwoBetweenTheMovesHalfAndHalf() {
        int[] pages = new int[2];
        for (int seed = 0; seed < 60; seed++) {
            BookReader reader = new BookReader(seed, LibraryMoves.Kind.values()[seed % 6], true);
            reader.begin(true);
            int calmAt = -1;
            for (int t = 0; t < 3_000; t++) {
                VillagerAnimationState now = reader.tick(3_000);
                if (now != null && LibraryMoves.isCalm(now)) calmAt = t;
                else if (now != null && calmAt >= 0) {
                    // One page or two of the clip, its blend in before that; then the next goes on from the reading pose.
                    int stretch = t - calmAt, blend = stretch % LibraryMoves.PAGE;
                    assertTrue(stretch / LibraryMoves.PAGE == 1 || stretch / LibraryMoves.PAGE == 2, "calm reading for " + stretch);
                    assertTrue(blend == LibraryMoves.JOIN, "calm reading for " + stretch);
                    pages[stretch / LibraryMoves.PAGE - 1]++;
                }
            }
        }
        assertEquals(pages[0], pages[1], (pages[0] + pages[1]) * 0.06, "one page as often as two");
    }

    /** Every stretch goes on with the half of the clip where the last one stopped, whatever comes between them. */
    @Test
    void thePageIsTurnedEveryOtherTime() {
        int[] first = new int[2];
        for (int seed = 0; seed < 400; seed++) {
            BookReader reader = new BookReader(new java.util.Random(seed).nextLong(), LibraryMoves.Kind.values()[seed % 6], true);
            java.util.Random pages = new java.util.Random(seed);
            reader.paces(new BookReader.Pace() {
                @Override public boolean mayReact() { return true; }
                @Override public boolean mayBegin(VillagerAnimationState move, int read) { return read >= 4 || pages.nextInt(3) == 0; }
            });
            reader.begin(true);
            List<Integer> halves = new ArrayList<>();
            for (int t = 0; t < 6_000; t++) {
                reader.tick(6_000);
                if (!LibraryMoves.isCalm(reader.move()) || Math.floorMod(reader.inClip(), LibraryMoves.PAGE) != 1 || reader.inClip() < 0) continue;
                halves.add((reader.inClip() / LibraryMoves.PAGE + (reader.move() == LIB_CALM_LATE ? 1 : 0)) % 2);
            }
            assertTrue(halves.size() > 20);
            for (int i = 1; i < halves.size(); i++) assertNotEquals(halves.get(i - 1), halves.get(i), "seed " + seed + ", page " + i);
            first[halves.get(0)]++;
        }
        assertEquals(200, first[0], 40, "as often the one half first as the other");
    }

    /** Every list of states treats a small move as it does the other moves of a reader. */
    @Test
    void theSmallMovesAreKnownWhereverTheOthersAre() throws Exception {
        for (var asks : VillagerAnimationState.class.getMethods()) {
            if (asks.getParameterCount() > 0 || asks.getReturnType() != boolean.class || java.lang.reflect.Modifier.isStatic(asks.getModifiers())) continue;
            for (VillagerAnimationState small : List.of(LIB_LINE, LIB_SHIFT, LIB_ROUND)) assertEquals(asks.invoke(LIB_THINK), asks.invoke(small), asks.getName() + " " + small);
        }
        for (VillagerAnimationState small : List.of(LIB_LINE, LIB_SHIFT, LIB_ROUND)) assertEquals("library", small.propJob());
    }

    /** The long way to a chair beside another one, there and back: only where the visit is long enough for it. */
    @Test
    void aLongWalkToAChairStillLeavesTimeToRead() {
        int far = 0;
        for (LibraryMoves.Kind kind : LibraryMoves.Kind.values()) for (boolean high : new boolean[]{true, false})
            for (int stay = EveningSchedule.LIBRARY_STAY_MIN; stay <= EveningSchedule.LIBRARY_STAY_MAX; stay += 20) for (int walk = 20; walk <= 400; walk += 20) {
                if (!BookReader.hasTimeFor(stay - LibraryMoves.fetchTicks(1, false, high), walk, high)) continue;
                far = Math.max(far, walk);
                for (int seed = 0; seed < 5; seed++) {
                    int[] got = visit(stay, seed, kind, true, high, walk, false);
                    assertTrue(got[0] >= ENOUGH && got[1] <= 1, kind + ", stay " + stay + ", walk " + walk + ": " + got[0] + ", " + got[1]);
                }
            }
        assertTrue(far >= 200, "in a long visit it may walk far: " + far);
        assertFalse(BookReader.hasTimeFor(EveningSchedule.LIBRARY_STAY_MIN - LibraryMoves.fetchTicks(1, false, true), 300, true));
    }

    /** Who came to sit and look round: settled once, and the look round the room is its first move, where there is time for it. */
    @Test
    void whoLooksRoundSettlesOnceAndIsAtEaseFirst() {
        for (int seed = 0; seed < 120; seed++) {
            LibraryMoves.Kind kind = LibraryMoves.Kind.values()[seed % 6];
            BookReader reader = new BookReader(seed, kind, true);
            reader.beginsAtEase();
            reader.begin(true);
            List<VillagerAnimationState> began = new ArrayList<>();
            for (int left = 4_000; left > 0; left--) {
                VillagerAnimationState now = reader.tick(left);
                if (now != null) began.add(now);
            }
            assertEquals(LIB_SETTLE, began.get(0));
            assertEquals(LIB_EASY, began.get(2));
            assertTrue(LibraryMoves.isCalm(began.get(1)) && LibraryMoves.isCalm(began.get(3)));
            assertEquals(1, began.stream().filter(m -> m == LIB_SETTLE).count());
            assertEquals(1, reader.acts(), kind.name());
            // the shortest visit
            for (boolean seated : new boolean[]{true, false}) for (boolean high : new boolean[]{true, false}) {
                int[] got = visit(EveningSchedule.LIBRARY_STAY_MIN, seed, kind, seated, high, seated ? 80 : 0, true);
                assertTrue(got[0] >= ENOUGH && got[1] <= 1, kind + " " + got[0] + " " + got[1]);
            }
        }
    }

    /** It may not laugh now: another move comes instead, and the laugh later. */
    @Test
    void anotherMoveTakesThePlaceOfALaughThatMayNotBe() {
        for (int seed = 0; seed < 60; seed++) {
            BookReader reader = new BookReader(seed, LibraryMoves.Kind.FUNNY, seed % 2 == 0);
            boolean[] may = {false};
            reader.paces(new BookReader.Pace() {
                @Override public boolean mayReact() { return may[0]; }
                @Override public boolean mayBegin(VillagerAnimationState move, int pages) { return true; }
            });
            List<VillagerAnimationState> moves = moves(reader, 3_000);
            assertTrue(moves.size() >= 5 && LibraryMoves.GENERAL.containsAll(moves), "seed " + seed + ": " + moves);
            for (int i = 1; i < moves.size(); i++) assertNotEquals(moves.get(i - 1), moves.get(i));
            may[0] = true;
            assertTrue(moves(reader, 1_500).contains(LIB_FUNNY), "seed " + seed);
        }
    }

    /** One whole evening as LibraryActivity spends it, from the shelf to the book back in it. */
    private static int[] visit(int stay, long seed, LibraryMoves.Kind kind, boolean seated, boolean high, int walk, boolean atEase) {
        int at = LibraryMoves.fetchTicks(1, false, high) + walk;
        BookReader reader = new BookReader(seed, kind, seated);
        if (atEase) reader.beginsAtEase();
        reader.begin(true);
        int paid = 0;
        while (true) {
            int left = stay - at - LibraryMoves.finishTicks(walk, seated, high);
            if (left <= 0) break;
            reader.tick(left);
            if (reader.move().isReadingPose()) paid++;
            at++;
        }
        assertTrue(at + LibraryMoves.finishTicks(walk, seated, high) <= stay);
        return new int[]{paid, reader.acts()};
    }

    @Test
    void theShortestVisitTeachesHalfAPointAndHasTheBooksOwnMoveOnceAtMost() {
        for (int seed = 0; seed < 600; seed++) {
            for (boolean seated : new boolean[]{true, false}) for (boolean high : new boolean[]{true, false}) {
                LibraryMoves.Kind kind = LibraryMoves.Kind.values()[seed % 6];
                int[] got = visit(EveningSchedule.LIBRARY_STAY_MIN, seed, kind, seated, high, seated ? 80 : 0, false);
                assertTrue(got[0] >= ENOUGH, "paid " + got[0]);
                assertTrue(got[1] <= 1, kind + ", seated " + seated);
            }
        }
    }

    @Test
    void movesThatMeetInOnePoseAreJoinedAtOnce() {
        int calm = LibraryMoves.ticks(LIB_CALM, true);
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_FUNNY, LIB_CALM, true, 2, 2 + calm));
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_FUNNY, LIB_CALM, true, 2, 2 + 3 * calm));
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_FUNNY, LIB_CALM, true, 2, 2 + calm / 2), "the clip is in the reading pose at its half");
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_FUNNY, LIB_CALM_LATE, true, 2, 2 + calm / 2));
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_CALM_LATE, LIB_SAD, true, 2, 2 + LibraryMoves.ticks(LIB_SAD, true)));
        assertEquals(LibraryMoves.JOIN, LibraryMoves.blendInto(LIB_CALM, LIB_SAD, true, 2, 2 + LibraryMoves.ticks(LIB_SAD, true)));
        assertEquals(LibraryMoves.BLEND, LibraryMoves.blendInto(LIB_FUNNY, LIB_CALM, true, 2, 70), "in the middle of a round");
        assertEquals(LibraryMoves.BLEND, LibraryMoves.blendInto(LIB_SETTLE, LIB_CARRY, true, 8, 48));
        assertEquals(LibraryMoves.BLEND, LibraryMoves.blendInto(LIB_CARRY, LIB_DONE, true, 2, 66));
        // Two together: alike for both, wherever each of them was in its page.
        for (int in = 0; in < 200; in++) assertEquals(LibraryMoves.BLEND, LibraryMoves.blendInto(LIB_SHOW_L, LIB_CALM, true, 2, in));
    }

    /** Whoever is left alone over a shared page reads on at once; one whose neighbour was only done a tick sooner ends as usual. */
    @Test
    void whoIsLeftAloneReadsOn() {
        int whole = LibraryMoves.BLEND + LibraryMoves.ticks(LIB_LEAN_R, true);
        assertEquals(LibraryMoves.ticks(LIB_SHOW_L, true), LibraryMoves.ticks(LIB_LEAN_R, true));
        for (int alone = 0; alone < whole; alone++) {
            BookReader reader = new BookReader(alone, LibraryMoves.Kind.SAD, true);
            reader.begin(false);
            assertTrue(LibraryMoves.isCalm(reader.tick(9_000)));
            for (int i = 0; i < 20; i++) reader.tick(9_000);
            reader.play(LIB_LEAN_R);
            for (int i = 0; i < alone; i++) assertEquals(null, reader.tick(9_000));
            reader.leftAlone();
            int more = 1;
            while (reader.tick(9_000) == null) more++;
            assertTrue(LibraryMoves.isCalm(reader.move()));
            assertEquals(whole - alone > LibraryMoves.BLEND ? 1 : whole - alone, more, "left alone after " + alone);
        }
        new BookReader(1, null, true).leftAlone();      // before its first move: nothing to break off
    }

    /** The chair is gone a tick before the next move comes in; at the start of a move it may come in after it. */
    @Test
    void aMoveKeepsItsClipForAMomentWhenItsReaderGetsUp() {
        assertFalse(LibraryMoves.keepsKind(1, 0), "just begun: the chair comes in now");
        assertTrue(LibraryMoves.keepsKind(80, 1));
        assertTrue(LibraryMoves.keepsKind(80, 5));
        assertFalse(LibraryMoves.keepsKind(80, 40), "it really stands now");
    }

    @Test
    void theOtherOneLeansTheRightWay() {
        assertEquals(LIB_LEAN_R, LibraryMoves.leanFor(LIB_SHOW_L));
        assertEquals(LIB_LEAN_L, LibraryMoves.leanFor(LIB_SHOW_R));
        assertTrue(LibraryMoves.isOnTheLeft(0, 1, 0), "looking south, east is left");
        assertFalse(LibraryMoves.isOnTheLeft(180, 1, 0));
        assertTrue(LibraryMoves.isOnTheLeft(90, 0, 1), "looking west, south is left");
        assertFalse(LibraryMoves.isOnTheLeft(-90, 0, 1));
    }

    @Test
    void everyMoveHasALengthAndTheReadingOnesArePaid() {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isLibraryMove()) continue;
            assertTrue(LibraryMoves.ticks(state, false) > 0 && LibraryMoves.ticks(state, true) > 0, state.name());
            assertEquals(LibraryMoves.ticks(state, false), VillagerAnimationState.cycleTicks(state));
            int id = state.getId();
            assertEquals(id >= 457 && id <= 469 || id >= 471 && id <= 476 || id == 478 || id >= 503 && id <= 505, state.isReadingPose(), state.name());
        }
        assertTrue(READ.isReadingPose());
        assertEquals("lib_calm_sit", LibraryMoves.clip(READ, true));
        assertEquals(450, LIB_BROWSE.getId());
        assertEquals(476, LIB_SHH_R.getId());
        assertEquals(477, LIB_PULL_STUCK.getId());
        assertEquals(478, LIB_CALM_LATE.getId());
        assertTrue(LIB_PULL_STUCK.isLibraryShelf() && !LIB_PULL_STUCK.isReadingPose());
    }
}
