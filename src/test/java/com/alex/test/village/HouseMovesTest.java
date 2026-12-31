package com.alex.test.village;

import com.alex.test.village.HouseMoves.Living;
import com.alex.test.village.HouseMoves.Mover;
import com.alex.test.village.stats.CrowdingBalance;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HouseMovesTest {

    @Test
    void onlyWhoIsTooManyLeaves() {
        assertEquals(2, HouseMoves.tooMany(36f, 5));
        assertEquals(0, HouseMoves.tooMany(36f, 3));
        assertEquals(0, HouseMoves.tooMany(36f, 0));
        assertEquals(0, HouseMoves.tooMany(5f, 1), "one alone is never crowded");
        assertEquals(0, HouseMoves.tooMany(0f, 4), "a room that was not measured sends nobody away");
    }

    @Test
    void theNewHouseIsNotCrowdedByTheMove() {
        assertTrue(HouseMoves.hasSpaceForOneMore(36f, 2, 4));
        assertFalse(HouseMoves.hasSpaceForOneMore(36f, 3, 4), "it would be crowded");
        assertFalse(HouseMoves.hasSpaceForOneMore(200f, 4, 4), "its token allows no more");
        assertFalse(HouseMoves.hasSpaceForOneMore(0f, 0, 4), "not measured");
        assertTrue(HouseMoves.hasSpaceForOneMore(5f, 0, 2), "every room fits one");
    }

    @Test
    void grownUpsWithoutFamilyGoFirstAndChildrenLast() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3), d = new UUID(0, 4);
        List<Mover> movers = new ArrayList<>(List.of(new Mover(a, true, false), new Mover(b, false, true),
                new Mover(d, false, false), new Mover(c, false, false)));
        assertEquals(c, HouseMoves.first(movers).id());
        movers.removeIf(mover -> mover.id().equals(c) || mover.id().equals(d));
        assertEquals(b, HouseMoves.first(movers).id());
        movers.removeIf(mover -> mover.id().equals(b));
        assertEquals(a, HouseMoves.first(movers).id());
        assertNull(HouseMoves.first(List.of()));
    }

    @Test
    void onlyInTheDaytime() {
        assertFalse(HouseMoves.isTime(0));
        assertTrue(HouseMoves.isTime(HouseMoves.FIRST_LOOK));
        assertFalse(HouseMoves.isTime(HouseMoves.LAST_LOOK));
    }

    @Test
    void theNightWatchIsAskedAtNight() {
        assertFalse(HouseMoves.isNightTime(HouseMoves.LAST_LOOK));
        assertTrue(HouseMoves.isNightTime(HouseMoves.FIRST_NIGHT_LOOK));
        assertFalse(HouseMoves.isNightTime(HouseMoves.LAST_NIGHT_LOOK));
        for (long tick = 0; tick < 24_000; tick++) assertFalse(HouseMoves.isTime(tick) && HouseMoves.isNightTime(tick));
    }

    @Test
    void newcomersLookForRoomThenForCompany() {
        // child, gets crowded, grown-up there, room for two, no pair yet
        assertTrue(HouseMoves.rank(false, false, true, false, false) < HouseMoves.rank(false, false, false, true, false));
        assertTrue(HouseMoves.rank(false, false, false, false, false) < HouseMoves.rank(false, true, true, false, false));
        assertTrue(HouseMoves.rank(false, false, false, true, true) < HouseMoves.rank(false, true, true, false, true), "an empty big house before a crowd");
        assertTrue(HouseMoves.rank(false, true, true, false, true) < HouseMoves.rank(false, false, false, false, true), "a birth needs two under one roof");
        assertTrue(HouseMoves.rank(true, true, true, false, false) < HouseMoves.rank(true, false, false, true, false), "no baby alone");
    }

    @Test
    void aHouseholdMovesOnlyWhereAllFit() {
        assertTrue(HouseMoves.hasSpaceFor(4, 48f, 0, 4));
        assertFalse(HouseMoves.hasSpaceFor(4, 47f, 0, 4), "one would be too many");
        assertFalse(HouseMoves.hasSpaceFor(4, 100f, 1, 4), "its token allows no more");
    }

    @Test
    void whoeverIsFarAwayMayBeAChildOrAGrownUp() {
        Living withStranger = Living.NOBODY.plus(true, false).plus(false, false);
        assertFalse(HouseMoves.mayGo(false, withStranger, Living.NOBODY, false));
        assertTrue(withStranger.pair());
        assertFalse(Living.NOBODY.plus(true, false).plus(false, true).pair());
    }

    /** The day of a village as {@link VillageBeds#tickCrowdedHouses} goes through it, everybody up and beds enough. */
    private static void day(float[] space, int[] capacity, Living[] living) {
        for (int from = 0; from < space.length; from++) {
            boolean moved = true;
            while (moved && HouseMoves.tooMany(space[from], living[from].all()) > 0) {
                moved = false;
                boolean lastPair = true;
                for (int i = 0; i < space.length; i++) lastPair &= i == from || !living[i].pair();
                for (int who = 0; who < 2 && !moved; who++) {
                    boolean child = who == 1;
                    Living here = living[from];
                    if ((child ? here.children() : here.grownUps()) == 0) continue;
                    int single = -1, together = -1;
                    for (int to = 0; to < space.length; to++) {
                        if (to == from || !HouseMoves.hasSpaceForOneMore(space[to], living[to].all(), capacity[to])) continue;
                        if (single < 0 && HouseMoves.mayGo(child, here, living[to], lastPair)) single = to;
                        if (together < 0 && HouseMoves.hasSpaceFor(here.all(), space[to], living[to].all(), capacity[to])) together = to;
                    }
                    if (together >= 0 && (single < 0 || here.children() > 0)) {
                        Living there = living[together];
                        living[together] = new Living(there.all() + here.all(), there.grownUps() + here.grownUps(), there.children() + here.children());
                        living[from] = Living.NOBODY;
                        moved = true;
                    } else if (single >= 0) {
                        living[from] = new Living(here.all() - 1, here.grownUps() - (child ? 0 : 1), here.children() - (child ? 1 : 0));
                        living[single] = living[single].plus(!child, child);
                        moved = true;
                    }
                }
            }
        }
    }

    @Test
    void theLastPairAndAFamilyMoveTogetherToABigEmptyHouse() {
        Living pair = Living.NOBODY.plus(true, false).plus(true, false);
        Living[] two = {pair, Living.NOBODY};
        day(new float[]{20f, 60f}, new int[]{2, 4}, two);
        assertEquals(List.of(Living.NOBODY, pair), List.of(two));
        Living family = pair.plus(false, true).plus(false, true);
        Living[] four = {family, Living.NOBODY};
        day(new float[]{25f, 60f}, new int[]{4, 4}, four);
        assertEquals(List.of(Living.NOBODY, family), List.of(four));
    }

    @Test
    void aWholeDayLeavesNobodyWhoCouldHaveMoved() {
        Random random = new Random(1229);
        for (int village = 0; village < 20_000; village++) {
            int houses = 2 + random.nextInt(6);
            float[] space = new float[houses];
            int[] capacity = new int[houses];
            Living[] living = new Living[houses];
            for (int i = 0; i < houses; i++) {
                space[i] = 8 + random.nextInt(100);
                capacity[i] = 2 + 2 * random.nextInt(3);
                living[i] = Living.NOBODY;
                for (int n = random.nextInt(capacity[i] + 1); n > 0; n--) {
                    boolean child = living[i].grownUps() > 0 && random.nextInt(3) == 0;
                    living[i] = living[i].plus(!child, child);
                }
            }
            int people = Arrays.stream(living).mapToInt(Living::all).sum();
            boolean hadPair = Arrays.stream(living).anyMatch(Living::pair);
            Living[] before = living.clone();
            day(space, capacity, living);
            assertEquals(people, Arrays.stream(living).mapToInt(Living::all).sum());
            assertTrue(!hadPair || Arrays.stream(living).anyMatch(Living::pair), "no pair left");
            for (int i = 0; i < houses; i++) {
                assertTrue(living[i].children() == 0 || living[i].grownUps() > 0, "a child lives alone");
                if (HouseMoves.tooMany(space[i], living[i].all()) == 0) continue;
                assertTrue(living[i].all() <= before[i].all(), "crowded by the moves");
            }
            Living[] nextDay = living.clone();
            for (int more = 0; more < 5; more++) day(space, capacity, nextDay);
            Living[] rest = nextDay.clone();
            day(space, capacity, rest);
            assertEquals(List.of(nextDay), List.of(rest), "it never settles");
            for (int i = 0; i < houses; i++) {
                if (HouseMoves.tooMany(space[i], rest[i].all()) == 0) continue;
                for (int to = 0; to < houses; to++) {
                    assertFalse(to != i && HouseMoves.hasSpaceFor(rest[i].all(), space[to], rest[to].all(), capacity[to]), "crowded beside a house for them all");
                }
            }
        }
    }

    /** No child is ever left or sent alone, and a village that has two grown-ups in one house keeps such a house. */
    @Test
    void movesKeepChildrenWithGrownUpsAndTheLastPairTogether() {
        Random random = new Random(29122026);
        for (int village = 0; village < 20_000; village++) {
            int houses = 2 + random.nextInt(4);
            Living[] living = new Living[houses];
            for (int i = 0; i < houses; i++) {
                living[i] = Living.NOBODY;
                for (int n = random.nextInt(5); n > 0; n--) {
                    boolean child = living[i].grownUps() > 0 && random.nextBoolean();
                    living[i] = living[i].plus(!child, child);
                }
            }
            boolean hadPair = Arrays.stream(living).anyMatch(home -> home.grownUps() >= 2);
            for (int step = 0; step < 30; step++) {
                int from = random.nextInt(houses), to = random.nextInt(houses);
                boolean child = random.nextBoolean();
                Living here = living[from], there = living[to];
                if (from == to || (child ? here.children() : here.grownUps()) == 0) continue;
                boolean lastPair = true;
                for (int i = 0; i < houses; i++) lastPair &= i == from || living[i].grownUps() < 2;
                if (!HouseMoves.mayGo(child, here, there, lastPair)) continue;
                living[from] = new Living(here.all() - 1, here.grownUps() - (child ? 0 : 1), here.children() - (child ? 1 : 0));
                living[to] = there.plus(!child, child);
                for (Living home : living) assertTrue(home.children() == 0 || home.grownUps() > 0, "a child lives alone");
                assertTrue(!hadPair || Arrays.stream(living).anyMatch(home -> home.grownUps() >= 2), "no pair left");
            }
        }
    }

    /** By the numbers alone (without who may go, see above) any village comes to rest: every move takes one from too many, no house gets crowded by it, nobody goes back. */
    @Test
    void manyRandomVillagesComeToRest() {
        Random random = new Random(20261229);
        for (int village = 0; village < 5_000; village++) {
            int houses = 1 + random.nextInt(12);
            float[] space = new float[houses];
            int[] capacity = new int[houses], living = new int[houses];
            for (int i = 0; i < houses; i++) {
                space[i] = random.nextInt(8) == 0 ? 0f : 4 + random.nextInt(240) / 2f;
                capacity[i] = 2 + 2 * random.nextInt(3);
                living[i] = random.nextInt(capacity[i] + 1);
            }
            int people = Arrays.stream(living).sum(), moves = 0;
            boolean[] crowdedBefore = new boolean[houses];
            for (int i = 0; i < houses; i++) crowdedBefore[i] = CrowdingBalance.isCrowded(space[i], living[i]) && space[i] > 0;
            for (int from = 0; from < houses; from++) {
                while (HouseMoves.tooMany(space[from], living[from]) > 0) {
                    int to = -1;
                    for (int i = 0; i < houses; i++) {
                        if (i == from || !HouseMoves.hasSpaceForOneMore(space[i], living[i], capacity[i])) continue;
                        if (to < 0 || HouseMoves.spaceEach(space[i], living[i]) > HouseMoves.spaceEach(space[to], living[to])) to = i;
                    }
                    if (to < 0) break;
                    living[from]--;
                    living[to]++;
                    moves++;
                    assertFalse(CrowdingBalance.isCrowded(space[to], living[to]));
                }
            }
            assertTrue(moves <= people, "nobody moves twice");
            assertEquals(people, Arrays.stream(living).sum());
            boolean room = false, crowded = false;
            for (int i = 0; i < houses; i++) {
                room |= HouseMoves.hasSpaceForOneMore(space[i], living[i], capacity[i]);
                boolean now = HouseMoves.tooMany(space[i], living[i]) > 0;
                crowded |= now;
                if (now) assertTrue(crowdedBefore[i], "no house got crowded by the moves");
            }
            assertFalse(room && crowded, "it stops only when nobody is too many or nothing is free");
        }
    }
}
