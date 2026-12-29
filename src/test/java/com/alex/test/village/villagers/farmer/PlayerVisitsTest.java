package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.CropNotes.Why;
import com.alex.test.village.villagers.farmer.PlayerVisits.Lies;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a player's cutting, planting and digging in a field means to the farmers. A field of 10 x 8 in rows: carrots, wheat. */
class PlayerVisitsTest {
    private static final int W = 10, H = 8;

    /** A field as the player and the farmers find it: what lies there and what stands on it. */
    private static final class Field implements PlayerVisits.Ground {
        final Map<Long, Lies> lies = new HashMap<>();
        final Map<Long, String> stands = new HashMap<>();

        @Override
        public Lies lies(long spot) {
            return lies.getOrDefault(spot, Lies.OTHER);
        }

        @Override
        public String stands(long spot) {
            return stands.get(spot);
        }
    }

    private final Field field = new Field();
    private final CropNotes notes = new CropNotes();
    private final PlayerVisits visits = new PlayerVisits(notes);
    private long now = 5_000;

    private static long at(int x, int z) {
        return FarmSoilMemory.key(x, 64, z);
    }

    private static String row(int z) {
        return z % 2 == 0 ? "carrot" : "wheat";
    }

    /** Sowed by the farmers and harvested once, unless a test says something else. */
    @BeforeEach
    void rows() {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) {
            field.lies.put(at(x, z), Lies.PLOT);
            field.stands.put(at(x, z), row(z));
            notes.sown(at(x, z), row(z));
            notes.harvested(at(x, z), row(z));
        }
    }

    private void cut(BiPredicate<Integer, Integer> which, boolean ripe) {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) if (which.test(x, z) && field.stands.containsKey(at(x, z))) {
            visits.cut(at(x, z), field.stands.get(at(x, z)), ripe, field, now);
            field.stands.remove(at(x, z));
        }
    }

    private void plant(int x, int z, String crop) {
        field.stands.put(at(x, z), crop);
        notes.planted(at(x, z), crop);
        visits.planted(at(x, z), crop, now);
    }

    private void dig(BiPredicate<Integer, Integer> which, Lies after) {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) if (which.test(x, z)) {
            visits.tookGround(at(x, z), field, now);
            field.stands.remove(at(x, z));
            field.lies.put(at(x, z), after);
        }
    }

    private Set<Long> done() {
        now += PlayerVisits.QUIET_TICKS;
        Set<Long> changed = visits.judge(field, now, false);
        assertTrue(visits.isEmpty());
        return changed;
    }

    /** What the farmers would do with a spot: a crop, "-" left empty, "lawn" left alone, "?" nothing known. */
    private String meant(int x, int z) {
        if (notes.leftAlone(at(x, z))) return "lawn";
        CropNotes.Note note = notes.get(at(x, z));
        return note == null ? "?" : note.leavesEmpty() ? "-" : note.crop();
    }

    private interface Want {
        String at(int x, int z);
    }

    private void expect(Want want) {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) assertEquals(want.at(x, z), meant(x, z), x + ", " + z);
    }

    @Test
    void harvestedByHandTheSameCropsComeBack() {
        cut((x, z) -> true, true);
        assertEquals(Set.of(), done());
        expect((x, z) -> row(z));
    }

    @Test
    void aFewYoungOnesHitDuringAHarvestLeaveNoHoles() {
        cut((x, z) -> z < 5 && (x + z) % 5 != 0, true);
        cut((x, z) -> z < 5, false);
        done();
        expect((x, z) -> row(z));
    }

    @Test
    void harvestedAndPartlySownAgainWithTheSame() {
        cut((x, z) -> true, true);
        for (int x = 0; x < W; x++) for (int z = 0; z < 4; z++) plant(x, z, row(z));
        done();
        expect((x, z) -> row(z));
    }

    /** Harvested, the wrong seed put in and pulled out again at once: the plot is what it was. */
    @Test
    void aWrongSeedTakenBackInTheSameVisitWasNeverThere() {
        cut((x, z) -> z == 0, true);
        plant(3, 0, "potato");
        plant(4, 0, "potato");
        plant(5, 0, "potato");
        cut((x, z) -> z == 0 && x >= 3 && x <= 5, false);
        assertEquals(Set.of(), done());
        expect((x, z) -> row(z));
    }

    /** Beds that touch only at the corners are one, as when the rules were tried out. */
    @Test
    void plotsThatTouchAtTheCornersAreOneBed() {
        field.lies.values().removeIf(any -> true);
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) if ((x + z) % 2 == 0) field.lies.put(at(x, z), Lies.PLOT);
        dig((x, z) -> x == 0 && z % 2 == 0, Lies.BARE_SOIL);
        assertEquals(Set.of(), done());
        assertEquals("carrot", meant(0, 0));
    }

    @Test
    void theFarmersSeedlingsPulledOutStayOut() {
        cut((x, z) -> z == 3 && x < 3, false);
        assertEquals(Set.of(at(0, 3), at(1, 3), at(2, 3)), done());
        expect((x, z) -> z == 3 && x < 3 ? "-" : row(z));
    }

    @Test
    void hisOwnWrongSeedlingPulledOutIsJustForgotten() {
        plant(3, 0, "potato");
        cut((x, z) -> x == 3 && z == 0, false);
        assertEquals(Set.of(at(3, 0)), done());
        expect((x, z) -> x == 3 && z == 0 ? "?" : row(z));
    }

    @Test
    void everythingPulledOutYoungStaysOutEvenHisOwn() {
        for (int x = 0; x < W; x++) plant(x, 0, "potato");
        cut((x, z) -> true, false);
        done();
        expect((x, z) -> "-");
    }

    /** What he puts in is his; what he only emptied follows the nearest of his new plants. */
    @Test
    void anotherPlantInTheEmptiedRowsIsASwap() {
        cut((x, z) -> z < 4, false);
        plant(2, 0, "potato");
        plant(3, 0, "potato");
        plant(9, 3, "beetroot");
        done();
        expect((x, z) -> z >= 4 ? row(z) : Math.hypot(x - 9, z - 3) < Math.hypot(Math.max(x, 3) - 3 + Math.max(2 - x, 0), z) ? "beetroot" : "potato");
        assertEquals(Why.PLANTED, notes.get(at(2, 0)).why());
        assertEquals(Why.GUESS, notes.get(at(5, 1)).why());
    }

    @Test
    void twoPlantsSwappedChangeOnlyThoseTwo() {
        cut((x, z) -> z == 2 && (x == 4 || x == 5), true);
        plant(4, 2, "potato");
        plant(5, 2, "potato");
        done();
        expect((x, z) -> z == 2 && (x == 4 || x == 5) ? "potato" : row(z));
    }

    private void hoeAgain(BiPredicate<Integer, Integer> which) {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) if (which.test(x, z)) {
            field.lies.put(at(x, z), Lies.PLOT);
            visits.touched(at(x, z), now);
        }
    }

    @Test
    void aYoungFieldDugUpAndHoedAgainAtOnceGrowsTheSameAgain() {
        cut((x, z) -> true, false);
        dig((x, z) -> true, Lies.BARE_SOIL);
        hoeAgain((x, z) -> true);
        done();
        expect((x, z) -> row(z));
    }

    @Test
    void aYoungFieldMovedAsideKeepsWhatWasHoedAgain() {
        for (int moved : new int[] {3, 6}) {
            visits.clear();
            notes.clear();
            rows();
            cut((x, z) -> true, false);
            dig((x, z) -> true, Lies.BARE_SOIL);
            hoeAgain((x, z) -> x >= moved);
            done();
            expect((x, z) -> x < moved ? "lawn" : row(z));
        }
    }

    @Test
    void aYoungFieldDugUpHoedAgainAndPlantedWithSomethingElseIsASwap() {
        cut((x, z) -> true, false);
        dig((x, z) -> true, Lies.BARE_SOIL);
        hoeAgain((x, z) -> true);
        for (int x = 0; x < 3; x++) plant(x, 0, "potato");
        done();
        expect((x, z) -> "potato");
    }

    @Test
    void youngOnesCutAndNotHoedAgainStayBareBesideThoseThatWere() {
        cut((x, z) -> true, false);
        dig((x, z) -> x < 5, Lies.BARE_SOIL);
        hoeAgain((x, z) -> x < 5);
        done();
        expect((x, z) -> x < 5 ? row(z) : "-");
    }

    /** What he did last counts: the new plants pulled out young mean "not this", however the ground was made before. */
    @Test
    void dugUpHoedPlantedAndThenPulledOutYoungStaysBare() {
        BiPredicate<Integer, Integer> part = (x, z) -> x < 5;
        dig(part, Lies.BARE_SOIL);
        hoeAgain(part);
        for (int x = 0; x < 5; x++) for (int z = 0; z < H; z++) plant(x, z, row(z));
        cut(part, false);
        done();
        expect((x, z) -> x < 5 ? "-" : row(z));
    }

    @Test
    void cutYoungDugUpPlantedTheSameAndPulledOutAgainStaysBare() {
        BiPredicate<Integer, Integer> part = (x, z) -> x < 5;
        cut(part, false);
        dig(part, Lies.BARE_SOIL);
        hoeAgain(part);
        for (int x = 0; x < 5; x++) for (int z = 0; z < H; z++) plant(x, z, row(z));
        cut(part, false);
        done();
        expect((x, z) -> x < 5 ? "-" : row(z));
    }

    /** Pulled out, but then the ground made anew once more: he wants it back. */
    @Test
    void pulledOutAndThenDugUpAndHoedOnceMoreGrowsAgain() {
        BiPredicate<Integer, Integer> part = (x, z) -> x < 5;
        dig(part, Lies.BARE_SOIL);
        hoeAgain(part);
        for (int x = 0; x < 5; x++) for (int z = 0; z < H; z++) plant(x, z, row(z));
        cut(part, false);
        dig(part, Lies.BARE_SOIL);
        hoeAgain(part);
        done();
        expect((x, z) -> row(z));
    }

    @Test
    void aWrongSeedTakenBackInAFieldMadeAnewLeavesNoHole() {
        cut((x, z) -> true, false);
        dig((x, z) -> true, Lies.BARE_SOIL);
        hoeAgain((x, z) -> true);
        plant(2, 0, "potato");
        cut((x, z) -> x == 2 && z == 0, false);
        done();
        expect((x, z) -> row(z));
    }

    @Test
    void theWholeFieldDugOutStaysALawnAndIsRemembered() {
        dig((x, z) -> true, Lies.BARE_SOIL);
        assertEquals(W * H, done().size());
        expect((x, z) -> "lawn");
        assertEquals(1, notes.takenAway(now).size());
        assertEquals(W * H, notes.takenAway(now).get(0).crops().size());
        assertEquals("wheat", notes.takenAway(now).get(0).crops().get(at(4, 1)));
    }

    @Test
    void mostOfItDugOutTheRowsLeftStandingGoOn() {
        dig((x, z) -> z > 1, Lies.BARE_SOIL);
        done();
        expect((x, z) -> z > 1 ? "lawn" : row(z));
    }

    /** That was clearing, not a harvest: what he cut there and left lying stays bare. */
    @Test
    void allCutRipeThenMostDugOut() {
        cut((x, z) -> true, true);
        dig((x, z) -> z > 1, Lies.BARE_SOIL);
        done();
        expect((x, z) -> z > 1 ? "lawn" : "-");
    }

    @Test
    void aPathRightThrough() {
        dig((x, z) -> x == 4, Lies.OTHER);
        done();
        expect((x, z) -> x == 4 ? "lawn" : row(z));
    }

    /** A quarter to a half: the field is smaller now, the rest goes on. */
    @Test
    void aHouseOnAThird() {
        cut((x, z) -> x < 5, true);
        dig((x, z) -> x < 3, Lies.OTHER);
        done();
        expect((x, z) -> x < 3 ? "lawn" : row(z));
        assertEquals(0, notes.takenAway(now).size());
    }

    @Test
    void aThirdDugOutAndLeftAsGrassIsMadeSmallerToo() {
        dig((x, z) -> x < 3, Lies.BARE_SOIL);
        done();
        expect((x, z) -> x < 3 ? "lawn" : row(z));
    }

    /** Behind the path lies a bed of its own: all of it built over is a field taken away. */
    @Test
    void theBedBehindAPathIsJudgedByItself() {
        dig((x, z) -> x == 4, Lies.OTHER);
        done();
        dig((x, z) -> x < 4, Lies.OTHER);
        done();
        expect((x, z) -> x <= 4 ? "lawn" : row(z));
        assertEquals(4 * H, notes.takenAway(now).get(0).crops().size());
    }

    @Test
    void onePlotDugByMistakeWithTheDirtPutBackKeepsItsCrop() {
        dig((x, z) -> x == 6 && z == 6, Lies.BARE_SOIL);
        assertEquals(Set.of(), done());
        expect((x, z) -> row(z));
    }

    @Test
    void dugOutAndLaidAgainAtOnceNothingChanges() {
        dig((x, z) -> true, Lies.PLOT);
        assertEquals(Set.of(), done());
        expect((x, z) -> row(z));
    }

    /** Not before he is done, and every new touch in or right beside the bed starts the wait again. */
    @Test
    void judgedOnlyWhenHeHasLeftTheBedAlone() {
        cut((x, z) -> x == 0 && z == 0, false);
        now += 300;
        visits.touched(at(W, 0), now);
        now += 300;
        assertEquals(Set.of(), visits.judge(field, now, false));
        assertTrue(notes.staysEmpty(at(0, 0)));
        assertFalse(notes.get(at(0, 0)).leavesEmpty());
        visits.touched(at(40, 40), now);
        now += 100;
        assertEquals(Set.of(at(0, 0)), visits.judge(field, now, false));
        assertTrue(notes.get(at(0, 0)).leavesEmpty());
    }

    @Test
    void whatHeHarvestedIsTheFarmersAgainOnceHeIsDone() {
        cut((x, z) -> z == 0, true);
        assertTrue(notes.staysEmpty(at(5, 0)));
        done();
        assertFalse(notes.staysEmpty(at(5, 0)));
    }

    @Test
    void landThatIsNotLoadedWaitsAndCountsForNothingWhenTheGameEnds() {
        dig((x, z) -> true, Lies.UNKNOWN);
        now += 10 * PlayerVisits.QUIET_TICKS;
        assertEquals(Set.of(), visits.judge(field, now, false));
        assertFalse(visits.isEmpty());
        assertEquals(Set.of(), visits.judge(field, now, true));
        assertTrue(visits.isEmpty());
        expect((x, z) -> row(z));
        assertFalse(notes.staysEmpty(at(0, 0)));
    }

    @Test
    void whenTheGameEndsHeIsDone() {
        dig((x, z) -> true, Lies.BARE_SOIL);
        assertEquals(W * H, visits.judge(field, now + 1, true).size());
        expect((x, z) -> "lawn");
    }

    @Test
    void twoFieldsAreJudgedEachByItself() {
        for (int x = 30; x < 34; x++) for (int z = 0; z < 4; z++) {
            field.lies.put(at(x, z), Lies.PLOT);
            field.stands.put(at(x, z), "beetroot");
            notes.found(at(x, z), "beetroot");
        }
        cut((x, z) -> true, true);
        for (int x = 30; x < 34; x++) {
            visits.cut(at(x, 0), "beetroot", false, field, now);
            field.stands.remove(at(x, 0));
        }
        done();
        expect((x, z) -> row(z));
        assertEquals("-", meant(31, 0));
        assertEquals("beetroot", meant(31, 1));
    }

    /** Plots a harvest turned to dirt belong to the bed; dirt nobody ever sowed does not. */
    @Test
    void plotsLyingAsDirtCountForTheSizeOfTheBed() {
        for (int x = 0; x < W; x++) for (int z = 0; z < H; z++) if (z > 0) {
            field.lies.put(at(x, z), Lies.BARE_SOIL);
            field.stands.remove(at(x, z));
        }
        for (int x = 0; x < W; x++) field.lies.put(at(x, H), Lies.BARE_SOIL);
        dig((x, z) -> z == 0, Lies.BARE_SOIL);
        assertEquals(Set.of(), done());
        expect((x, z) -> row(z));
    }

    @Test
    void aCropThatIsNoFieldOfOursIsNobodysBusiness() {
        visits.planted(at(90, 90), "wheat", now);
        visits.touched(at(90, 90), now);
        assertTrue(visits.isEmpty());
        assertNull(notes.get(at(90, 90)));
    }
}
