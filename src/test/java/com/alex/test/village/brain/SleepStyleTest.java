package com.alex.test.village.brain;

import com.alex.test.village.brain.SleepStyle.Mood;
import com.alex.test.village.brain.SleepStyle.Night;
import com.alex.test.village.brain.SleepStyle.Pose;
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

import static com.alex.test.village.brain.SleepStyle.Mood.CONTENT;
import static com.alex.test.village.brain.SleepStyle.Mood.ORDINARY;
import static com.alex.test.village.brain.SleepStyle.Mood.RESTLESS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SleepStyleTest {

    private static final int WINDOW_START = 16_000;
    private static final int WINDOW_END = 22_600;
    private static final int MIN_GAP = 400;

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    // -------------------------------------------------------------------------
    // Mood
    // -------------------------------------------------------------------------

    @Test
    void moodChangesExactlyAtItsThresholds() {
        // Hungry: under 30.
        assertEquals(RESTLESS, SleepStyle.mood(29.99f, 100f));
        assertEquals(CONTENT, SleepStyle.mood(30f, 100f));
        // Unhappy: wellbeing under 35.
        assertEquals(RESTLESS, SleepStyle.mood(100f, 34.99f));
        assertEquals(ORDINARY, SleepStyle.mood(100f, 35f));
        // Content: wellbeing 70 or more.
        assertEquals(ORDINARY, SleepStyle.mood(100f, 69.99f));
        assertEquals(CONTENT, SleepStyle.mood(100f, 70f));
        // Both at their edges, and both far out.
        assertEquals(ORDINARY, SleepStyle.mood(30f, 35f));
        assertEquals(RESTLESS, SleepStyle.mood(0f, 0f));
        assertEquals(CONTENT, SleepStyle.mood(100f, 100f));
        // Hunger wins over a good mood.
        assertEquals(RESTLESS, SleepStyle.mood(29.99f, 95f));
        assertEquals(RESTLESS, SleepStyle.mood(0f, 70f));
    }

    // -------------------------------------------------------------------------
    // How often and when they turn
    // -------------------------------------------------------------------------

    @Test
    void turnsPerNightFollowTheMood() {
        int[] ordinary = new int[8], restless = new int[8];
        int nights = 0;
        for (UUID id : villagers(600)) {
            for (long day = -3; day < 12; day++) {
                nights++;
                Night content = SleepStyle.night(id, day, CONTENT);
                assertEquals(1, content.turnAt().length, "a content villager turns once");
                assertEquals(2, content.poses().size());

                Night plain = SleepStyle.night(id, day, ORDINARY);
                int p = plain.turnAt().length;
                assertTrue(p == 1 || p == 2, "ordinary turns " + p);
                assertEquals(p + 1, plain.poses().size());
                ordinary[p]++;

                Night bad = SleepStyle.night(id, day, RESTLESS);
                int b = bad.turnAt().length;
                assertTrue(b >= 4 && b <= 6, "restless turns " + b);
                assertEquals(b + 1, bad.poses().size());
                restless[b]++;
            }
        }
        // Rolled, with equal chances: about half each, about a third each.
        for (int t = 1; t <= 2; t++) {
            double share = ordinary[t] / (double) nights;
            assertTrue(share > 0.45 && share < 0.55, "ordinary nights with " + t + " turns: " + share);
        }
        for (int t = 4; t <= 6; t++) {
            double share = restless[t] / (double) nights;
            assertTrue(share > 0.29 && share < 0.38, "restless nights with " + t + " turns: " + share);
        }
    }

    @Test
    void turnTimesRiseInsideTheWindowAtLeast400Apart() {
        int earliest = Integer.MAX_VALUE, latest = Integer.MIN_VALUE;
        for (UUID id : villagers(1_000)) {
            for (long day = -2; day < 10; day++) {
                for (Mood mood : Mood.values()) {
                    int[] at = SleepStyle.night(id, day, mood).turnAt();
                    for (int i = 0; i < at.length; i++) {
                        assertTrue(at[i] >= WINDOW_START && at[i] <= WINDOW_END,
                                mood + " turn " + i + " at " + at[i]);
                        if (i > 0) {
                            assertTrue(at[i] - at[i - 1] >= MIN_GAP,
                                    mood + " turns " + at[i - 1] + " and " + at[i] + " are too close");
                        }
                        earliest = Math.min(earliest, at[i]);
                        latest = Math.max(latest, at[i]);
                    }
                }
            }
        }
        // The whole window is used, right up to both edges.
        assertEquals(WINDOW_START, earliest);
        assertEquals(WINDOW_END, latest);
    }

    @Test
    void theClosestTwoTurnsOfNearlyTwoMillionRestlessNightsAre400Apart() {
        // Two turns only come this close when one rolls the very end of its share of the night and the
        // next the very start of its own: a few nights in a million. Enough nights to meet that edge.
        int closest = Integer.MAX_VALUE;
        for (UUID id : villagers(150_000)) {
            for (long day = 0; day < 12; day++) {
                int[] at = SleepStyle.night(id, day, RESTLESS).turnAt();
                for (int i = 1; i < at.length; i++) closest = Math.min(closest, at[i] - at[i - 1]);
            }
        }
        assertEquals(MIN_GAP, closest, "closest two turns of one night");
    }

    @Test
    void aRestlessNightIsSpreadOverTheWholeNightNotBunchedUp() {
        for (UUID id : villagers(1_000)) {
            for (long day = 0; day < 6; day++) {
                int[] at = SleepStyle.night(id, day, RESTLESS).turnAt();
                int half = (WINDOW_START + WINDOW_END) / 2;
                assertTrue(at[0] < half, "first turn in the first half of the night: " + at[0]);
                assertTrue(at[at.length - 1] > half, "last turn in the second half: " + at[at.length - 1]);
                assertTrue(at[at.length - 1] - at[0] >= (WINDOW_END - WINDOW_START) / 2,
                        "turns bunched up: " + java.util.Arrays.toString(at));
                // No stretch of the night without a turn that is longer than two fair shares of it.
                int share = (WINDOW_END - WINDOW_START) / at.length;
                for (int i = 1; i < at.length; i++) {
                    assertTrue(at[i] - at[i - 1] <= 2 * share, "a gap of " + (at[i] - at[i - 1]));
                }
            }
        }
    }

    @Test
    void noTwoVillagersTurnInStep() {
        UUID[] ids = villagers(300);
        long day = 7;

        // One turn each: nearly everybody has a time of their own.
        Set<Integer> firstTurns = new HashSet<>();
        for (UUID id : ids) firstTurns.add(SleepStyle.night(id, day, CONTENT).turnAt()[0]);
        assertTrue(firstTurns.size() >= 270, "only " + firstTurns.size() + " different turn times among 300");

        // Restless sleepers are not shifted copies of one timetable: the distance
        // between two villagers changes from one turn to the next.
        int pairs = 0, rigid = 0, sharedMoment = 0;
        for (int a = 0; a < ids.length; a++) {
            int[] x = SleepStyle.night(ids[a], day, RESTLESS).turnAt();
            for (int b = a + 1; b < ids.length; b++) {
                int[] y = SleepStyle.night(ids[b], day, RESTLESS).turnAt();
                if (x.length != y.length) continue;
                pairs++;
                boolean sameShift = true, allTogether = true;
                for (int i = 0; i < x.length; i++) {
                    if (x[i] - y[i] != x[0] - y[0]) sameShift = false;
                    if (x[i] != y[i]) allTogether = false;
                }
                if (sameShift) rigid++;
                if (allTogether) sharedMoment++;
            }
        }
        assertTrue(pairs > 10_000);
        assertEquals(0, rigid, "pairs turning in step");
        assertEquals(0, sharedMoment);

        // Inside one villager's night every turn has a roll of its own: the
        // stretches between turns are all different (bar a rare coincidence).
        int evenNights = 0, restlessNights = 0;
        for (UUID id : ids) {
            for (long d = 0; d < 10; d++) {
                int[] at = SleepStyle.night(id, d, RESTLESS).turnAt();
                Set<Integer> gaps = new HashSet<>();
                for (int i = 1; i < at.length; i++) gaps.add(at[i] - at[i - 1]);
                restlessNights++;
                if (gaps.size() < at.length - 1) evenNights++;
            }
        }
        assertTrue(evenNights * 20 < restlessNights,
                evenNights + " of " + restlessNights + " nights with two equal stretches between turns");
    }

    @Test
    void aVillagersNightIsTheSameAfterAReloadAndDifferentTheNextNight() {
        for (UUID id : villagers(200)) {
            UUID reloaded = UUID.fromString(id.toString());
            for (long day = 0; day < 4; day++) {
                for (Mood mood : Mood.values()) {
                    Night a = SleepStyle.night(id, day, mood);
                    Night b = SleepStyle.night(reloaded, day, mood);
                    assertEquals(a.poses(), b.poses());
                    assertArrayEquals(a.turnAt(), b.turnAt());
                    assertEquals(a, b);
                    assertEquals(a.hashCode(), b.hashCode());
                }
            }
        }
        UUID one = UUID.fromString("12345678-9abc-def0-1234-56789abcdef0");
        Set<Integer> times = new HashSet<>();
        Set<List<Pose>> orders = new HashSet<>();
        for (long day = 0; day < 30; day++) {
            Night n = SleepStyle.night(one, day, RESTLESS);
            times.add(n.turnAt()[0]);
            orders.add(n.poses().subList(0, 5));
        }
        assertTrue(times.size() >= 25, "first turn only at " + times.size() + " different times in 30 nights");
        assertTrue(orders.size() >= 25, "only " + orders.size() + " different pose orders in 30 nights");
    }

    // -------------------------------------------------------------------------
    // Which poses
    // -------------------------------------------------------------------------

    @Test
    void neverTheSamePoseTwiceInARow() {
        for (UUID id : villagers(1_000)) {
            for (long day = -6; day < 24; day++) {
                for (Mood mood : Mood.values()) {
                    List<Pose> poses = SleepStyle.night(id, day, mood).poses();
                    for (int i = 1; i < poses.size(); i++) {
                        assertNotEquals(poses.get(i - 1), poses.get(i), mood + " night " + poses);
                    }
                }
            }
        }
    }

    @Test
    void aLongNightGoesThroughAllSixBeforeOneComesBack() {
        int sevenPoseNights = 0;
        Map<Pose, Integer> seventh = new EnumMap<>(Pose.class);
        for (UUID id : villagers(2_000)) {
            for (long day = 0; day < 12; day++) {
                List<Pose> poses = SleepStyle.night(id, day, RESTLESS).poses();
                if (poses.size() >= 6) {
                    assertEquals(EnumSet.allOf(Pose.class), EnumSet.copyOf(poses.subList(0, 6)),
                            "the first six of " + poses);
                }
                if (poses.size() == 7) {
                    sevenPoseNights++;
                    assertNotEquals(poses.get(5), poses.get(6));
                    seventh.merge(poses.get(6), 1, Integer::sum);
                }
            }
        }
        assertTrue(sevenPoseNights > 6_000, "six-turn nights seen: " + sevenPoseNights);
        // The pose after the sixth is a fresh roll, not always the same one.
        assertEquals(6, seventh.size());
    }

    @Test
    void theOrderOfANightsPosesIsShuffled() {
        // Second pose of the night, over many villagers on one night: every pose turns up about equally.
        Map<Pose, Integer> second = new EnumMap<>(Pose.class);
        UUID[] ids = villagers(6_000);
        for (UUID id : ids) second.merge(SleepStyle.night(id, 3, CONTENT).poses().get(1), 1, Integer::sum);
        assertEquals(6, second.size());
        for (Map.Entry<Pose, Integer> e : second.entrySet()) {
            double share = e.getValue() / (double) ids.length;
            assertTrue(share > 0.13 && share < 0.20, e.getKey() + " is second on " + share);
        }
    }

    @Test
    void theSecondPoseHangsOnTheFirstOnlyAsFarAsTheRollRuleAsks() {
        // 28 pairs of (falls asleep in, turns to), not 30: the right side and the belly never follow each
        // other. Every pose still comes second equally often, and that fixes the shares: a turn to or from
        // one of those two is 1 night in 24, a turn between two of the other four 1 night in 36.
        Map<String, Integer> pairs = new java.util.HashMap<>();
        UUID[] ids = villagers(36_000);
        for (UUID id : ids) {
            List<Pose> poses = SleepStyle.night(id, 0, CONTENT).poses();
            pairs.merge(poses.get(0) + " then " + poses.get(1), 1, Integer::sum);
        }
        assertEquals(28, pairs.size());
        for (Pose a : Pose.values()) {
            for (Pose b : Pose.values()) {
                if (a == b) continue;
                String pair = a + " then " + b;
                if (longWayRound(a, b)) {
                    assertNull(pairs.get(pair), pair);
                    continue;
                }
                boolean oneOfTheTwo = a == Pose.SIDE_R || a == Pose.BELLY || b == Pose.SIDE_R || b == Pose.BELLY;
                int seen = pairs.getOrDefault(pair, 0);
                if (oneOfTheTwo) {
                    assertTrue(seen >= 1_300 && seen <= 1_700, pair + ": " + seen + " of 36000, about 1500 is right");
                } else {
                    assertTrue(seen >= 830 && seen <= 1_170, pair + ": " + seen + " of 36000, about 1000 is right");
                }
            }
        }
    }

    @Test
    void everyPoseIsEquallyLikelyInEveryPlaceOfANight() {
        // Restless nights have five to seven poses. Normal: each of the six in each place 1 night in 6,
        // roll rule or not. Under a low ceiling: each of the flat two every other night.
        int[][] normal = new int[7][Pose.values().length], flat = new int[7][Pose.values().length];
        int[] nights = new int[7];
        for (UUID id : villagers(20_000)) {
            for (long day = 0; day < 6; day++) {
                List<Pose> all = SleepStyle.night(id, day, RESTLESS).poses();
                List<Pose> low = SleepStyle.night(id, day, RESTLESS, true).poses();
                assertEquals(all.size(), low.size());
                for (int place = 0; place < all.size(); place++) {
                    nights[place]++;
                    normal[place][all.get(place).ordinal()]++;
                    flat[place][low.get(place).ordinal()]++;
                }
            }
        }
        for (int place = 0; place < 7; place++) {
            assertTrue(nights[place] > 35_000, "nights with a pose number " + (place + 1) + ": " + nights[place]);
            for (Pose p : Pose.values()) {
                double share = normal[place][p.ordinal()] / (double) nights[place];
                assertEquals(1 / 6.0, share, 0.01, p + " as pose number " + (place + 1) + " of a night");
                double lowShare = flat[place][p.ordinal()] / (double) nights[place];
                assertEquals(FLAT.contains(p) ? 1 / 2.0 : 0.0, lowShare, 0.014,
                        p + " as pose number " + (place + 1) + " of a flat night");
            }
        }
    }

    @Test
    void overSixNightsOfOneBlockTheyFallAsleepInAllSix() {
        for (UUID id : villagers(500)) {
            for (long block = -3; block < 4; block++) {
                Set<Pose> seen = EnumSet.noneOf(Pose.class);
                for (long day = block * 6; day < block * 6 + 6; day++) {
                    seen.add(SleepStyle.night(id, day, ORDINARY).poses().get(0));
                }
                assertEquals(EnumSet.allOf(Pose.class), seen, "block " + block);
            }
        }
    }

    @Test
    void everyPoseIsEquallyLikelyToFallAsleepInAndTheOrderIsEachVillagersOwn() {
        UUID[] ids = villagers(6_000);
        Map<Pose, Integer> total = new EnumMap<>(Pose.class), firstNight = new EnumMap<>(Pose.class);
        Set<List<Pose>> orders = new HashSet<>();
        for (UUID id : ids) {
            List<Pose> order = new ArrayList<>();
            for (long day = 0; day < 6; day++) {
                Pose p = SleepStyle.night(id, day, ORDINARY).poses().get(0);
                order.add(p);
                total.merge(p, 1, Integer::sum);
                if (day == 0) firstNight.merge(p, 1, Integer::sum);
            }
            orders.add(order);
        }
        for (Pose p : Pose.values()) {
            assertEquals(ids.length, total.get(p), "nights started in " + p);
            double share = firstNight.get(p) / (double) ids.length;
            assertTrue(share > 0.13 && share < 0.20, p + " on the first night: " + share);
        }
        // 720 orders exist; 6,000 villagers find nearly all of them.
        assertTrue(orders.size() > 650, "only " + orders.size() + " different six-night orders");
    }

    @Test
    void everyBlockOfSixNightsHasAnOrderOfItsOwn() {
        for (UUID id : villagers(200)) {
            Set<List<Pose>> orders = new HashSet<>();
            for (long block = 0; block < 20; block++) {
                List<Pose> order = new ArrayList<>();
                for (long day = block * 6; day < block * 6 + 6; day++) {
                    order.add(SleepStyle.night(id, day, ORDINARY).poses().get(0));
                }
                orders.add(order);
            }
            // 720 orders exist: 20 blocks all but never draw the same one twice.
            assertTrue(orders.size() >= 18, "only " + orders.size() + " different orders in 20 blocks");
        }
    }

    @Test
    void theyNeverFallAsleepTheSameWayTwoNightsRunning() {
        for (UUID id : villagers(1_000)) {
            Pose before = SleepStyle.night(id, -31, ORDINARY).poses().get(0);
            for (long day = -30; day < 60; day++) {
                Pose now = SleepStyle.night(id, day, ORDINARY).poses().get(0);
                assertNotEquals(before, now, "nights " + (day - 1) + " and " + day);
                before = now;
            }
        }
    }

    @Test
    void theMoodChangesHowOftenTheyTurnNotWhichPosesComeInWhichOrder() {
        for (UUID id : villagers(500)) {
            for (long day = 0; day < 8; day++) {
                List<Pose> content = SleepStyle.night(id, day, CONTENT).poses();
                List<Pose> plain = SleepStyle.night(id, day, ORDINARY).poses();
                List<Pose> bad = SleepStyle.night(id, day, RESTLESS).poses();
                assertEquals(content, bad.subList(0, content.size()));
                assertEquals(plain, bad.subList(0, plain.size()));
            }
        }
    }

    // -------------------------------------------------------------------------
    // No long way round: the right side and the belly are 270 degrees of roll apart
    // -------------------------------------------------------------------------

    private static boolean longWayRound(Pose a, Pose b) {
        return (a == Pose.SIDE_R && b == Pose.BELLY) || (a == Pose.BELLY && b == Pose.SIDE_R);
    }

    @Test
    void theRightSideAndTheBellyAreNeverNeighboursInANight() {
        UUID[] ids = villagers(3_000);
        int turns = 0, sevenPoseNights = 0;
        for (UUID id : ids) {
            for (long day = -12; day < 36; day++) {
                for (Mood mood : Mood.values()) {
                    List<Pose> poses = SleepStyle.night(id, day, mood).poses();
                    for (int i = 1; i < poses.size(); i++) {
                        if (longWayRound(poses.get(i - 1), poses.get(i))) fail(mood + " night " + day + ": " + poses);
                        turns++;
                    }
                    if (poses.size() == 7) sevenPoseNights++;
                }
            }
        }
        // Plenty of nights with a seventh pose: those begin a fresh round of poses after the sixth.
        assertTrue(sevenPoseNights > 40_000, "six-turn nights seen: " + sevenPoseNights);
        assertTrue(turns > 1_000_000, "turns checked: " + turns);

        // Under a low ceiling too (the right side is not even among those poses).
        for (UUID id : ids) {
            for (long day = -12; day < 36; day++) {
                for (Mood mood : Mood.values()) {
                    List<Pose> poses = SleepStyle.night(id, day, mood, true).poses();
                    for (int i = 1; i < poses.size(); i++) {
                        if (longWayRound(poses.get(i - 1), poses.get(i))) fail(mood + " flat night " + day + ": " + poses);
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Low beds: under a block right above the bed only the flat poses are used
    // -------------------------------------------------------------------------

    private static final Set<Pose> FLAT = EnumSet.of(Pose.BACK, Pose.SPRAWL);

    @Test
    void backAndSprawlAreTheFlatPoses() {
        for (Pose p : Pose.values()) assertEquals(FLAT.contains(p), SleepStyle.isFlat(p), p.toString());
    }

    @Test
    void aFlatOnlyNightHasOnlyFlatPoses() {
        Set<Pose> seen = EnumSet.noneOf(Pose.class);
        Set<Integer> turns = new HashSet<>();
        for (UUID id : villagers(1_000)) {
            for (long day = -6; day < 24; day++) {
                for (Mood mood : Mood.values()) {
                    List<Pose> poses = SleepStyle.night(id, day, mood, true).poses();
                    for (Pose p : poses) {
                        if (!FLAT.contains(p)) fail(mood + " flat night " + day + " has " + p + ": " + poses);
                    }
                    seen.addAll(poses);
                    turns.add(poses.size() - 1);
                }
            }
        }
        assertEquals(FLAT, seen);
        assertEquals(Set.of(1, 2, 4, 5, 6), turns, "every number of turns there is");
    }

    @Test
    void everyFlatPoseIsEquallyLikelyToFallAsleepInAndTheOrderIsEachVillagersOwn() {
        UUID[] ids = villagers(6_000);
        Map<Pose, Integer> total = new EnumMap<>(Pose.class), firstNight = new EnumMap<>(Pose.class);
        Set<List<Pose>> orders = new HashSet<>();
        for (UUID id : ids) {
            List<Pose> order = new ArrayList<>();
            for (long day = 0; day < 2; day++) {
                Pose p = SleepStyle.night(id, day, ORDINARY, true).poses().get(0);
                order.add(p);
                total.merge(p, 1, Integer::sum);
                if (day == 0) firstNight.merge(p, 1, Integer::sum);
            }
            orders.add(order);
        }
        assertEquals(FLAT, total.keySet());
        for (Pose p : FLAT) {
            assertEquals(ids.length, total.get(p), "flat nights started in " + p);
            double share = firstNight.get(p) / (double) ids.length;
            assertTrue(share > 0.47 && share < 0.53, p + " on the first flat night: " + share);
        }
        // Both orders of two poses turn up.
        assertEquals(2, orders.size());
    }

    @Test
    void underALowCeilingTheyNeverFallAsleepTheSameWayTwoNightsRunning() {
        for (UUID id : villagers(1_000)) {
            Pose before = SleepStyle.night(id, -31, ORDINARY, true).poses().get(0);
            for (long day = -30; day < 60; day++) {
                Pose now = SleepStyle.night(id, day, ORDINARY, true).poses().get(0);
                assertNotEquals(before, now, "flat nights " + (day - 1) + " and " + day);
                before = now;
            }
        }
    }

    @Test
    void aFlatNightNeverHasTheSamePoseTwiceInARow() {
        for (UUID id : villagers(1_000)) {
            for (long day = -6; day < 24; day++) {
                for (Mood mood : Mood.values()) {
                    List<Pose> poses = SleepStyle.night(id, day, mood, true).poses();
                    for (int i = 1; i < poses.size(); i++) {
                        assertNotEquals(poses.get(i - 1), poses.get(i), mood + " flat night " + poses);
                    }
                }
            }
        }
    }


    @Test
    void withoutTheFlatFlagItIsTheThreeArgumentNight() {
        for (UUID id : villagers(2_000)) {
            for (long day = -12; day < 24; day++) {
                for (Mood mood : Mood.values()) {
                    assertEquals(SleepStyle.night(id, day, mood), SleepStyle.night(id, day, mood, false));
                }
            }
        }
    }

    @Test
    void aFlatNightTurnsAsOftenAndAtTheSameTimesAsTheNormalOne() {
        for (UUID id : villagers(1_000)) {
            for (long day = -6; day < 24; day++) {
                for (Mood mood : Mood.values()) {
                    Night normal = SleepStyle.night(id, day, mood);
                    Night flat = SleepStyle.night(id, day, mood, true);
                    assertEquals(normal.turns(), flat.turns());
                    assertArrayEquals(normal.turnAt(), flat.turnAt());
                    assertEquals(normal.poses().size(), flat.poses().size());
                }
            }
        }
    }

    @Test
    void theMoodDoesNotChangeTheOrderOfAFlatNightEither() {
        for (UUID id : villagers(500)) {
            for (long day = 0; day < 8; day++) {
                List<Pose> content = SleepStyle.night(id, day, CONTENT, true).poses();
                List<Pose> plain = SleepStyle.night(id, day, ORDINARY, true).poses();
                List<Pose> bad = SleepStyle.night(id, day, RESTLESS, true).poses();
                assertEquals(content, bad.subList(0, content.size()));
                assertEquals(plain, bad.subList(0, plain.size()));
            }
        }
    }

    // -------------------------------------------------------------------------
    // The pose at a time of day
    // -------------------------------------------------------------------------

    @Test
    void poseAtFollowsTheTurnTimes() {
        for (UUID id : villagers(400)) {
            for (long day = 0; day < 6; day++) {
                for (Mood mood : Mood.values()) {
                    Night n = SleepStyle.night(id, day, mood);
                    List<Pose> poses = n.poses();
                    int[] at = n.turnAt();
                    Pose first = poses.get(0), last = poses.get(poses.size() - 1);

                    // Before the first turn: an early sleeper at 13,000, dusk, the tick before the turn.
                    assertEquals(first, SleepStyle.poseAt(n, 12_000));
                    assertEquals(first, SleepStyle.poseAt(n, 13_000));
                    assertEquals(first, SleepStyle.poseAt(n, at[0] - 1));
                    // Nobody has turned before 16,000: whoever is in bed by then lies down in the first pose.
                    assertEquals(first, SleepStyle.poseAt(n, 15_300));
                    assertEquals(first, SleepStyle.poseAt(n, 15_999));

                    // Each turn starts its pose on its own tick and holds it until the next one.
                    for (int i = 0; i < at.length; i++) {
                        Pose expected = poses.get(i + 1);
                        assertEquals(expected, SleepStyle.poseAt(n, at[i]));
                        assertEquals(expected, SleepStyle.poseAt(n, at[i] + 200));
                        int until = i + 1 < at.length ? at[i + 1] - 1 : 23_999;
                        assertEquals(expected, SleepStyle.poseAt(n, until));
                    }

                    // After the last turn, through dawn and a late wake.
                    assertEquals(last, SleepStyle.poseAt(n, 22_601));
                    assertEquals(last, SleepStyle.poseAt(n, 23_200));
                    assertEquals(last, SleepStyle.poseAt(n, 23_500));
                    assertEquals(last, SleepStyle.poseAt(n, 23_999));

                    // After midnight the villager is still in the same night: no jump back.
                    assertEquals(last, SleepStyle.poseAt(n, 0));
                    assertEquals(last, SleepStyle.poseAt(n, 200));
                    assertEquals(last, SleepStyle.poseAt(n, 800));
                    assertEquals(last, SleepStyle.poseAt(n, 11_999));
                }
            }
        }
    }

    @Test
    void poseAtOnlyLooksAtTheTimeOfDay() {
        Night n = SleepStyle.night(villagers(1)[0], 4, RESTLESS);
        for (int t = 0; t < 24_000; t += 37) {
            Pose expected = SleepStyle.poseAt(n, t);
            assertEquals(expected, SleepStyle.poseAt(n, t + 24_000L * 311));
            assertEquals(expected, SleepStyle.poseAt(n, t - 24_000L * 5));
        }
    }

    @Test
    void poseAtNeverGoesBackwardsThroughANight() {
        // From dusk to the next noon the index into the night's poses only ever rises.
        for (UUID id : villagers(100)) {
            Night n = SleepStyle.night(id, 2, RESTLESS);
            List<Pose> poses = n.poses();
            int index = 0, changes = 0;
            for (int step = 0; step < 24_000; step++) {
                long dayTime = 12_000L + step;
                Pose p = SleepStyle.poseAt(n, dayTime);
                if (p != poses.get(index)) {
                    index++;
                    changes++;
                    assertEquals(poses.get(index), p, "at " + dayTime);
                }
            }
            assertEquals(n.turnAt().length, changes);
        }
    }

    @Test
    void theNightBelongsToTheEveningItBeganOn() {
        // Day numbers change at time of day 0 (dawn is 23,200): a villager still
        // in bed after that is sleeping the night of the day before.
        assertEquals(7, SleepStyle.nightDay(7, 7 * 24_000L + 13_000));
        assertEquals(7, SleepStyle.nightDay(7, 7 * 24_000L + 23_999));
        assertEquals(7, SleepStyle.nightDay(8, 8 * 24_000L));
        assertEquals(7, SleepStyle.nightDay(8, 8 * 24_000L + 700));
        assertEquals(7, SleepStyle.nightDay(8, 8 * 24_000L + 11_999));
        assertEquals(8, SleepStyle.nightDay(8, 8 * 24_000L + 12_000));
        // Whatever /time set did to the world clock: only the time of day counts.
        assertEquals(40, SleepStyle.nightDay(41, 300));
        assertEquals(41, SleepStyle.nightDay(41, 15_000));

        // So the pose does not jump when the day number changes at midnight.
        for (UUID id : villagers(300)) {
            for (Mood mood : Mood.values()) {
                long before = 5 * 24_000L + 23_999, after = 6 * 24_000L;
                Night late = SleepStyle.night(id, SleepStyle.nightDay(5, before), mood);
                Night early = SleepStyle.night(id, SleepStyle.nightDay(6, after), mood);
                assertEquals(late, early);
                assertEquals(SleepStyle.poseAt(late, before), SleepStyle.poseAt(early, after));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Day sleepers (the night watch)
    // -------------------------------------------------------------------------

    @Test
    void aDaySleeperGetsTheSameKindOfNightOnAShiftedClock() {
        for (UUID id : villagers(300)) {
            for (Mood mood : Mood.values()) {
                // In bed from dawn of day 4 (23,200) to dusk of day 5 (12,700 plus up to 99).
                long dawn = 4 * 24_000L + 23_200;
                long label = SleepStyle.nightDay(4, dawn, true);
                Night n = SleepStyle.night(id, label, mood);
                List<Pose> poses = n.poses();
                int[] at = n.turnAt();

                // One rest, one night: the label does not change at midnight or noon.
                assertEquals(label, SleepStyle.nightDay(4, 4 * 24_000L + 23_999, true));
                assertEquals(label, SleepStyle.nightDay(5, 5 * 24_000L, true));
                assertEquals(label, SleepStyle.nightDay(5, 5 * 24_000L + 6_000, true));
                assertEquals(label, SleepStyle.nightDay(5, 5 * 24_000L + 12_000, true));
                assertEquals(label, SleepStyle.nightDay(5, 5 * 24_000L + 12_799, true));
                assertEquals(label, SleepStyle.nightDay(5, 5 * 24_000L + 23_199, true));
                // The next rest is the next one.
                assertEquals(label + 1, SleepStyle.nightDay(5, 5 * 24_000L + 23_200, true));

                // Lying down at dawn: the first pose. Getting up at dusk: the last one.
                assertEquals(poses.get(0), SleepStyle.poseAt(n, dawn, true));
                assertEquals(poses.get(0), SleepStyle.poseAt(n, 4 * 24_000L + 23_999, true));
                assertEquals(poses.get(0), SleepStyle.poseAt(n, 5 * 24_000L, true));
                assertEquals(poses.get(poses.size() - 1), SleepStyle.poseAt(n, 5 * 24_000L + 12_700, true));
                assertEquals(poses.get(poses.size() - 1), SleepStyle.poseAt(n, 5 * 24_000L + 12_799, true));

                // Every turn of the night happens during the rest, in order, none twice.
                int index = 0;
                for (long t = dawn; t <= 5 * 24_000L + 12_799; t++) {
                    Pose p = SleepStyle.poseAt(n, t, true);
                    if (p != poses.get(index)) {
                        index++;
                        assertEquals(poses.get(index), p, "at " + t);
                        assertEquals(at[index - 1], Math.floorMod(t + SleepStyle.DAY_REST_SHIFT, 24_000L));
                        // On the world's clock a day sleeper turns between 3,200 and 9,800.
                        long real = Math.floorMod(t, 24_000L);
                        assertTrue(real >= 3_200 && real <= 9_800, "day turn at " + real);
                    }
                }
                assertEquals(at.length, index, "turns seen during the day rest");
            }
        }
    }

    @Test
    void aDaySleeperAlsoGoesThroughAllSix() {
        for (UUID id : villagers(300)) {
            Set<Pose> seen = EnumSet.noneOf(Pose.class);
            Pose before = null;
            // Six rests in a row, starting with the one whose label opens a block of six.
            for (long day = 5; day < 11; day++) {
                long dawn = day * 24_000L + 23_200;
                Pose p = SleepStyle.night(id, SleepStyle.nightDay(day, dawn, true), ORDINARY).poses().get(0);
                assertNotEquals(before, p);
                seen.add(p);
                before = p;
            }
            assertEquals(EnumSet.allOf(Pose.class), seen);
        }
    }

    @Test
    void withoutTheDayRestFlagTheTwoArgumentFormsAnswer() {
        Night n = SleepStyle.night(villagers(1)[0], 9, RESTLESS);
        for (int t = 0; t < 24_000; t += 53) {
            assertEquals(SleepStyle.poseAt(n, t), SleepStyle.poseAt(n, t, false));
            assertEquals(SleepStyle.nightDay(9, t), SleepStyle.nightDay(9, t, false));
        }
    }

    // -------------------------------------------------------------------------
    // Far turns go over the left side
    // -------------------------------------------------------------------------

    /** The five pairs written down a second time on purpose: a changed table must be changed here too. */
    private static final Set<Set<Pose>> FAR_PAIRS = Set.of(
            EnumSet.of(Pose.BACK, Pose.BELLY), EnumSet.of(Pose.SPRAWL, Pose.BELLY), EnumSet.of(Pose.SIDE_R, Pose.BELLY),
            EnumSet.of(Pose.CURLED, Pose.BELLY), EnumSet.of(Pose.SIDE_R, Pose.CURLED));

    @Test
    void theFarPairsAreExactlyTheListedOnesBothWaysRound() {
        for (Pose a : Pose.values()) {
            for (Pose b : Pose.values()) {
                assertEquals(a != b && FAR_PAIRS.contains(EnumSet.of(a, b)), SleepStyle.far(a, b), a + " and " + b);
                assertEquals(SleepStyle.far(a, b), SleepStyle.far(b, a), a + " and " + b);
            }
            // Or the way round would need a way round itself.
            assertTrue(!SleepStyle.far(a, SleepStyle.VIA), a + " and the side in between");
        }
        assertEquals(Pose.SIDE_L, SleepStyle.VIA);
        assertEquals(30, SleepStyle.VIA_TICKS);
        assertTrue(SleepStyle.VIA_TICKS < MIN_GAP, "over long before the next turn");
    }

    @Test
    void whatShowsIsThePoseButForThirtyTicksOnTheSideAfterAFarTurn() {
        int farTurns = 0, nearNights = 0;
        for (boolean dayRest : new boolean[] {false, true}) {
            for (UUID id : villagers(60)) {
                for (long day = 0; day < 4; day++) {
                    for (Mood mood : Mood.values()) {
                        Night n = SleepStyle.night(id, day, mood);
                        List<Pose> poses = n.poses();
                        int[] at = n.turnAt();
                        boolean[] side = new boolean[24_000];
                        int far = 0;
                        for (int i = 0; i < at.length; i++) {
                            if (!FAR_PAIRS.contains(EnumSet.of(poses.get(i), poses.get(i + 1)))) continue;
                            far++;
                            for (int k = 0; k < 30; k++) side[at[i] + k] = true;
                        }
                        farTurns += far;
                        if (far == 0) nearNights++;
                        for (int t = 0; t < 24_000; t++) {
                            // The world's time at which this sleeper's own clock says t.
                            long dayTime = 9 * 24_000L + t - (dayRest ? SleepStyle.DAY_REST_SHIFT : 0);
                            Pose expected = side[t] ? Pose.SIDE_L : SleepStyle.poseAt(n, dayTime, dayRest);
                            Pose shown = SleepStyle.shownAt(n, dayTime, dayRest, false);
                            if (expected != shown) fail(n + " at " + t + ": " + shown + ", not " + expected);
                        }
                    }
                }
            }
        }
        assertTrue(farTurns > 500, "far turns seen: " + farTurns);
        assertTrue(nearNights > 100, "nights with no far turn seen: " + nearNights);
    }

    @Test
    void aFlatOnlyNightIsNeverSentOverTheSide() {
        // Between its two poses there is no far turn at all.
        for (Pose a : FLAT) for (Pose b : FLAT) assertTrue(!SleepStyle.far(a, b), a + " and " + b);
        int far = 0;
        for (UUID id : villagers(100)) {
            for (long day = 0; day < 3; day++) {
                // Asked for as a low bed, even a night with far turns in it gets no way round.
                for (boolean flat : new boolean[] {true, false}) {
                    Night n = SleepStyle.night(id, day, RESTLESS, flat);
                    for (int i = 1; i < n.poses().size(); i++) {
                        if (SleepStyle.far(n.poses().get(i - 1), n.poses().get(i))) far++;
                    }
                    SleepStyle.Lying lying = new SleepStyle.Lying();
                    lying.cameFromBack(12_000);
                    for (int t = 12_000; t < 24_000; t++) {
                        Pose pose = SleepStyle.poseAt(n, t);
                        if (pose != SleepStyle.shownAt(n, t, false, true)) fail(n + " at " + t);
                        if (pose != lying.look(n, t, t, false, true)) fail(n + " looked at, at " + t);
                    }
                }
            }
        }
        assertTrue(far > 100, "far turns in the other nights: " + far);
    }

    @Test
    void whatShowsDoesNotHangOnEarlierLooks() {
        Random r = new Random(7);
        for (UUID id : villagers(200)) {
            Night n = SleepStyle.night(id, 3, RESTLESS);
            Map<Long, Pose> inOrder = new java.util.HashMap<>();
            List<Long> times = new ArrayList<>();
            for (int at : n.turnAt()) for (int k = -20; k < 60; k += 5) times.add(3 * 24_000L + at + k);
            for (long t : times) inOrder.put(t, SleepStyle.shownAt(n, t, false, false));
            java.util.Collections.shuffle(times, r);
            // In any order, and of a night made again after a reload.
            Night again = SleepStyle.night(UUID.fromString(id.toString()), 3, RESTLESS);
            for (long t : times) {
                assertEquals(inOrder.get(t), SleepStyle.shownAt(again, t, false, false));
                assertEquals(inOrder.get(t), new SleepStyle.Lying().look(again, t, 55, false, false),
                        "the first look after a reload");
            }
        }
    }

    // -------------------------------------------------------------------------
    // One sleeper looked at every 15 ticks: from its back, and through a clock that jumps
    // -------------------------------------------------------------------------

    /** On its back until 17,000, then curled, on the right side from 19,000 (far), on the belly from 21,000 (far). */
    private static final Night A_NIGHT = new Night(List.of(Pose.BACK, Pose.CURLED, Pose.SIDE_R, Pose.BELLY),
            new int[] {17_000, 19_000, 21_000});

    /** Looks every 15 ticks from {@code from} (a day time) on while the clock runs: what showed, without repeats. */
    private static List<Pose> looks(SleepStyle.Lying lying, Night n, long from, long gameTime, int ticks) {
        List<Pose> seen = new ArrayList<>();
        for (int k = 0; k <= ticks; k += 15) {
            Pose p = lying.look(n, from + k, gameTime + k, false, false);
            if (seen.isEmpty() || seen.get(seen.size() - 1) != p) seen.add(p);
            assertEquals(p, lying.shown());
        }
        return seen;
    }

    @Test
    void aClockThatRunsIsFollowedLikeTheTimetable() {
        for (int phase = 0; phase < 15; phase++) {
            SleepStyle.Lying lying = new SleepStyle.Lying();
            int side = 0;
            for (int t = 13_000 + phase; t < 24_000; t += 15) {
                Pose p = lying.look(A_NIGHT, t, 500_000 + t, false, false);
                assertEquals(SleepStyle.shownAt(A_NIGHT, t, false, false), p, "at " + t);
                if (p == Pose.SIDE_L) side++;
            }
            // Two far turns, each two looks (30 ticks) on the side, whenever the looks fall.
            assertEquals(4, side, "phase " + phase);
        }
    }

    @Test
    void fromTheBackAFarPoseIsReachedOverTheSideAndANearOneAtOnce() {
        for (Pose tonight : Pose.values()) {
            Night n = new Night(List.of(tonight, tonight == Pose.BACK ? Pose.SIDE_L : Pose.BACK), new int[] {22_000});
            boolean far = tonight == Pose.BELLY;
            SleepStyle.Lying lying = new SleepStyle.Lying();
            lying.cameFromBack(900);
            assertEquals(far ? Pose.SIDE_L : tonight, lying.look(n, 14_000, 900, false, false));
            assertEquals(far ? Pose.SIDE_L : tonight, lying.look(n, 14_029, 929, false, false));
            assertEquals(tonight, lying.look(n, 14_030, 930, false, false));
            assertEquals(tonight, lying.look(n, 14_045, 945, false, false));
            // The plain lie-down never showed the back: at once.
            assertEquals(tonight, new SleepStyle.Lying().look(n, 14_000, 900, false, false));
            assertEquals(far ? 20 : 0, SleepStyle.ticksOverSideBeforeWaking(tonight));
        }
        assertEquals(0, SleepStyle.ticksOverSideBeforeWaking(null));
    }

    @Test
    void aSkippedNightTurnsNobodyOver() {
        // Curled at 18,000; the player sleeps and the clock says 0 of the next day.
        SleepStyle.Lying lying = new SleepStyle.Lying();
        assertEquals(List.of(Pose.CURLED), looks(lying, A_NIGHT, 18_000, 1_000, 60));
        assertEquals(Pose.BELLY, SleepStyle.poseAt(A_NIGHT, 24_000));
        assertEquals(List.of(Pose.CURLED), looks(lying, A_NIGHT, 24_000, 1_075, 900));
    }

    @Test
    void afterAJumpTheNextTurnOfTheNightIsFollowedAgain() {
        // Forward past one turn, to 19,500: still curled, and from 21,000 on the belly, which is far from curled.
        SleepStyle.Lying lying = new SleepStyle.Lying();
        looks(lying, A_NIGHT, 18_000, 1_000, 60);
        assertEquals(List.of(Pose.CURLED), looks(lying, A_NIGHT, 19_500, 1_075, 1_485));
        assertEquals(List.of(Pose.SIDE_L, Pose.BELLY), looks(lying, A_NIGHT, 21_000, 2_575, 600));

        // Back, to 13,500: still curled; the turn at 17,000 is to curled, nothing to see; then the right side, far again.
        lying = new SleepStyle.Lying();
        looks(lying, A_NIGHT, 18_000, 1_000, 60);
        assertEquals(List.of(Pose.CURLED, Pose.SIDE_L, Pose.SIDE_R), looks(lying, A_NIGHT, 13_500, 1_075, 6_000));

        // Landed exactly on a turn time: that one is not the next.
        lying = new SleepStyle.Lying();
        looks(lying, A_NIGHT, 16_000, 1_000, 60);
        assertEquals(List.of(Pose.BACK), looks(lying, A_NIGHT, 19_000, 1_075, 1_990));

        // The pose it is really leaving counts, not the timetable's: the turn at 19,000 is back to curled there (near),
        // but it was kept on its right side (far).
        Night toCurled = new Night(List.of(Pose.SIDE_R, Pose.BACK, Pose.CURLED), new int[] {17_000, 19_000});
        lying = new SleepStyle.Lying();
        looks(lying, toCurled, 16_000, 1_000, 60);
        assertEquals(List.of(Pose.SIDE_R, Pose.SIDE_L, Pose.CURLED), looks(lying, toCurled, 18_000, 1_075, 1_200));
    }

    @Test
    void aKeptPoseOutlastsAScareAndIsGoneOnceOutOfTheBed() {
        Night n = new Night(List.of(Pose.BELLY, Pose.BACK, Pose.SPRAWL), new int[] {17_000, 22_000});
        SleepStyle.Lying lying = new SleepStyle.Lying();
        looks(lying, n, 16_000, 1_000, 60);
        assertEquals(List.of(Pose.BELLY), looks(lying, n, 18_000, 1_075, 60));
        // Startled for 104 ticks and flat on its back after it: over the side back onto the belly it was kept on.
        lying.cameFromBack(1_239);
        assertEquals(List.of(Pose.SIDE_L, Pose.BELLY), looks(lying, n, 18_164, 1_239, 300));
        // Out of the bed and in again: the timetable, and no jump however long that took.
        lying.clear();
        assertNull(lying.shown());
        assertEquals(List.of(Pose.BACK), looks(lying, n, 20_000, 1_600, 60));
    }

    @Test
    void aJumpIsTheClockLeavingTheTicksThatPassedBehind() {
        assertTrue(!SleepStyle.clockJumped(15, 15));
        assertTrue(!SleepStyle.clockJumped(115, 15));
        assertTrue(SleepStyle.clockJumped(116, 15));
        assertTrue(SleepStyle.clockJumped(-116, 15));
        // Startled in its bed and not looked at for over 100 ticks: no jump. Nor is a clock that stands still.
        assertTrue(!SleepStyle.clockJumped(119, 119));
        assertTrue(!SleepStyle.clockJumped(0, 119));
        // /time set day, days back.
        assertTrue(SleepStyle.clockJumped(-7 * 24_000L, 15));
    }

    @Test
    void theNextTurnIsTheFirstOneStrictlyLater() {
        long day = 140 * 24_000L;
        assertEquals(day + 17_000, SleepStyle.nextTurn(A_NIGHT, day + 12_000, false));
        assertEquals(day + 17_000, SleepStyle.nextTurn(A_NIGHT, day + 16_999, false));
        assertEquals(day + 19_000, SleepStyle.nextTurn(A_NIGHT, day + 17_000, false));
        assertEquals(day + 21_000, SleepStyle.nextTurn(A_NIGHT, day + 20_999, false));
        assertEquals(SleepStyle.NO_TURN, SleepStyle.nextTurn(A_NIGHT, day + 21_000, false));
        assertEquals(SleepStyle.NO_TURN, SleepStyle.nextTurn(A_NIGHT, day + 23_999, false));
        // Past 24,000 it is the morning of that night: none left.
        assertEquals(SleepStyle.NO_TURN, SleepStyle.nextTurn(A_NIGHT, day + 24_000, false));
        assertEquals(SleepStyle.NO_TURN, SleepStyle.nextTurn(A_NIGHT, day + 11_999, false));

        // By day: the same turns on the shifted clock. In bed from 23,200, across 24,000.
        long dawn = day + 23_200;
        long first = SleepStyle.nextTurn(A_NIGHT, dawn, true);
        assertEquals(dawn + 5_000, first);
        assertEquals(Pose.BACK, SleepStyle.poseAt(A_NIGHT, first - 1, true));
        assertEquals(Pose.CURLED, SleepStyle.poseAt(A_NIGHT, first, true));
        assertEquals(first, SleepStyle.nextTurn(A_NIGHT, day + 24_000, true));
        assertEquals(dawn + 7_000, SleepStyle.nextTurn(A_NIGHT, first, true));
        assertEquals(SleepStyle.NO_TURN, SleepStyle.nextTurn(A_NIGHT, dawn + 9_000, true));
    }

    @Test
    void aDaySleeperIsKeptThroughAJumpToo() {
        long dawn = 4 * 24_000L + 23_200;
        SleepStyle.Lying lying = new SleepStyle.Lying();
        assertEquals(Pose.CURLED, lying.look(A_NIGHT, dawn + 5_500, 1_000, true, false));
        assertEquals(Pose.CURLED, lying.look(A_NIGHT, dawn + 7_500, 1_015, true, false));
        assertEquals(Pose.CURLED, lying.look(A_NIGHT, dawn + 8_999, 2_514, true, false));
        assertEquals(Pose.SIDE_L, lying.look(A_NIGHT, dawn + 9_000, 2_515, true, false));
        assertEquals(Pose.BELLY, lying.look(A_NIGHT, dawn + 9_030, 2_545, true, false));
    }

    // -------------------------------------------------------------------------
    // The record
    // -------------------------------------------------------------------------

    @Test
    void aNightNeedsOnePoseMoreThanItHasTurnsAndCannotBeChangedFromOutside() {
        assertThrows(IllegalArgumentException.class,
                () -> new Night(List.of(Pose.BACK), new int[] {15_000}));
        assertThrows(IllegalArgumentException.class,
                () -> new Night(List.of(Pose.BACK, Pose.BELLY, Pose.CURLED), new int[] {15_000}));

        int[] times = {15_000};
        List<Pose> given = new ArrayList<>(List.of(Pose.BACK, Pose.BELLY));
        Night n = new Night(given, times);
        times[0] = 99;
        n.turnAt()[0] = 77;
        given.set(0, Pose.CURLED);
        assertArrayEquals(new int[] {15_000}, n.turnAt());
        assertEquals(List.of(Pose.BACK, Pose.BELLY), n.poses());
        assertThrows(UnsupportedOperationException.class, () -> n.poses().set(0, Pose.SPRAWL));
        assertEquals(Pose.BACK, SleepStyle.poseAt(n, 14_999));
        assertEquals(Pose.BELLY, SleepStyle.poseAt(n, 15_000));
    }

    // -------------------------------------------------------------------------
    // Snoring
    // -------------------------------------------------------------------------

    @Test
    void oneVillagerInFourSnoresAndAlwaysTheSameOnes() {
        UUID[] ids = villagers(4_000);
        int snorers = 0;
        for (UUID id : ids) {
            boolean snores = SleepStyle.snores(id);
            if (snores) snorers++;
            assertEquals(snores, SleepStyle.snores(id));
            assertEquals(snores, SleepStyle.snores(UUID.fromString(id.toString())));
        }
        double share = snorers / (double) ids.length;
        assertTrue(share >= 0.20 && share <= 0.30, "snorers: " + share);
    }

    @Test
    void snoresComeEvery8To12SecondsNeverLikeClockwork() {
        UUID[] ids = villagers(500);
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        Set<List<Integer>> openings = new HashSet<>();
        for (UUID id : ids) {
            Set<Integer> own = new HashSet<>();
            List<Integer> opening = new ArrayList<>();
            for (long n = 0; n < 200; n++) {
                int gap = SleepStyle.snoreGap(id, n);
                assertTrue(gap >= 160 && gap <= 240, "gap " + gap);
                assertEquals(gap, SleepStyle.snoreGap(UUID.fromString(id.toString()), n));
                min = Math.min(min, gap);
                max = Math.max(max, gap);
                own.add(gap);
                if (n < 4) opening.add(gap);
            }
            assertTrue(own.size() >= 40, "one snorer's gaps only take " + own.size() + " values");
            openings.add(opening);
        }
        assertEquals(160, min);
        assertEquals(240, max);
        // Two snorers in one room do not snore in step.
        assertEquals(ids.length, openings.size());
    }
}
