package com.alex.test.village.villagers.builder.craft;

import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Book;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Floor;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Kind;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Lot;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Plan;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Recipe;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Stations;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner.Why;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Toy recipes for {@link MaterialPlanner}: no Minecraft, items are plain names. */
class MaterialPlannerTest {

    private static final Stations ALL = new Stations(true, true, true);
    private static final Stations NO_CUTTER = new Stations(true, false, true);
    private static final Stations NO_FURNACE = new Stations(true, true, false);
    private static final int PACK = 27;

    /** One recipe; each slot is "a" or "a|b" for any of a, b. */
    private static Recipe recipe(Kind kind, String result, int count, String... slots) {
        List<List<String>> parsed = new ArrayList<>();
        for (String slot : slots) parsed.add(List.of(slot.split("\\|")));
        return new Recipe(kind, parsed, result, count);
    }

    private static Book book(Recipe... recipes) {
        Map<String, List<Recipe>> byResult = new HashMap<>();
        for (Recipe r : recipes) byResult.computeIfAbsent(r.result(), k -> new ArrayList<>()).add(r);
        return new Book(byResult, Map.of("coal", 8.0, "oak_log", 1.5, "oak_planks", 1.5), Map.of("bed", 1));
    }

    private static final Recipe SMELT_STONE = recipe(Kind.SMELT, "stone", 1, "cobblestone");
    private static final Recipe CUT_BRICKS = recipe(Kind.CUT, "stone_bricks", 1, "stone");
    private static final Recipe CRAFT_BRICKS = recipe(Kind.CRAFT, "stone_bricks", 4, "stone", "stone", "stone", "stone");
    private static final Recipe PLANKS = recipe(Kind.CRAFT, "oak_planks", 4, "oak_log");
    private static final Recipe SPRUCE_PLANKS = recipe(Kind.CRAFT, "spruce_planks", 4, "spruce_log");
    private static final Recipe STAIRS = recipe(Kind.CRAFT, "oak_stairs", 4,
            "oak_planks", "oak_planks", "oak_planks", "oak_planks", "oak_planks", "oak_planks");
    private static final Recipe STICKS = recipe(Kind.CRAFT, "stick", 4, "oak_planks|spruce_planks", "oak_planks|spruce_planks");

    private static final Book STONE = book(SMELT_STONE, CUT_BRICKS, CRAFT_BRICKS);
    private static final Book WOOD = book(PLANKS, SPRUCE_PLANKS, STAIRS, STICKS);

    private static Plan plan(Book book, Map<String, Integer> ledger, Stations stations, String item, int wanted) {
        return MaterialPlanner.plan(book, ledger, stations, item, wanted, PACK);
    }

    // ---- stone ----

    @Test
    void cobblestoneIsSmeltedThenCut() {
        Plan plan = plan(STONE, Map.of("cobblestone", 64, "coal", 20), ALL, "stone_bricks", 64);
        assertEquals(64, plan.makes());
        assertEquals(Why.NONE, plan.why());
        assertEquals(2, plan.steps().size());
        assertEquals(SMELT_STONE, plan.steps().get(0).recipe(), "the input is made first");
        assertEquals(CUT_BRICKS, plan.steps().get(1).recipe(), "the stonecutter before the table");
        assertEquals(Map.of("cobblestone", 64), plan.takes());
        assertEquals(Map.of("coal", 8), plan.fuel(), "8 smelts a coal");
    }

    @Test
    void withoutSmeltingOnlyStoneIsCut() {
        Book noFurnace = STONE.without(Kind.SMELT);
        Plan fromCobble = plan(noFurnace, Map.of("cobblestone", 64, "coal", 20), ALL, "stone_bricks", 64);
        assertEquals(0, fromCobble.makes(), "cobblestone needs the furnace");
        assertEquals(Why.NO_INPUTS, fromCobble.why());
        Plan fromStone = plan(noFurnace, Map.of("stone", 64), ALL, "stone_bricks", 64);
        assertEquals(64, fromStone.makes());
        assertTrue(noFurnace.recipesFor("stone").isEmpty());
    }

    @Test
    void withoutAStonecutterTheTableCuts() {
        Plan plan = plan(STONE, Map.of("cobblestone", 64, "coal", 20), NO_CUTTER, "stone_bricks", 64);
        assertEquals(64, plan.makes());
        assertEquals(CRAFT_BRICKS, plan.steps().get(1).recipe());
        assertEquals(16, plan.steps().get(1).runs());
    }

    @Test
    void noFurnaceSaysSo() {
        Plan plan = plan(STONE, Map.of("cobblestone", 64, "coal", 20), NO_FURNACE, "stone", 64);
        assertEquals(0, plan.makes());
        assertEquals(Why.NO_FURNACE, plan.why());
        assertTrue(plan.takes().isEmpty(), "a run that can't finish takes nothing");
    }

    @Test
    void noFuelSaysSo() {
        Plan plan = plan(STONE, Map.of("cobblestone", 64), ALL, "stone", 64);
        assertEquals(0, plan.makes());
        assertEquals(Why.NO_FUEL, plan.why());
    }

    @Test
    void partOfTheFuelMakesPart() {
        Plan plan = plan(STONE, Map.of("cobblestone", 64, "coal", 2), ALL, "stone", 64);
        assertEquals(16, plan.makes());
        assertEquals(Why.NO_FUEL, plan.why());
        assertEquals(Map.of("coal", 2), plan.fuel());
    }

    @Test
    void woodBurnsWhenThereIsNoCoal() {
        Plan plan = plan(STONE, Map.of("cobblestone", 3, "oak_planks", 10), ALL, "stone", 3);
        assertEquals(3, plan.makes());
        assertEquals(Map.of("oak_planks", 2), plan.fuel(), "1.5 smelts a plank: 2 planks for 3");
    }

    @Test
    void nothingToMakeItFrom() {
        Plan plan = plan(STONE, Map.of("coal", 20), ALL, "stone_bricks", 64);
        assertEquals(0, plan.makes());
        assertEquals(Why.NO_INPUTS, plan.why());
    }

    @Test
    void noRecipe() {
        assertEquals(Why.NO_RECIPE, plan(STONE, Map.of("cobblestone", 64), ALL, "glass", 8).why());
    }

    // ---- wood ----

    @Test
    void logsBecomePlanksThenStairs() {
        Plan plan = plan(WOOD, Map.of("oak_log", 32), ALL, "oak_stairs", 64);
        assertEquals(64, plan.makes());
        assertEquals(PLANKS, plan.steps().get(0).recipe());
        assertEquals(Map.of("oak_log", 24), plan.takes(), "16 runs of 6 planks = 96 planks = 24 logs");
        assertTrue(plan.leftover().isEmpty());
    }

    @Test
    void partialRunsKeepTheLeftoverPlanks() {
        Plan plan = plan(WOOD, Map.of("oak_log", 5), ALL, "oak_stairs", 64);
        assertEquals(12, plan.makes(), "20 planks make 3 runs of 6");
        assertEquals(Why.NO_INPUTS, plan.why());
        assertEquals(Map.of("oak_planks", 2), plan.leftover());
    }

    @Test
    void aRunMayGiveALittleMore() {
        Plan plan = plan(WOOD, Map.of("oak_planks", 20), ALL, "oak_stairs", 6);
        assertEquals(8, plan.makes());
        assertEquals(Map.of("oak_planks", 12), plan.takes());
    }

    @Test
    void anyPlanksTakesTheBiggestPile() {
        Plan plan = plan(WOOD, Map.of("oak_planks", 3, "spruce_planks", 10), ALL, "stick", 4);
        assertEquals(Map.of("spruce_planks", 2), plan.takes());
    }

    @Test
    void anyPlanksMadeFromTheBiggestLogPile() {
        Plan plan = plan(WOOD, Map.of("oak_log", 1, "spruce_log", 8), ALL, "stick", 4);
        assertEquals(Map.of("spruce_log", 1), plan.takes());
    }

    // ---- made from one block (stairs, slabs) ----

    private static final Book STEPS = book(recipe(Kind.CRAFT, "stone_stairs", 4, repeat("stone", 6)),
            recipe(Kind.CUT, "stone_stairs", 1, "stone"), recipe(Kind.CRAFT, "stone_slab", 6, "stone", "stone", "stone"),
            recipe(Kind.CUT, "stone_slab", 2, "stone"));

    @Test
    void stairsTakeSixBlocksForFour() {
        assertEquals(6, MaterialPlanner.baseFor(WOOD, ALL, "oak_stairs", "oak_planks", 4));
        assertEquals(12, MaterialPlanner.baseFor(WOOD, ALL, "oak_stairs", "oak_planks", 5), "a run gives 4");
        assertEquals(List.of("oak_planks"), MaterialPlanner.bases(WOOD, ALL, "oak_stairs"));
        assertEquals(0, MaterialPlanner.baseFor(WOOD, ALL, "oak_stairs", "oak_log", 4), "logs go through planks first");
        assertEquals(0, MaterialPlanner.baseFor(WOOD, ALL, "oak_stairs", "oak_planks", 0));
    }

    @Test
    void slabsTakeThreeBlocksForSix() {
        assertEquals(3, MaterialPlanner.baseFor(STEPS, NO_CUTTER, "stone_slab", "stone", 6));
        assertEquals(6, MaterialPlanner.baseFor(STEPS, NO_CUTTER, "stone_slab", "stone", 7));
        assertEquals(4, MaterialPlanner.baseFor(STEPS, ALL, "stone_slab", "stone", 7), "the stonecutter: 1 for 2");
        assertEquals(7, MaterialPlanner.baseFor(STEPS, ALL, "stone_stairs", "stone", 7), "the stonecutter: 1 for 1");
        assertEquals(12, MaterialPlanner.baseFor(STEPS, NO_CUTTER, "stone_stairs", "stone", 7));
        assertEquals(0, MaterialPlanner.baseFor(STEPS, new Stations(false, false, true), "stone_slab", "stone", 6),
                "no table and no stonecutter");
    }

    @Test
    void givenBlocksBeyondTheirOwnNeedMakeTheStairs() {
        // 18 planks given; the orders place 6 planks as they are, so 12 make the 8 stairs.
        Map<String, Integer> given = MaterialPlanner.spare(Map.of("oak_planks", 18), Map.of(),
                Map.of("oak_planks", 6, "oak_stairs", 8), List.of(), item -> false, item -> false, false);
        Plan stairs = plan(WOOD, given, ALL, "oak_stairs", 8);
        assertEquals(8, stairs.makes());
        assertEquals(Map.of("oak_planks", 12), stairs.takes());
        Plan slabs = plan(STEPS, Map.of("stone", 3), NO_CUTTER, "stone_slab", 6);
        assertEquals(6, slabs.makes());
        assertEquals(Map.of("stone", 3), slabs.takes());
    }

    // ---- limits ----

    @Test
    void noLoops() {
        Book iron = book(recipe(Kind.CRAFT, "iron_block", 1, repeat("iron_ingot", 9)),
                recipe(Kind.CRAFT, "iron_ingot", 9, "iron_block"));
        Plan plan = plan(iron, Map.of("iron_block", 4), ALL, "iron_block", 1);
        assertEquals(0, plan.makes(), "an iron block is never made from iron blocks");
        assertEquals(9, plan(iron, Map.of("iron_block", 4), ALL, "iron_ingot", 9).makes());
    }

    @Test
    void chainsStopAtFourSteps() {
        Book chain = book(recipe(Kind.CRAFT, "a", 1, "b"), recipe(Kind.CRAFT, "b", 1, "c"),
                recipe(Kind.CRAFT, "c", 1, "d"), recipe(Kind.CRAFT, "d", 1, "e"), recipe(Kind.CRAFT, "e", 1, "f"));
        assertEquals(1, plan(chain, Map.of("e", 1), ALL, "a", 1).makes(), "four steps");
        assertEquals(0, plan(chain, Map.of("f", 1), ALL, "a", 1).makes(), "five steps");
    }

    @Test
    void neverMoreThanFitsInThePack() {
        Map<String, Integer> ledger = Map.of("cobblestone", 256, "coal", 64);
        assertEquals(Why.PACK_FULL, MaterialPlanner.plan(STONE, ledger, ALL, "stone", 64, 2).why(),
                "cobblestone, coal and stone need 3 slots");
        Plan three = MaterialPlanner.plan(STONE, ledger, ALL, "stone", 128, 3);
        assertEquals(64, three.makes());
        assertEquals(Why.PACK_FULL, three.why());
    }

    @Test
    void unstackableResultsCountSlotEach() {
        Book beds = book(recipe(Kind.CRAFT, "bed", 1, "wool", "wool", "wool", "oak_planks", "oak_planks", "oak_planks"));
        Plan plan = MaterialPlanner.plan(beds, Map.of("wool", 30, "oak_planks", 30), ALL, "bed", 10, 6);
        assertEquals(4, plan.makes(), "wool and planks take 2 slots, each bed 1");
    }

    // ---- what may be used ----

    private static final List<Floor> FLOORS = List.of(new Floor(Set.of("coal", "charcoal"), 16),
            new Floor(Set.of("oak_log", "spruce_log"), 32), new Floor(Set.of("iron_ingot"), 16));

    private static Map<String, Integer> spare(Map<String, Integer> stored, Map<String, Integer> ordersNeed,
                                              boolean useValuables) {
        return MaterialPlanner.spare(stored, Map.of(), ordersNeed, FLOORS,
                item -> item.equals("emerald") || item.equals("bread") || item.equals("wheat_seeds"),
                item -> item.contains("gold") || item.contains("diamond"), useValuables);
    }

    @Test
    void whatOrdersNeedAsItIsStays() {
        Map<String, Integer> ledger = spare(Map.of("stone", 60), Map.of("stone", 50), false);
        assertEquals(Map.of("stone", 10), ledger, "both orders' 50 stone stay");
        assertEquals(8, plan(STONE, ledger, NO_CUTTER, "stone_bricks", 64).makes());
    }

    @Test
    void theCarriedPackCounts() {
        Map<String, Integer> ledger = MaterialPlanner.spare(Map.of("stone", 4), Map.of("stone", 4), Map.of(), List.of(),
                item -> false, item -> false, false);
        assertEquals(Map.of("stone", 8), ledger);
    }

    @Test
    void floorsKeepTheLastFuelWoodAndIron() {
        Map<String, Integer> ledger = spare(Map.of("coal", 20, "oak_log", 40, "spruce_log", 10, "iron_ingot", 16),
                Map.of(), false);
        assertEquals(Map.of("coal", 4, "oak_log", 8, "spruce_log", 10), ledger, "kept from the big log pile, the small one can be used");
        assertEquals(Map.of("oak_log", 368, "spruce_log", 30), spare(Map.of("oak_log", 400, "spruce_log", 30), Map.of(), false),
                "spruce planks can be made too");
        assertEquals(Map.of(), spare(Map.of("oak_log", 20, "spruce_log", 12), Map.of(), false), "the last 32 of all kinds");
    }

    @Test
    void valuablesOnlyWhenAllowed() {
        Map<String, Integer> stored = Map.of("gold_ingot", 10, "stone", 5);
        assertFalse(spare(stored, Map.of(), false).containsKey("gold_ingot"));
        assertEquals(10, spare(stored, Map.of(), true).get("gold_ingot"));
    }

    @Test
    void emeraldsFoodAndSeedsNever() {
        Map<String, Integer> ledger = spare(Map.of("emerald", 64, "bread", 9, "wheat_seeds", 30, "stone", 1), Map.of(), true);
        assertEquals(Map.of("stone", 1), ledger);
    }

    @Test
    void givenLedgersHaveNoFloors() {
        Map<String, Integer> given = MaterialPlanner.spare(Map.of("coal", 2, "cobblestone", 16), Map.of(), Map.of(),
                List.of(), item -> false, item -> false, false);
        assertEquals(16, plan(STONE, given, ALL, "stone", 16).makes(), "given coal is used to its last piece");
        Map<String, Integer> village = spare(Map.of("coal", 2, "cobblestone", 16), Map.of(), false);
        assertEquals(Why.NO_FUEL, plan(STONE, village, ALL, "stone", 16).why(), "the village keeps its last 16");
    }

    // ---- the order of the work ----

    /** Works the plan out of a pack that holds just what it brings; the most slots that ever took. */
    private static int work(Book book, Plan plan) {
        Map<String, Integer> pack = new HashMap<>(plan.brings());
        int most = 0;
        for (Lot lot : MaterialPlanner.lots(book, plan, 8)) {
            lot.uses().forEach((item, n) -> {
                assertTrue(pack.getOrDefault(item, 0) >= n, lot.recipe().result() + " lacks " + n + " " + item + " of " + pack);
                pack.merge(item, -n, Integer::sum);
            });
            pack.merge(lot.recipe().result(), lot.gives(), Integer::sum);
            most = Math.max(most, pack.values().stream().mapToInt(n -> (n + 63) / 64).sum());
        }
        assertTrue(pack.getOrDefault(plan.item(), 0) >= plan.makes());
        return most;
    }

    @Test
    void aFewPlanksInStorageDoNotPutTheStairsBeforeTheOtherPlanks() {
        Plan plan = plan(WOOD, Map.of("oak_planks", 6, "oak_log", 40), NO_FURNACE, "oak_stairs", 64);
        assertEquals(64, plan.makes());
        assertEquals(List.of("oak_planks", "oak_stairs"), plan.steps().stream().map(s -> s.recipe().result()).toList());
        work(WOOD, plan);
    }

    @Test
    void aFewStonesInStorageDoNotPutTheCuttingBeforeTheFurnace() {
        Plan plan = plan(STONE, Map.of("stone", 3, "cobblestone", 40, "coal", 9), ALL, "stone_bricks", 20);
        assertEquals(20, plan.makes());
        assertEquals(List.of(Kind.SMELT, Kind.CUT), plan.steps().stream().map(s -> s.recipe().kind()).toList());
        work(STONE, plan);
    }

    @Test
    void twoThingsMadeOfEachOtherNeverWaitForOneAnother() {
        Recipe nuggets = recipe(Kind.CRAFT, "nugget", 9, "ingot"), ingot = recipe(Kind.CRAFT, "ingot", 1, repeat("nugget", 9));
        Book iron = book(nuggets, ingot, recipe(Kind.CRAFT, "chain", 1, "nugget", "ingot", "nugget"),
                recipe(Kind.CRAFT, "lamp", 1, repeat("nugget", 5)), recipe(Kind.CRAFT, "both", 1, "chain", "lamp", "ingot"));
        for (int nug = 0; nug < 40; nug++) for (int ing = 0; ing < 12; ing++) {
            for (String item : List.of("chain", "both")) {
                Plan plan = plan(iron, Map.of("nugget", nug, "ingot", ing), NO_FURNACE, item, 9);
                if (plan.any()) work(iron, plan);
            }
        }
    }

    @Test
    void halfwayThingsNeedRoomInThePackToo() {
        // 64 gates: planks and sticks lie in the pack at once.
        Book gates = book(PLANKS, STICKS, recipe(Kind.CRAFT, "gate", 1, "stick", "oak_planks", "stick", "stick", "oak_planks", "stick"));
        for (int slots = 1; slots < 12; slots++) {
            Plan plan = MaterialPlanner.plan(gates, Map.of("oak_log", 200), NO_FURNACE, "gate", 64, slots);
            if (plan.any()) assertTrue(work(gates, plan) <= slots, plan.makes() + " gates in " + slots + " slots");
        }
        assertEquals(64, MaterialPlanner.plan(gates, Map.of("oak_log", 200), NO_FURNACE, "gate", 64, PACK).makes());
    }

    // ---- the work in lots ----

    @Test
    void aSmeltIsDoneInLotsWithTheirOwnFuel() {
        Plan plan = plan(STONE, Map.of("cobblestone", 20, "coal", 20), NO_CUTTER, "stone_bricks", 20);
        List<Lot> lots = MaterialPlanner.lots(STONE, plan, 8);
        assertEquals(List.of(8, 8, 4, 5), lots.stream().map(Lot::runs).toList(), "20 smelts, then 5 crafts in one go");
        assertEquals(Map.of("cobblestone", 8, "coal", 1), lots.get(0).uses());
        assertEquals(Map.of("cobblestone", 8, "coal", 1), lots.get(1).uses());
        assertEquals(Map.of("cobblestone", 4, "coal", 1), lots.get(2).uses());
        assertEquals(Map.of("stone", 20), lots.get(3).uses());
        assertEquals(4, lots.get(2).gives());
        assertEquals(20, lots.get(3).gives());
        assertEquals(Map.of("cobblestone", 20, "coal", 3), plan.brings());
    }

    @Test
    void whatStillBurnsServesTheNextLot() {
        Plan plan = plan(STONE, Map.of("cobblestone", 5, "oak_planks", 9), ALL, "stone", 5);
        assertEquals(Map.of("oak_planks", 4), plan.fuel(), "1.5 smelts a plank");
        List<Lot> lots = MaterialPlanner.lots(STONE, plan, 2);
        assertEquals(List.of(2, 1, 1), lots.stream().map(lot -> lot.uses().get("oak_planks")).toList());
    }

    @Test
    void aLotMayTakeTwoKindsAndTwoFuels() {
        Book glass = book(recipe(Kind.SMELT, "glass", 1, "sand|red_sand"));
        Plan plan = plan(glass, Map.of("sand", 6, "red_sand", 4, "coal", 1, "oak_planks", 5), ALL, "glass", 10);
        assertEquals(10, plan.makes());
        List<Lot> lots = MaterialPlanner.lots(glass, plan, 8);
        assertEquals(Map.of("sand", 6, "red_sand", 2, "coal", 1), lots.get(0).uses());
        assertEquals(Map.of("red_sand", 2, "oak_planks", 2), lots.get(1).uses());
    }

    @Test
    void whatIsSmeltedMayBurnToo() {
        Book charcoal = book(recipe(Kind.SMELT, "charcoal", 1, "oak_log"));
        Plan plan = plan(charcoal, Map.of("oak_log", 10), ALL, "charcoal", 3);
        assertEquals(Map.of("oak_log", 5), plan.brings(), "3 to smelt, 2 to burn");
        assertEquals(List.of(Map.of("oak_log", 5)), MaterialPlanner.lots(charcoal, plan, 8).stream().map(Lot::uses).toList());
    }

    @Test
    void oneFireServesTwoSmeltsInARow() {
        Book smooth = book(SMELT_STONE, recipe(Kind.SMELT, "smooth_stone", 1, "stone"));
        Plan plan = plan(smooth, Map.of("cobblestone", 4, "coal", 9), ALL, "smooth_stone", 4);
        assertEquals(Map.of("coal", 1), plan.fuel());
        List<Lot> lots = MaterialPlanner.lots(smooth, plan, 8);
        assertEquals(Map.of("cobblestone", 4, "coal", 1), lots.get(0).uses());
        assertEquals(Map.of("stone", 4), lots.get(1).uses());
    }

    // ---- many kinds out of one ledger (the desk's "can make") ----

    private static Map<String, Integer> wants(Object... pairs) {
        Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], (Integer) pairs[i + 1]);
        return out;
    }

    @Test
    void whatOneKindTakesIsGoneForTheNext() {
        // 6 planks for 4 stairs, twice: the third four find nothing.
        assertEquals(Map.of("oak_stairs", 8), MaterialPlanner.makes(WOOD, Map.of("oak_planks", 13), NO_FURNACE,
                wants("oak_stairs", 12, "stick", 40)), "one plank is left, a stick takes two");
        assertEquals(Map.of("stick", 24), MaterialPlanner.makes(WOOD, Map.of("oak_planks", 13), NO_FURNACE,
                wants("stick", 40, "oak_stairs", 12)), "the first in the list goes first");
    }

    @Test
    void whatAStepLeavesOverServesTheNext() {
        // Two logs are 8 planks: 6 for the stairs, the last 2 are 4 sticks.
        assertEquals(Map.of("oak_stairs", 4, "stick", 4), MaterialPlanner.makes(WOOD, Map.of("oak_log", 2), NO_FURNACE,
                wants("oak_stairs", 4, "stick", 4)));
    }

    @Test
    void theRestIsMadeAnotherWay() {
        // 8 cut from stone; then the stone is gone and the bricks' other way takes stone too, so 8 it stays.
        assertEquals(Map.of("stone_bricks", 8), MaterialPlanner.makes(STONE, Map.of("stone", 8), NO_FURNACE,
                wants("stone_bricks", 20)));
        Book twoWays = book(recipe(Kind.CUT, "slab", 2, "stone"), recipe(Kind.CRAFT, "slab", 1, "gravel"));
        assertEquals(Map.of("slab", 9), MaterialPlanner.makes(twoWays, Map.of("stone", 3, "gravel", 5), NO_FURNACE,
                wants("slab", 9)), "6 cut, 3 crafted");
    }

    @Test
    void neverMoreThanWantedAndNothingForNothing() {
        assertEquals(Map.of("oak_planks", 5), MaterialPlanner.makes(WOOD, Map.of("oak_log", 9), NO_FURNACE,
                wants("oak_planks", 5)));
        assertEquals(Map.of(), MaterialPlanner.makes(WOOD, Map.of("dirt", 9), NO_FURNACE, wants("oak_planks", 5)));
        assertEquals(Map.of(), MaterialPlanner.makes(WOOD, Map.of(), NO_FURNACE, wants("oak_planks", 5, "stick", 1)));
    }

    private static String[] repeat(String item, int times) {
        String[] out = new String[times];
        Arrays.fill(out, item);
        return out;
    }
}
