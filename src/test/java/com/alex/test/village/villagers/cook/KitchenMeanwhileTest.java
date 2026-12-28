package com.alex.test.village.villagers.cook;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a cook makes while the station for the top of its list is taken by another. */
class KitchenMeanwhileTest {

    /** {@code needs}: a dish of the same list that has to be made before this one, or null. */
    private record Step(String dish, String station, double ticks, boolean ordered, String needs) {}

    private static Step step(String dish, String station) {
        return new Step(dish, station, 800, false, null);
    }

    private static Step after(String needs, String dish, String station) {
        return new Step(dish, station, 800, false, needs);
    }

    private static Step order(String dish, String station) {
        return new Step(dish, station, 800, true, null);
    }

    private static Step lasting(double ticks, String dish, String station) {
        return new Step(dish, station, ticks, false, null);
    }

    /** The dishes in the order he makes them now, when only {@code free} stations are; empty = he waits. */
    private static List<String> meanwhile(Set<String> free, Step... steps) {
        return KitchenBrain.meanwhile(List.of(steps), new KitchenBrain.Work<Step>() {
            @Override
            public Step now(Step step) {
                if (free.contains(step.station())) return step;
                // A furnace does what a smoker does.
                return step.station().equals("smoker") && free.contains("furnace")
                        ? new Step(step.dish() + " in the furnace", "furnace", step.ticks() * 2, step.ordered(), step.needs()) : null;
            }

            @Override
            public boolean ordered(Step step) {
                return step.ordered();
            }

            @Override
            public double ticks(Step step) {
                return step.ticks();
            }

            @Override
            public boolean inHand(List<Step> list) {
                Set<String> made = new HashSet<>();
                for (Step step : list) {
                    if (step.needs() != null && !made.contains(step.needs())) return false;
                    made.add(step.dish());
                }
                return true;
            }
        }).stream().map(Step::dish).toList();
    }

    @Test
    void theTableIsTakenSoTheSteakGoesFirst() {
        assertEquals(List.of("steak", "bread", "soup"), meanwhile(Set.of("smoker"),
                step("bread", "table"), step("soup", "table"), step("steak", "smoker")));
    }

    @Test
    void theFirstThatCanBeMadeNowIsTaken() {
        assertEquals(List.of("potatoes", "bread", "steak", "pork"), meanwhile(Set.of("campfire"),
                step("bread", "table"), step("steak", "oven"), step("potatoes", "campfire"), step("pork", "campfire")));
    }

    @Test
    void withNothingElseToMakeHeWaits() {
        assertEquals(List.of(), meanwhile(Set.of("smoker"), step("bread", "table"), step("soup", "table")));
        assertEquals(List.of(), meanwhile(Set.of(), step("bread", "table"), step("steak", "smoker")));
        assertEquals(List.of(), meanwhile(Set.of("smoker")));
    }

    @Test
    void aStewNeverGoesBeforeItsBowls() {
        assertEquals(List.of(), meanwhile(Set.of("smoker"),
                step("bowls", "table"), after("bowls", "stew", "smoker")));
        assertEquals(List.of("steak", "bowls", "stew"), meanwhile(Set.of("smoker"),
                step("bowls", "table"), after("bowls", "stew", "smoker"), step("steak", "smoker")));
    }

    @Test
    void anotherKindOfStoveBeforeAnotherDish() {
        assertEquals(List.of("steak in the furnace", "bread"), meanwhile(Set.of("furnace", "table"),
                step("steak", "smoker"), step("bread", "table")));
    }

    @Test
    void theTableGoesFirstWhenTheStoveIsTaken() {
        assertEquals(List.of("bread", "steak", "soup"), meanwhile(Set.of("table"),
                step("steak", "smoker"), step("bread", "table"), step("soup", "table")));
    }

    @Test
    void onlyAShortDishGoesBeforeAnOrder() {
        assertEquals(List.of("pork", "ordered bread", "steak"), meanwhile(Set.of("smoker"),
                order("ordered bread", "table"), lasting(1201, "steak", "smoker"), lasting(1200, "pork", "smoker")));
        assertEquals(List.of(), meanwhile(Set.of("smoker"),
                order("ordered bread", "table"), lasting(1201, "steak", "smoker")));
        // The furnace takes twice as long: the time there counts.
        assertEquals(List.of(), meanwhile(Set.of("furnace"),
                order("ordered bread", "table"), step("steak", "smoker")));
    }

    @Test
    void theBowlsForAnOrderAreAsUrgentAsTheOrder() {
        assertEquals(List.of(), meanwhile(Set.of("smoker"), step("bowls", "table"),
                new Step("ordered soup", "table", 400, true, "bowls"), lasting(3000, "steak", "smoker")));
        // Behind the steak the order waits for it anyway.
        assertEquals(List.of("steak", "bread", "ordered soup"), meanwhile(Set.of("smoker"),
                step("bread", "table"), lasting(3000, "steak", "smoker"), order("ordered soup", "table")));
    }

    @Test
    void oneOrderMayGoBeforeAnother() {
        assertEquals(List.of("ordered steak", "ordered bread"), meanwhile(Set.of("smoker"),
                order("ordered bread", "table"), new Step("ordered steak", "smoker", 3000, true, null)));
    }

    @Test
    void theOrderItselfMayTakeAsLongAsItLikes() {
        assertEquals(List.of("ordered steak in the furnace"), meanwhile(Set.of("furnace"),
                new Step("ordered steak", "smoker", 2000, true, null)));
    }
}
