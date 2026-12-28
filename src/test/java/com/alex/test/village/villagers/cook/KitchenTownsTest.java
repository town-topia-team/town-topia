package com.alex.test.village.villagers.cook;

import com.alex.test.village.stats.MealVariety;
import com.alex.test.village.villagers.cook.KitchenBrain.Dish;
import com.alex.test.village.villagers.cook.KitchenBrain.Kind;
import com.alex.test.village.villagers.cook.KitchenTowns.Result;
import com.alex.test.village.villagers.cook.KitchenTowns.Town;
import com.alex.test.village.villagers.supplies.LunchPacker;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Whether villages eat well with the rules as they are now: random villages ({@link KitchenTowns}),
 * judged by the middle one and by the worst tenth. The marks stand a little under what the rules
 * reached on 12-25; when a change drops below one, the change made villages eat worse. Never tune
 * the rules to one village or one save.
 */
class KitchenTownsTest {

    private static final int TOWNS = 120;

    @Test
    void mostVillagesLiveOnRealMeals() {
        List<Result> results = report("any village", KitchenTowns.run(KitchenTowns.random(TOWNS, 11), 6, 18));
        assertTrue(KitchenTowns.at(results, Result::meals, .5) >= 90, "middle village: too few real meals");
        assertTrue(KitchenTowns.at(results, Result::meals, .1) >= 53, "worst tenth: too few real meals");
        assertTrue(KitchenTowns.at(results, Result::raw, .9) <= 45, "worst tenth: too much raw food");
        assertTrue(KitchenTowns.at(results, Result::hungry, .9) <= 5, "worst tenth: goes hungry");
        assertTrue(KitchenTowns.at(results, Result::threeDishes, .5) >= 74, "middle village: eats the same every day");
    }

    @Test
    void brandNewVillagesGetGoing() {
        for (int stove = 0; stove <= 1; stove++) {
            int kitchen = stove;
            List<Town> towns = KitchenTowns.random(TOWNS, 77).stream().map(town -> KitchenTowns.brandNew(town, kitchen)).toList();
            List<Result> results = report(stove == 0 ? "new, campfire" : "new, furnace", KitchenTowns.run(towns, 2, 9));
            assertTrue(KitchenTowns.at(results, Result::meals, .5) >= 84, "middle new village: too few real meals");
        }
    }

    @Test
    void villagesGetOverBadLuck() {
        List<Town> dry = KitchenTowns.random(TOWNS, 5);
        for (Town town : dry) { town.dryFrom = 6; town.dryTo = 8; }
        assertTrue(KitchenTowns.at(report("two days without harvest", KitchenTowns.run(dry, 6, 14)), Result::meals, .5) >= 86);
        List<Town> alone = KitchenTowns.random(TOWNS, 5);
        for (Town town : alone) { town.noCookFrom = 6; town.noCookTo = 9; }
        assertTrue(KitchenTowns.at(report("three days without a cook", KitchenTowns.run(alone, 6, 14)), Result::meals, .5) >= 72);
    }

    private static List<Result> report(String what, List<Result> results) {
        System.out.printf(java.util.Locale.ROOT, "[KitchenTowns] %s: real meals %.0f%% (worst tenth %.0f), raw %.0f (%.0f), hungry %.1f (%.1f), 3+ dishes %.0f (%.0f), mood %.0f (%.0f)%n", what,
                KitchenTowns.at(results, Result::meals, .5), KitchenTowns.at(results, Result::meals, .1),
                KitchenTowns.at(results, Result::raw, .5), KitchenTowns.at(results, Result::raw, .9),
                KitchenTowns.at(results, Result::hungry, .5), KitchenTowns.at(results, Result::hungry, .9),
                KitchenTowns.at(results, Result::threeDishes, .5), KitchenTowns.at(results, Result::threeDishes, .1),
                KitchenTowns.at(results, Result::mood, .5), KitchenTowns.at(results, Result::mood, .1));
        return results;
    }

    // ------------------------------------------------------------------ the rules one by one

    private static Dish dish(String id, Kind kind, double nutrition, double joy, double have, double batches) {
        Dish dish = new Dish(id, kind, 1, nutrition, kind == Kind.BREAD);
        dish.joy = joy;
        dish.have = have;
        dish.batches = dish.ready = batches;
        dish.ticks = 100;
        return dish;
    }

    private static KitchenBrain.Pick choose(int people, double wheat, Dish... dishes) {
        return KitchenBrain.choose(KitchenBrain.look(people, wheat, List.of(dishes)),
                new KitchenBrain.Trip(400, true, 8, 32, 9000));
    }

    @Test
    void aFedVillageGetsTheDishItHasNoneOf() {
        KitchenBrain.Pick pick = choose(10, 0,
                dish("steak", Kind.MEAL, 10, 1, 40, 50), dish("carrot_soup", Kind.MEAL, 9, 3, 0, 20));
        assertNotNull(pick);
        assertEquals("carrot_soup", pick.dish().id);
    }

    @Test
    void aHungryVillageGetsFillingFood() {
        KitchenBrain.Pick pick = choose(10, 0,
                dish("steak", Kind.MEAL, 10, 1, 0, 50), dish("small_treat", Kind.TREAT, 2, 2, 0, 50));
        assertNotNull(pick);
        assertEquals("steak", pick.dish().id);
    }

    @Test
    void fullShelvesMeanNothingToCook() {
        assertNull(choose(10, 0, dish("steak", Kind.MEAL, 10, 1, 200, 50), dish("pie", Kind.MEAL, 12, 5, 200, 50)));
    }

    @Test
    void anotherDishMakesTheOutlookBetter() {
        List<Dish> one = new ArrayList<>(List.of(dish("steak", Kind.MEAL, 10, 1, 0, 20)));
        double before = KitchenOutlook.score(10, 0, one, 400, 1, 8, 32);
        one.add(dish("carrot_soup", Kind.MEAL, 9, 2, 0, 20));
        assertTrue(KitchenOutlook.score(10, 0, one, 400, 1, 8, 32) > before);
    }

    @Test
    void aFarmerFullOfCarrotsSwapsThemForMeals() {
        int[] after = pack(10, LunchPacker.kinds(1, 3, LunchPacker.MAX_KINDS, true), 0,
                food("carrot", LunchPacker.Kind.CROP, 100, 16), food("steak", LunchPacker.Kind.MEAL, 60, 0));
        assertTrue(after[1] > 0, "still lives on carrots");
        assertTrue(after[0] + after[1] >= 8, "leaves with too little");
    }

    @Test
    void nobodyLeavesShortOfFoodOrWithoutAMeal() {
        for (int bread = 1; bread <= 60; bread++) {
            for (int people : new int[] {3, 10, 60}) {
                int[] after = pack(people, 5, 0, food("carrot", LunchPacker.Kind.CROP, 30, 16), food("bread", LunchPacker.Kind.MEAL, bread, 0));
                assertTrue(after[0] + after[1] >= 8, bread + " bread for " + people);
                assertTrue(after[1] > 0, "no bread out of " + bread + " for " + people);
            }
        }
    }

    @Test
    void aSecondLookOnTheSameVisitTakesNothingMore() {
        int[] first = pack(10, 5, 0, food("carrot", LunchPacker.Kind.CROP, 30, 16), food("bread", LunchPacker.Kind.MEAL, 40, 0));
        int[] second = pack(10, 5, 0, food("carrot", LunchPacker.Kind.CROP, 46 - first[0], first[0]),
                food("bread", LunchPacker.Kind.MEAL, 40 - first[1], first[1]));
        assertArrayEquals(first, second);
    }

    @Test
    void aFarmerPutsNoCropsOnTopOfItsPlantingCarrots() {
        assertEquals(0, pack(60, 2, 16, food("carrot", LunchPacker.Kind.CROP, 5000, 0))[0]);
        int[] after = pack(60, 2, 16, food("carrot", LunchPacker.Kind.CROP, 5000, 0), food("bread", LunchPacker.Kind.MEAL, 5000, 0));
        assertArrayEquals(new int[] {0, 16}, after);
    }

    @Test
    void aWholeStackOfCropsGoesOnlyForEnoughMeals() {
        int kinds = LunchPacker.kinds(1, 1, LunchPacker.MAX_KINDS, true);
        assertArrayEquals(new int[] {16, 0}, pack(60, kinds, 0,
                food("beetroot", LunchPacker.Kind.CROP, 0, 16), food("bread", LunchPacker.Kind.MEAL, 1, 0)));
        assertArrayEquals(new int[] {0, 16}, pack(10, kinds, 0,
                food("beetroot", LunchPacker.Kind.CROP, 0, 16), food("bread", LunchPacker.Kind.MEAL, 500, 0)));
    }

    @Test
    void onlyRawMeatStillMakesALunch() {
        assertTrue(pack(20, 5, 0, food("beef", LunchPacker.Kind.LAST, 200, 0))[0] > 4, "low on food again at once");
        assertEquals(0, pack(20, 5, 0, food("beef", LunchPacker.Kind.LAST, 200, 0), food("bread", LunchPacker.Kind.MEAL, 200, 0))[0]);
    }

    @Test
    void oneDishFillsThePackWhenThereIsNothingElse() {
        assertEquals(LunchPacker.FULL, pack(10, 5, 0, food("bread", LunchPacker.Kind.MEAL, 500, 0))[0]);
    }

    @Test
    void aHarvestInThePackIsNoReasonToPileUpMeals() {
        int[] after = pack(10, 5, 0, food("beetroot", LunchPacker.Kind.CROP, 0, 64),
                food("bread", LunchPacker.Kind.MEAL, 5000, 0), food("pie", LunchPacker.Kind.MEAL, 5000, 0), food("steak", LunchPacker.Kind.MEAL, 5000, 0));
        assertEquals(LunchPacker.FULL, after[1] + after[2] + after[3]);
    }

    @Test
    void nobodyEmptiesTheShelves() {
        int took = pack(10, 5, 0, food("steak", LunchPacker.Kind.MEAL, 10, 0))[0];
        assertTrue(took >= 1 && took <= 4, "took " + took + " of 10 steaks for 10 people");
    }

    private static LunchPacker.Food<String> food(String name, LunchPacker.Kind kind, int stock, int carried) {
        return new LunchPacker.Food<>(name, kind, 0, stock, carried, false);
    }

    @SafeVarargs
    private static int[] pack(int people, int kinds, int planting, LunchPacker.Food<String>... foods) {
        return LunchPacker.plan(List.of(foods), people, kinds, planting);
    }

    @Test
    void ordersAreCookedBeforeTheVillagesOwnDishes() {
        // The number is the station: 0 the table, 1 a smoker, 2 a furnace.
        List<String> list = List.of("1 ordered steak", "0 bowls for the order", "1 ordered stew",
                "2 potatoes", "0 sugar", "0 pie", "1 pork", "0 bread");
        assertEquals(List.of("1 ordered steak", "0 bowls for the order", "1 ordered stew",
                        "0 sugar", "0 pie", "0 bread", "1 pork", "2 potatoes"),
                KitchenBrain.cookingOrder(list, 3, step -> step.charAt(0) - '0'));
        // The stove is taken: the table first, and bowls still before the stew.
        assertEquals(List.of("0 bowls for the order", "0 sugar", "0 pie", "0 bread",
                        "1 ordered steak", "1 ordered stew", "1 pork", "2 potatoes"),
                KitchenBrain.cookingOrder(list, 0, step -> step.charAt(0) - '0'));
        assertEquals(List.of(), KitchenBrain.cookingOrder(List.<String>of(), 0, step -> 0));
    }

    @Test
    void theSameDishEveryDayKeepsVillagersFromBeingVeryHappy() {
        assertEquals(70f, MealVariety.ceiling(6, 0, false));
        assertEquals(80f, MealVariety.ceiling(6, 1, false));
        assertEquals(90f, MealVariety.ceiling(6, 2, false));
        assertEquals(100f, MealVariety.ceiling(6, 3, false));
        assertEquals(100f, MealVariety.ceiling(6, 0, true), "a hungry village has other worries");
        assertEquals(100f, MealVariety.ceiling(1, 0, false), "too early to say");
        assertEquals(1f, MealVariety.learning(2));
        assertEquals(1.15f, MealVariety.learning(9), 0.001f);
        int note = MealVariety.note(6, 2, false);
        assertEquals(90, MealVariety.noteCeiling(note));
        assertEquals(2, MealVariety.noteDishes(note));
        assertEquals(0, MealVariety.note(6, 0, true), "nothing to say while there is no food");
    }
}
