package com.alex.test.village.villagers.cook;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.cook.CookMoves.Batch;
import com.alex.test.village.villagers.cook.CookMoves.Piece;
import com.alex.test.village.villagers.cook.CookMoves.Plan;
import com.alex.test.village.villagers.cook.CookMoves.Running;
import com.alex.test.village.villagers.cook.CookMoves.Station;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CookMovesTest {

    private static final List<VillagerAnimationState> HEAT_WAITS =
            List.of(COOK_HEAT_PEEK, COOK_HEAT_STAND, COOK_SMOKE_WAVE);
    private static final List<String> DISHES = List.of("bread", "cookie", "cake", "pumpkin_pie", "sugar",
            "mushroom_stew", "rabbit_stew", "golden_apple", "oak_planks", "something_else");
    /** Every batch length the game has (levels 1 to 100): table, smoker, furnace, campfire. */
    private static final int[][] REAL_TICKS = {{80, 100}, {160, 200}, {320, 400}, {960, 1200}};
    private static final int SEEDS = 6;

    /** The tick a once move ends on. */
    private static int end(Piece piece) {
        return piece.start() + CookMoves.pieceTicks(piece.clip(), piece.speed());
    }

    private static boolean loops(VillagerAnimationState clip) {
        return clip.isCookLoop() || clip == CRAFT_TABLE;
    }

    private static List<VillagerAnimationState> clips(Plan plan) {
        return plan.pieces().stream().map(Piece::clip).toList();
    }

    private static List<Piece> only(List<Piece> pieces, VillagerAnimationState clip) {
        return pieces.stream().filter(piece -> piece.clip() == clip).toList();
    }

    private static Plan plan(Batch batch, Running running, long seed) {
        return CookMoves.plan(batch, running, new Random(seed));
    }

    /** What every plan must keep to, whatever the batch. */
    private static Plan checked(Batch batch, Running running, long seed) {
        Plan plan = plan(batch, running, seed);
        List<Piece> pieces = plan.pieces();
        String what = batch + " " + running + " seed " + seed + ": " + plan;
        assertFalse(pieces.isEmpty(), what);
        assertEquals(0, com.alex.test.compat.J21.first(pieces).start(), what);
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            int next = i + 1 < pieces.size() ? pieces.get(i + 1).start() : batch.ticks();
            assertTrue(next > piece.start(), "out of order: " + what);
            // Alone in the batch a move is slowed to fill it; the food out may then go fast too.
            boolean alone = pieces.size() == 1 && !loops(piece.clip());
            assertTrue(piece.speed() >= (alone ? 0.25f : 0.7f), "too slow: " + what);
            assertTrue(piece.speed() <= (alone && piece.clip() == COOK_PEEL_OUT ? 3f : CookMoves.MAX_SQUEEZE + 1e-5f),
                    "too fast: " + what);
            if (!loops(piece.clip())) assertTrue(end(piece) <= next, "cut short: " + what);
            assertFalse(piece.goesOn() && (i > 0 || running == null || running.clip() != piece.clip()
                    || running.speed() != piece.speed()), "goes on with nothing: " + what);
        }
        Piece last = com.alex.test.compat.J21.last(pieces);
        if (last.clip() == COOK_PEEL_OUT || last.clip() == COOK_SHOW_PLATE) {
            assertEquals(batch.ticks(), end(last), "not on the last tick: " + what);
        }
        if (plan.running() != null) {
            assertEquals(last.clip(), plan.running().clip(), what);
            assertEquals(last.speed(), plan.running().speed(), what);
        }
        assertEquals(plan.plays(COOK_FUEL_IN), plan.fuelInTick() >= 0, what);
        assertTrue(plan.fuelInTick() < batch.ticks() && plan.cookedTick() < batch.ticks(), what);
        assertEquals(batch.station() == Station.CAMPFIRE, plan.cookedTick() >= 0, what);
        return plan;
    }

    /** A whole visit, each batch going on with what the one before left. */
    private static List<Plan> visit(Station station, String dish, int ticks, int batches, long seed) {
        List<Plan> plans = new ArrayList<>();
        Running running = null;
        for (int i = 0; i < batches; i++) {
            plans.add(checked(new Batch(station, dish, ticks, i, batches, false, false), running, seed * 31 + i));
            running = com.alex.test.compat.J21.last(plans).running();
        }
        return plans;
    }

    private static Plan heat(Station station, int ticks, boolean fuel, long seed) {
        return checked(new Batch(station, "cooked_beef", ticks, 0, 2, fuel, false), null, seed);
    }

    private static Plan table(String dish, int ticks, int done, int visit, boolean kiss, Running running) {
        return checked(new Batch(Station.TABLE, dish, ticks, done, visit, false, kiss), running, 0);
    }

    @Test
    void everyBatchLengthHoldsTogether() {
        for (Station station : Station.values()) {
            for (int ticks = 60; ticks <= 1300; ticks++) {
                for (int seed = 0; seed < SEEDS; seed++) {
                    String dish = DISHES.get((ticks + seed) % DISHES.size());
                    boolean fuel = station != Station.TABLE && station != Station.CAMPFIRE && seed % 2 == 0;
                    boolean kiss = seed % 3 == 0;
                    Plan first = checked(new Batch(station, dish, ticks, 0, 2, fuel, kiss), null, seed);
                    checked(new Batch(station, dish, ticks, 1, 2, fuel, kiss), first.running(), seed);
                    checked(new Batch(station, dish, ticks, 1, 2, fuel, false), first.running(), seed);
                    checked(new Batch(station, dish, ticks, 0, 1, fuel, kiss), null, seed);
                }
            }
        }
    }

    @Test
    void theDishDecidesTheTableMove() {
        assertEquals(List.of(COOK_DOUGH_KNEAD), CookMoves.tableClips("bread", 0, 1));
        for (String dish : List.of("cookie", "pumpkin_pie", "sugar")) {
            assertEquals(List.of(COOK_DOUGH_ROLL), CookMoves.tableClips(dish, 0, 1));
        }
        assertEquals(List.of(COOK_STEW_STIR), CookMoves.tableClips("cake", 0, 1));
        assertEquals(List.of(COOK_POLISH), CookMoves.tableClips("golden_carrot", 0, 1));
        assertEquals(List.of(COOK_POLISH), CookMoves.tableClips("golden_apple", 0, 1));
        assertEquals(List.of(COOK_CARVE), CookMoves.tableClips("bowl", 0, 1));
        assertEquals(List.of(COOK_CARVE), CookMoves.tableClips("oak_planks", 0, 1));
        assertEquals(List.of(CRAFT_TABLE), CookMoves.tableClips("dried_kelp", 0, 1));
        assertEquals(List.of(CRAFT_TABLE), CookMoves.tableClips(null, 0, 1));
    }

    @Test
    void aStewIsChoppedThenStirred() {
        for (String stew : List.of("mushroom_stew", "beetroot_soup")) {
            for (int ticks = 80; ticks <= 100; ticks++) {
                Plan one = table(stew, ticks, 0, 1, false, null);
                assertEquals(List.of(COOK_STEW_CHOP, COOK_STEW_STIR), clips(one));
                assertEquals(ticks / 2.0, one.pieces().get(1).start(), 0.5);
            }
            for (int batches = 2; batches <= 9; batches++) {
                int chopped = 0;
                boolean stirring = false;
                for (Plan plan : visit(Station.TABLE, stew, 100, batches, 1)) {
                    assertEquals(1, plan.pieces().size());
                    boolean chop = plan.plays(COOK_STEW_CHOP);
                    assertFalse(chop && stirring, "chopping again after stirring");
                    stirring = !chop;
                    if (chop) chopped++;
                }
                assertTrue(Math.abs(2 * chopped - batches) <= 1, chopped + " of " + batches + " chopped");
            }
        }
    }

    @Test
    void aTableLoopGoesOnOverTheBatches() {
        for (String dish : List.of("bread", "cookie", "sugar", "bowl", "something_else")) {
            for (int ticks = 80; ticks <= 100; ticks++) {
                List<Plan> plans = visit(Station.TABLE, dish, ticks, 5, 1);
                Piece first = com.alex.test.compat.J21.first(com.alex.test.compat.J21.first(plans).pieces());
                assertFalse(first.goesOn());
                for (int i = 1; i < plans.size(); i++) {
                    assertEquals(List.of(new Piece(first.clip(), 0, first.speed(), true)), plans.get(i).pieces());
                }
                assertEquals(5 * ticks, com.alex.test.compat.J21.last(plans).running().played());
            }
        }
    }

    @Test
    void aLoopGoesOnOnlyAtAboutItsOwnSpeed() {
        Running slow = new Running(COOK_DOUGH_KNEAD, 1f, 500);
        assertTrue(com.alex.test.compat.J21.first(table("bread", 95, 1, 3, false, slow).pieces()).goesOn());       // wants 1.05
        assertFalse(com.alex.test.compat.J21.first(table("bread", 80, 1, 3, false, slow).pieces()).goesOn());      // wants 1.25
        assertFalse(com.alex.test.compat.J21.first(table("cookie", 100, 1, 3, false, slow).pieces()).goesOn());    // another move
    }

    @Test
    void aShowpieceEndsHeldUp() {
        for (String dish : List.of("cake", "golden_apple", "golden_carrot", "pumpkin_pie")) {
            for (int ticks = 80; ticks <= 100; ticks++) {
                Plan one = table(dish, ticks, 0, 1, false, null);
                assertEquals(2, one.pieces().size());
                assertEquals(COOK_SHOW_PLATE, com.alex.test.compat.J21.last(one.pieces()).clip());
                assertTrue(com.alex.test.compat.J21.last(one.pieces()).start() >= 28, "hardly any work before the show: " + one);

                List<Plan> plans = visit(Station.TABLE, dish, ticks, 3, 1);
                assertFalse(plans.get(1).plays(COOK_SHOW_PLATE), "only the last batch is held up");
                assertTrue(com.alex.test.compat.J21.first(plans.get(2).pieces()).goesOn());
                assertEquals(1f, com.alex.test.compat.J21.last(plans.get(2).pieces()).speed());
                assertEquals(COOK_SHOW_PLATE, com.alex.test.compat.J21.last(plans.get(2).pieces()).clip());
            }
        }
        assertFalse(table("bread", 100, 0, 1, false, null).plays(COOK_SHOW_PLATE));
        // Hardly longer than the show: the show alone. Shorter: no show, and the cook nods instead.
        assertEquals(List.of(COOK_SHOW_PLATE), clips(table("cake", 70, 0, 1, false, null)));
        assertEquals(List.of(COOK_STEW_STIR), clips(table("cake", 45, 0, 1, false, null)));
    }

    /** Up in the light from clip tick 20 to 52: cut off there, the gold would vanish from the raised hand. */
    @Test
    void theShowNeverCutsThePolishInTheAir() {
        for (int ticks = 80; ticks <= 100; ticks++) {
            for (int batches = 1; batches <= 8; batches++) {
                Running before = null;
                for (Plan plan : visit(Station.TABLE, "golden_apple", ticks, batches, 0)) {
                    if (!plan.plays(COOK_SHOW_PLATE)) {
                        before = plan.running();
                        continue;
                    }
                    Piece polish = com.alex.test.compat.J21.first(plan.pieces());
                    int played = com.alex.test.compat.J21.last(plan.pieces()).start() + (polish.goesOn() ? before.played() : 0);
                    float at = (played * polish.speed() - WORK_BLEND_TICKS) % cycleTicks(COOK_POLISH);
                    assertTrue(at <= 21 || at >= 51, ticks + " ticks, " + batches + " batches: cut at clip tick " + at);
                }
            }
        }
    }

    @Test
    void theKissOpensTheNextBatch() {
        for (int ticks = 80; ticks <= 100; ticks++) {
            Running before = table("bread", ticks, 0, 3, false, null).running();
            Plan kissed = table("bread", ticks, 1, 3, true, before);
            assertEquals(List.of(COOK_CHEFS_KISS, COOK_DOUGH_KNEAD), clips(kissed));
            assertFalse(com.alex.test.compat.J21.last(kissed.pieces()).goesOn(), "the kiss broke the loop off");
            // Then the loop goes on as ever.
            assertTrue(com.alex.test.compat.J21.first(table("bread", ticks, 2, 3, false, kissed.running()).pieces()).goesOn());
        }
        // Not enough time for both: the show stays.
        assertEquals(List.of(COOK_STEW_STIR, COOK_SHOW_PLATE), clips(table("cake", 100, 0, 1, true, null)));
        // Fuel and kiss do not both fit a smoker batch.
        Batch smoker = new Batch(Station.SMOKER, "cooked_beef", 200, 1, 3, false, true);
        assertEquals(COOK_CHEFS_KISS, com.alex.test.compat.J21.first(checked(smoker, null, 1).pieces()).clip());
        smoker = new Batch(Station.SMOKER, "cooked_beef", 200, 1, 3, true, true);
        assertFalse(checked(smoker, null, 1).plays(COOK_CHEFS_KISS));
        Batch fire = new Batch(Station.CAMPFIRE, "cooked_beef", 1200, 1, 3, false, true);
        assertEquals(List.of(COOK_CHEFS_KISS, COOK_PAN_SHAKE, COOK_PAN_FLIP),
                clips(checked(fire, new Running(COOK_PAN_SHAKE, 1f, 60), 1)).subList(0, 3));
    }

    @Test
    void heatBatchesRunFuelInWaitsOut() {
        for (Station station : List.of(Station.FURNACE, Station.SMOKER)) {
            int[] real = REAL_TICKS[station == Station.SMOKER ? 1 : 2];
            for (int ticks = real[0]; ticks <= real[1]; ticks++) {
                for (int seed = 0; seed < SEEDS; seed++) {
                    for (boolean fuel : new boolean[] {true, false}) {
                        List<VillagerAnimationState> clips = new ArrayList<>(clips(heat(station, ticks, fuel, seed)));
                        if (fuel) assertEquals(COOK_FUEL_IN, clips.remove(0));
                        assertEquals(COOK_PEEL_IN, clips.remove(0));
                        assertEquals(COOK_PEEL_OUT, clips.remove(clips.size() - 1));
                        assertTrue(HEAT_WAITS.containsAll(clips), clips.toString());
                        if (station == Station.FURNACE) assertTrue(clips.size() >= 2, "too few waits: " + clips);
                    }
                }
            }
        }
    }

    @Test
    void theFuelGoesInAtTheClipsMoment() {
        // Full speed: 8 ticks of blend and 28 of the clip.
        assertEquals(36, heat(Station.FURNACE, 400, true, 1).fuelInTick());
        // A master's smoker batch is squeezed, the moment with it.
        Plan squeezed = heat(Station.SMOKER, 160, true, 1);
        Piece fuel = com.alex.test.compat.J21.first(squeezed.pieces());
        assertTrue(fuel.speed() > 1f);
        assertEquals(36 / fuel.speed(), squeezed.fuelInTick(), 1.0);
        assertEquals(-1, heat(Station.SMOKER, 160, false, 1).fuelInTick());
    }

    @Test
    void waitsNeverRepeatAndKeepNearTheirSpeed() {
        boolean waved = false;
        for (int ticks = 160; ticks <= 1300; ticks++) {
            for (Station station : List.of(Station.FURNACE, Station.SMOKER)) {
                List<Piece> pieces = heat(station, ticks, ticks % 2 == 0, ticks).pieces();
                for (int i = 1; i < pieces.size(); i++) {
                    VillagerAnimationState clip = pieces.get(i).clip();
                    if (!HEAT_WAITS.contains(clip)) continue;
                    assertTrue(clip != pieces.get(i - 1).clip(), "twice in a row: " + pieces);
                    assertTrue(pieces.get(i).speed() >= 0.84f
                            && pieces.get(i).speed() <= CookMoves.MAX_SQUEEZE + 1e-5f, "wait off its speed: " + pieces);
                    if (clip == COOK_SMOKE_WAVE) {
                        assertEquals(Station.SMOKER, station);
                        waved = true;
                    }
                }
            }
        }
        assertTrue(waved);
    }

    @Test
    void shortHeatBatchesLoseTheWaitsThenTheFoodIn() {
        assertEquals(List.of(COOK_FUEL_IN, COOK_PEEL_IN, COOK_PEEL_OUT), clips(heat(Station.SMOKER, 160, true, 1)));
        assertEquals(List.of(COOK_FUEL_IN, COOK_PEEL_OUT), clips(heat(Station.SMOKER, 120, true, 1)));
        assertEquals(List.of(COOK_PEEL_OUT), clips(heat(Station.SMOKER, 70, true, 1)));
        assertEquals(40, end(com.alex.test.compat.J21.first(heat(Station.FURNACE, 40, true, 1).pieces())));
    }

    @Test
    void aStewOffTheHeatIsHeldUpWhenThereIsTime() {
        Batch furnace = new Batch(Station.FURNACE, "rabbit_stew", 400, 0, 1, true, false);
        assertEquals(COOK_SHOW_PLATE, com.alex.test.compat.J21.last(checked(furnace, null, 1).pieces()).clip());
        Batch smoker = new Batch(Station.SMOKER, "rabbit_stew", 160, 0, 1, true, false);
        assertFalse(checked(smoker, null, 1).plays(COOK_SHOW_PLATE));
        Batch covered = new Batch(Station.FURNACE, "rabbit_stew", 400, 0, 1, true, false, false);
        assertFalse(checked(covered, null, 1).plays(COOK_SHOW_PLATE), "something stands on the oven");
        for (int seed = 0; seed < SEEDS; seed++) {
            Batch fire = new Batch(Station.CAMPFIRE, "rabbit_stew", 960, 0, 1, false, false);
            assertFalse(checked(fire, null, seed).plays(COOK_SHOW_PLATE), "a fire has no top for the plate");
        }
    }

    @Test
    void thePanIsTossedEveryTwoToFourShakes() {
        for (int ticks = 960; ticks <= 1200; ticks += 7) {
            for (int seed = 0; seed < SEEDS; seed++) {
                int since = 0, batch = 0;       // visit ticks: the shaking's start, the batch's start
                List<Integer> shakes = new ArrayList<>();
                for (Plan plan : visit(Station.CAMPFIRE, "cooked_beef", ticks, 5, seed)) {
                    for (Piece piece : plan.pieces()) {
                        assertEquals(1f, piece.speed());
                        if (piece.clip() == COOK_PAN_SHAKE) {
                            assertEquals(batch > 0 && piece.start() == 0 && since < batch, piece.goesOn());
                            if (!piece.goesOn()) since = batch + piece.start();
                            continue;
                        }
                        assertEquals(COOK_PAN_FLIP, piece.clip());
                        int shaken = batch + piece.start() - since - WORK_BLEND_TICKS;
                        assertEquals(0, shaken % COOK_PAN_SHAKE_TICKS, "tossed in mid shake");
                        shakes.add(shaken / COOK_PAN_SHAKE_TICKS);
                        since = batch + end(piece);
                    }
                    batch += ticks;
                }
                assertTrue(shakes.stream().allMatch(n -> n >= CookMoves.MIN_SHAKES && n <= CookMoves.MAX_SHAKES),
                        shakes.toString());
                assertTrue(shakes.stream().distinct().count() > 1, "always the same number: " + shakes);
            }
        }
    }

    @Test
    void theFoodTurnsCookedInTheAir() {
        for (int seed = 0; seed < 50; seed++) {
            for (Plan plan : visit(Station.CAMPFIRE, "cooked_beef", 960 + 4 * seed, 3, seed)) {
                int half = (960 + 4 * seed) / 2, best = Integer.MAX_VALUE, up = WORK_BLEND_TICKS + 12;   // highest at 0.60 s
                List<Piece> tosses = only(plan.pieces(), COOK_PAN_FLIP);
                assertTrue(tosses.stream().anyMatch(toss -> toss.start() + up == plan.cookedTick()), plan.toString());
                for (Piece toss : tosses) best = Math.min(best, Math.abs(toss.start() + up - half));
                assertEquals(best, Math.abs(plan.cookedTick() - half), "not the toss nearest the middle: " + plan);
                assertTrue(best <= 124, "far from the middle: " + plan);
            }
        }
        // Too short for a toss: at half time.
        assertEquals(40, checked(new Batch(Station.CAMPFIRE, "cooked_beef", 80, 0, 1, false, false), null, 1).cookedTick());
    }

    @Test
    void onlyALoopIsLeftRunning() {
        assertNull(heat(Station.FURNACE, 400, true, 1).running());
        assertNull(table("cake", 100, 0, 1, false, null).running());
        assertNotNull(table("cake", 100, 0, 2, false, null).running());
    }

    @Test
    void realBatchLengthsAreTheOnesTested() {
        int[] level1 = {CookBalance.TABLE_TICKS, CookBalance.SMOKER_TICKS, CookBalance.FURNACE_TICKS, CookBalance.CAMPFIRE_TICKS};
        for (int i = 0; i < level1.length; i++) {
            assertEquals(REAL_TICKS[i][1], CookBalance.batchTicks(1, level1[i]));
            assertEquals(REAL_TICKS[i][0], CookBalance.batchTicks(100, level1[i]));
        }
    }
}
