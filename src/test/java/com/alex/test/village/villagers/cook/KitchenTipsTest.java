package com.alex.test.village.villagers.cook;

import com.alex.test.village.villagers.cook.KitchenTips.Idea;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Which of the kitchen's "what if" ideas the player is told, and in what order. */
class KitchenTipsTest {

    private static final double WORTH = 0.12;

    private static Idea<String> idea(String tip, double score, String... about) {
        return new Idea<>(tip, score, Set.of(about));
    }

    @Test
    void theBestComesFirst() {
        assertEquals(List.of("smoker", "egg", "cook"), KitchenTips.pick(1.0, WORTH, 5, List.of(
                idea("egg", 1.5, "egg"), idea("cook", 1.3, "cook"), idea("smoker", 2.0, "stove"))));
    }

    @Test
    void ofTwoAlikeTheFirstOneWins() {
        assertEquals(List.of("fuel", "cook"), KitchenTips.pick(1.0, WORTH, 5, List.of(
                idea("fuel", 1.5, "fuel"), idea("cook", 1.5, "cook"))));
    }

    @Test
    void whatHelpsTooLittleIsNoTip() {
        assertEquals(List.of("egg"), KitchenTips.pick(1.0, WORTH, 5, List.of(
                idea("cook", 1.12, "cook"), idea("egg", 1.13, "egg"), idea("worse", 0.4, "worse"))));
        assertEquals(List.of(), KitchenTips.pick(1.0, WORTH, 5, List.of()));
    }

    @Test
    void neverTheSameThingTwice() {
        assertEquals(List.of("egg and milk", "campfire", "beetroot"), KitchenTips.pick(1.0, WORTH, 5, List.of(
                idea("egg", 1.8, "egg"), idea("egg and milk", 1.9, "egg", "milk"), idea("milk", 1.5, "milk"),
                idea("campfire", 1.7, "stove"), idea("smoker", 1.6, "stove"), idea("beetroot", 1.4, "beetroot"))));
    }

    @Test
    void onlyAsManyAsAskedFor() {
        assertEquals(List.of("a", "b"), KitchenTips.pick(0, WORTH, 2, List.of(
                idea("a", 3, "a"), idea("b", 2, "b"), idea("c", 1, "c"))));
    }
}
