package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The lumberjack's felling show: every client and the server must read the same one, and the blow must land on the fall. */
class LumberShowTest {

    private static LumberShow show(int fall, float speed, int id, boolean opening, long time) {
        return LumberShow.of(LumberShow.pack(fall, false, opening, LumberShow.PLANT, false, time), id, speed);
    }

    @Test
    void theLastBlowLandsOnTheFall() {
        for (int fall = 40; fall <= 4300; fall += 37) {
            for (float speed : new float[] {1f, 1.13f, 1.4f}) {
                if (fall < LumberShow.shortest(speed)) continue;
                LumberShow s = show(fall, speed, fall * 7, fall >= LumberShow.roomForOpening(speed), 123456L + fall);
                assertEquals(fall, s.fall(), 1e-3);
                var fell = s.moments().stream().filter(m -> m.cue().kind() == 'F').toList();
                assertEquals(1, fell.size());
                assertEquals(fall, fell.get(0).at(), 0.02, "fall " + fall + " speed " + speed);
            }
        }
    }

    @Test
    void movesFollowEachOtherFromTheEndOfTheLeadIn() {
        for (int fall = 60; fall <= 4300; fall += 41) {
            LumberShow s = show(fall, 1.2f, 11, true, 99L * fall);
            float at = LumberShow.LEAD_IN;
            LumberMove before = null;
            for (LumberShow.Step step : s.steps()) {
                assertEquals(at, step.start(), 0.05, "gap before " + step.move() + " in a fall of " + fall);
                assertNotEquals(before, step.move(), "twice running");
                before = step.move();
                at = step.end();
            }
            assertEquals(at, s.end(), 0.05);
            List<LumberMove> moves = s.steps().stream().map(LumberShow.Step::move).toList();
            assertEquals(List.of(LumberMove.LAST, LumberMove.BACK, LumberMove.PLANT_ON), moves.subList(moves.size() - 3, moves.size()));
        }
    }

    @Test
    void clipsKeepCloseToTheirOwnSpeed() {
        for (float speed : new float[] {1f, 1.2f, 1.4f}) {
            for (int id = 0; id < 40; id++) {
                // every real tree is longer than this
                for (int fall = LumberShow.roomForOpening(speed); fall <= 900; fall += 53) {
                    LumberShow s = show(fall, speed, id, true, id * 31L + fall);
                    assertEquals(LumberMove.SIZES, s.steps().get(0).move());
                    for (LumberShow.Step step : s.steps()) {
                        if (!step.move().swing) continue;
                        assertEquals(1f, step.pace() / speed, fall > 260 ? 0.06 : 0.3, "fall " + fall + " id " + id);
                    }
                }
            }
        }
    }

    @Test
    void breathersComeEveryTenToTwentySeconds() {
        Set<LumberMove> breathers = EnumSet.of(LumberMove.SPIT, LumberMove.BROW, LumberMove.EDGE), seen = EnumSet.noneOf(LumberMove.class);
        for (int id = 0; id < 60; id++) {
            LumberShow s = show(3000, 1f, id, true, 500);
            float last = LumberShow.LEAD_IN;
            LumberMove before = null;
            for (LumberShow.Step step : s.steps()) {
                seen.add(step.move());
                if (!breathers.contains(step.move())) continue;
                assertTrue(step.start() - last >= 190 && step.start() - last <= 460, "breather after " + (step.start() - last));
                assertNotEquals(before, step.move(), "same breather twice running");
                before = step.move();
                last = step.end();
            }
        }
        assertEquals(EnumSet.complementOf(EnumSet.of(LumberMove.REST, LumberMove.TIMBER, LumberMove.PLANT, LumberMove.AWAY)), seen,
                "a move that never comes up");
    }

    private static boolean chop(LumberShow.Step step) {
        return step.move().swing && step.move() != LumberMove.LAST;
    }

    @Test
    void everyChopComesUpEquallyOften() {
        Random random = new Random(4);
        int[] count = new int[LumberMove.values().length];
        int all = 0;
        for (int tree = 0; tree < 6000; tree++) {
            LumberShow s = show(260 + random.nextInt(640), 1f + random.nextInt(5) * 0.1f, tree, true, random.nextInt(1 << 14));
            for (LumberShow.Step step : s.steps()) {
                if (!chop(step)) continue;
                count[step.move().ordinal()]++;
                all++;
            }
        }
        for (LumberMove move : LumberMove.values()) {
            if (move.swing && move != LumberMove.LAST) assertEquals(1 / 9f, count[move.ordinal()] / (float) all, 0.02f, move + " of " + all);
        }
    }

    @Test
    void noChopComesBackBeforeEveryOtherHadItsTurn() {
        for (int id = 0; id < 80; id++) {
            List<LumberMove> chops = show(3000, 1.1f, id, true, 40L * id).steps().stream()
                    .filter(LumberShowTest::chop).map(LumberShow.Step::move).toList();
            for (int i = 0; i + 9 <= chops.size(); i += 9) assertEquals(9, Set.copyOf(chops.subList(i, i + 9)).size(), "round " + i / 9);
            for (int i = 0; i + 4 <= chops.size(); i++) assertEquals(4, Set.copyOf(chops.subList(i, i + 4)).size(), "too soon again at " + i);
        }
    }

    @Test
    void twoReadersAgreeAndTwoTreesDiffer() {
        int packed = LumberShow.pack(700, true, true, LumberShow.REST, false, 777_777L);
        assertEquals(LumberShow.of(packed, 5, 1.2f).steps(), LumberShow.of(packed, 5, 1.2f).steps());
        assertNotEquals(LumberShow.of(packed, 5, 1.2f).steps(), LumberShow.of(packed, 6, 1.2f).steps());
        assertFalse(LumberShow.of(packed, 5, 1.2f).plants());
        assertEquals(0.75f, LumberShow.pace(packed));
    }

    @Test
    void theClockCountsFromTheStampAcrossItsWrap() {
        for (long now : new long[] {0, 5, 16_380, 16_384, 1_000_003, 987_654_321_012L}) {
            int packed = LumberShow.pack(700, false, true, LumberShow.PLANT, false, now);
            assertEquals(0f, LumberShow.elapsed(packed, now));
            assertEquals(4000f, LumberShow.elapsed(packed, now + 4000));
            assertEquals(-3f, LumberShow.elapsed(packed, now - 3));
        }
        assertEquals(75f, LumberShow.elapsed(LumberShow.pack(700, true, true, LumberShow.PLANT, false, 50), 150));
    }

    @Test
    void anyNumberGivesAShowThatPlays() {
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            LumberShow s = LumberShow.of(random.nextInt(), random.nextInt(), random.nextFloat() * 4f);
            for (float t = -5; t < s.end() + 50; t += Math.max(1, s.end() / 7)) {
                LumberShow.Step step = s.stepAt(t);
                float clip = step.clipTick(t);
                assertTrue(clip >= 0 && clip < step.move().ticks, "clip tick " + clip);
                assertTrue(step.pace() > 0.2f && step.pace() < 5f, "pace " + step.pace());
            }
        }
    }

    @Test
    void theTrunkIsCutThroughByTheLastBlow() {
        LumberShow s = show(900, 1f, 3, true, 0);
        float cut = 0;
        for (LumberShow.Moment m : s.moments()) {
            assertTrue(m.cut() >= cut);
            cut = m.cut();
            if (m.cue().kind() == 'F') assertEquals(1f, m.cut(), 1e-4);
        }
    }

    private static final int[] ENDINGS = {LumberShow.PLANT, LumberShow.REST, LumberShow.PLANT | LumberShow.PROUD,
            LumberShow.REST | LumberShow.PROUD};

    @Test
    void thePreviewsFourTreesShowEveryMoveAtItsOwnSpeed() {
        Set<LumberMove> seen = EnumSet.noneOf(LumberMove.class);
        for (int ending : ENDINGS) {
            LumberShow s = LumberShow.of(LumberShow.pack(LumberShow.demoFall(1f), false, true, ending, true, 40), 1, 1f);
            Set<LumberMove> once = EnumSet.noneOf(LumberMove.class);
            for (LumberShow.Step step : s.steps()) {
                assertTrue(once.add(step.move()), "twice: " + step.move());
                assertEquals(1f, step.pace(), 1e-3);
            }
            seen.addAll(once);
            assertEquals(LumberShow.demoFall(1f), s.fall());
            if (s.plants()) assertTrue(s.planted() > s.fall() && s.planted() < s.end());
        }
        assertEquals(EnumSet.allOf(LumberMove.class), seen);
    }

    @Test
    void theEndingIsTheOneAskedForAndTakesAsLongAsSaid() {
        for (float speed : new float[] {1f, 1.4f}) {
            for (int ending : ENDINGS) {
                LumberShow s = LumberShow.of(LumberShow.pack(600, false, true, ending, false, 7), 9, speed);
                assertEquals(LumberShow.endingTicks(ending, speed), s.end() - s.fall(), 2.5);
                List<LumberMove> moves = s.steps().stream().map(LumberShow.Step::move).toList();
                assertEquals((ending & LumberShow.PROUD) != 0, moves.contains(LumberMove.TIMBER));
                assertEquals((ending & LumberShow.PLANT) != 0, s.plants());
                assertEquals(s.plants(), s.planted() < s.end());
            }
        }
    }
}
