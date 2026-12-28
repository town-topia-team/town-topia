package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** The farmer's jobs, each put together from loose moves, against the time those jobs take. */
class FarmShowTest {

    private static final int OWN = 12345;

    private static boolean inARow(FarmMove.Kind kind) { return kind.steady(); }

    private static FarmShow show(FarmMove.Kind kind, int ticks, int count, boolean low, boolean stay) {
        return FarmShow.of(kind, FarmShow.pack(1000, ticks, count, FarmMove.Mood.PLAIN, low && kind.kneels(), stay && kind.kneels()), OWN);
    }

    @Test
    void everyKindHasMoves() {
        for (FarmMove.Kind kind : FarmMove.Kind.values()) assertTrue(FarmShow.has(kind), kind.name());
    }

    @Test
    void theJobIsDoneInTimeAndNoMoveComesTwiceRunning() {
        for (FarmMove.Kind kind : FarmMove.Kind.values()) {
            if (inARow(kind)) continue;
            for (int ticks = 72; ticks <= 280; ticks += 3) for (int count = 0; count < 8; count++) for (int way = 0; way < 4; way++) {
                FarmShow show = show(kind, ticks, count, (way & 1) != 0, (way & 2) != 0);
                String what = kind + " " + ticks + " ticks, job " + count + ", way " + way;
                assertTrue(FarmShow.tick(show.done()) <= ticks, what + ": done at " + show.done());
                List<FarmShow.Step> steps = show.steps();
                for (int i = 1; i < steps.size(); i++) {
                    assertEquals(steps.get(i - 1).end(), steps.get(i).start(), 0.01f, what);
                    assertNotEquals(steps.get(i - 1).move().clip(), steps.get(i).move().clip(), what);
                }
            }
        }
    }

    /** A Miner scoops with the bucket moves and takes the water away as the bucket fills: ticks 18 and 12 (MinerActivity, DIP_ and BAIL_ ticks). */
    @Test
    void theMinersScoopFitsTheBucketMoves() {
        for (int count = 0; count < 16; count++) {
            FarmShow dip = show(FarmMove.Kind.DIP, 20, count, false, false);
            assertEquals(18, dip.done(), 0.01f, "the bucket is full");
            assertTrue(dip.steps().get(0).end() > 24, "still coming up when he is through");
            List<Float> splashes = show(FarmMove.Kind.TIP, 20, count, false, false).moments().stream()
                    .filter(m -> m.cue().kind() == 'p').map(FarmShow.Moment::at).toList();
            assertTrue(splashes.get(0) <= 12, "scooped at " + splashes);
            assertTrue(splashes.get(1) > 15, "he is through before it is tipped out: " + splashes);
        }
    }

    /** Begun anew after a pause or a change of mood, with next to no time left: he only ends it, he does not whirl. */
    @Test
    void neverFasterThanAManCanWork() {
        for (FarmMove.Kind kind : FarmMove.Kind.values()) {
            if (inARow(kind)) continue;
            for (int ticks = 1; ticks <= 280; ticks++) for (int count = 0; count < 12; count++) for (int way = 0; way < 4; way++) {
                if ((way & 2) != 0 && (kind == FarmMove.Kind.MEAL || !kind.kneels())) continue;   // stays down: only where he plants next
                FarmShow show = show(kind, ticks, count, (way & 1) != 0, (way & 2) != 0);
                String what = kind + " " + ticks + " ticks, job " + count + ", way " + way;
                for (FarmShow.Step step : show.steps()) assertTrue(step.pace() <= FarmShow.QUICKEST + 1e-4f, what + ": pace " + step.pace());
                char last = show.steps().get(show.steps().size() - 1).move().role();
                assertTrue(last == 'E' || last == 'L', what + " ends with " + last);
                if (ticks >= 36) assertTrue(FarmShow.tick(show.done()) <= ticks, what + ": done at " + show.done());
            }
        }
    }

    /** The job of a level 100 farmer with the best tool: over in 3 to 4 seconds, and still not the same one again and again. */
    @Test
    void theBestFarmerHasManyWays() {
        Map<FarmMove.Kind, Integer> jobs = Map.of(FarmMove.Kind.HOE, 60, FarmMove.Kind.AXE, 75, FarmMove.Kind.SOW, 72, FarmMove.Kind.MEAL, 72,
                FarmMove.Kind.GATHER, 72, FarmMove.Kind.ROOT, 72, FarmMove.Kind.POD, 73, FarmMove.Kind.THORN, 73, FarmMove.Kind.CANE, 98);
        jobs.forEach((kind, ticks) -> {
            java.util.Set<String> rows = new java.util.HashSet<>();
            for (int own = 1; own <= 40; own++) {
                String before = "";
                for (int count = 0; count < 100; count++) {
                    FarmShow show = FarmShow.of(kind, FarmShow.pack(0, ticks, count, FarmMove.Mood.PLAIN, false, false), own * 7919);
                    String row = String.join(" ", show.steps().stream().map(step -> step.move().group()).toList());
                    assertNotEquals(before, row, kind + " job " + count);
                    before = row;
                    rows.add(row);
                }
            }
            assertTrue(rows.size() >= 100, kind + ": " + rows.size() + " different rows");
        });
    }

    @Test
    void theMastersMovesOnlyInShortJobs() {
        for (FarmMove.Kind kind : FarmMove.Kind.values()) {
            if (inARow(kind)) continue;
            boolean seen = false;
            for (int count = 0; count < FarmShow.COUNTS; count++) {
                for (FarmShow.Step step : show(kind, FarmShow.MASTER_TICKS + 1 + count, count, false, false).steps()) assertFalse(step.move().master(), kind.name());
                for (FarmShow.Step step : show(kind, 75, count, false, false).steps()) seen |= step.move().master();
            }
            assertTrue(seen, kind + " never shows a master's move");
        }
    }

    @Test
    void theNumberCarriesEverything() {
        for (FarmMove.Mood mood : FarmMove.Mood.values()) for (int ticks = 1; ticks <= FarmShow.MAX_TICKS; ticks += 17) for (int count = 0; count < FarmShow.COUNTS; count += 9) {
            int packed = FarmShow.pack(99_999L, ticks, count, mood, true, false);
            assertEquals(ticks, FarmShow.ticks(packed));
            assertEquals(count, FarmShow.count(packed));
            assertEquals(mood, FarmShow.mood(packed));
            assertTrue(FarmShow.low(packed));
            assertFalse(FarmShow.stays(packed));
            assertTrue(FarmShow.stays(FarmShow.pack(99_999L, ticks, count, mood, false, true)));
            assertEquals(40 * FarmShow.pace(packed), FarmShow.elapsed(packed, 99_999L + 40), 0.01f);
        }
    }

    @Test
    void everyMoveIsInTheFileAndAsLongAsListed() throws Exception {
        Map<String, Float> clips = new HashMap<>();
        Matcher m = Pattern.compile("\"(farm_\\w+)\": \\{\"loop\": \"\\w+\", \"animation_length\": ([\\d.]+)")
                .matcher(Files.readString(Path.of("src/main/resources/assets/towntopia/" + FarmMove.FILE)));
        while (m.find()) clips.put(m.group(1), Float.parseFloat(m.group(2)));
        assertTrue(clips.size() > 400, clips.size() + " clips read");
        for (FarmMove.Kind kind : FarmMove.Kind.values()) for (int count = 0; count < FarmShow.COUNTS; count++) for (FarmMove.Mood mood : FarmMove.Mood.values()) {
            for (FarmShow.Step step : FarmShow.of(kind, FarmShow.pack(0, 200, count, mood, false, false), OWN + count).steps()) {
                Float seconds = clips.get(step.move().clip());
                assertNotNull(seconds, step.move().clip());
                assertEquals(seconds * 20f, step.move().ticks(), 0.51f, step.move().clip());
            }
        }
    }
}
