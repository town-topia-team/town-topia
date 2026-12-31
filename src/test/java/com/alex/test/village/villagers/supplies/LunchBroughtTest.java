package com.alex.test.village.villagers.supplies;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a copper golem brings of one food: never more than a trip of his own could give him. */
class LunchBroughtTest {

    private static LunchPacker.Food<String> food(String name, LunchPacker.Kind kind, int stock, int carried) {
        return new LunchPacker.Food<>(name, kind, 1, stock, carried, false);
    }

    @Test
    void neverOverHisShareNorOverWhatIsThere() {
        for (int seed = 0; seed < 50_000; seed++) {
            Random dice = new Random(seed * 7919L);
            List<LunchPacker.Food<String>> foods = new ArrayList<>();
            int shelves = 0, carried = 0;
            for (int i = 0, n = 1 + dice.nextInt(6); i < n; i++) {
                LunchPacker.Kind kind = LunchPacker.Kind.values()[dice.nextInt(4)];
                int stock = dice.nextInt(3) == 0 ? 0 : dice.nextInt(200), has = dice.nextInt(3) == 0 ? dice.nextInt(5) : 0;
                foods.add(new LunchPacker.Food<>("f" + i, kind, dice.nextDouble(), stock, has, dice.nextInt(5) == 0));
                carried += has;
                if (kind != LunchPacker.Kind.LAST) shelves += stock;
            }
            int people = 1 + dice.nextInt(40), kinds = 1 + dice.nextInt(5), planting = dice.nextInt(3) == 0 ? dice.nextInt(20) : 0;
            for (int i = 0; i < foods.size(); i++) {
                int brought = LunchPacker.bring(foods, i, people, kinds, planting);
                String at = "seed " + seed + " food " + i + " " + foods + " brought " + brought;
                assertTrue(brought >= 0 && brought <= foods.get(i).stock(), at);
                if (foods.get(i).kind() == LunchPacker.Kind.LAST) assertEquals(0, brought, at);
                if (brought > 0) assertTrue(carried + brought <= Math.max(carried, LunchPacker.target(shelves, carried, people)), at);
            }
        }
    }

    @Test
    void plentyGivesAGoodLunch() {
        assertEquals(8, LunchPacker.bring(List.of(food("steak", LunchPacker.Kind.MEAL, 200, 0)), 0, 8, 5, 0));
        assertEquals(6, LunchPacker.bring(List.of(food("steak", LunchPacker.Kind.MEAL, 200, 2)), 0, 8, 5, 0));
        assertEquals(8, LunchPacker.bring(List.of(food("carrot", LunchPacker.Kind.CROP, 200, 0)), 0, 8, 5, 0));
        // He has planting carrots enough to eat.
        assertEquals(0, LunchPacker.bring(List.of(food("carrot", LunchPacker.Kind.CROP, 200, 0)), 0, 8, 5, 16));
    }

    @Test
    void littleIsShared() {
        assertEquals(1, LunchPacker.bring(List.of(food("bread", LunchPacker.Kind.MEAL, 6, 0)), 0, 20, 5, 0));
    }
}
