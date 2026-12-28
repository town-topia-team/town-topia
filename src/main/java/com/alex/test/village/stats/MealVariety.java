package com.alex.test.village.stats;

/**
 * What different meals do to a villager (food plan 12-25, round 7): the fewer different real dishes
 * among its last six meals, the less happy it can get; three or more make it learn faster and its
 * parents likelier to have a child. Always on, no setting (the user's decision, 12-26).
 *
 * <p>No Minecraft types, so unit tests can use it. {@link DietMemory} counts the dishes.
 */
public final class MealVariety {

    /** Happiness a villager can reach at most with 0, 1, 2 and 3 or more different real dishes lately. */
    private static final float[] CEILINGS = {70f, 80f, 90f, 100f};

    /** Before this many meals are remembered nobody can say what a villager lives on. */
    public static final int MEALS_TO_JUDGE = 3;

    /** Different real dishes lately from which the good things start. */
    public static final int WELL_FED = 3;

    /** Chance of a child when both parents ate {@link #WELL_FED} different dishes; else the usual one. */
    public static final float BIRTH_CHANCE_WELL_FED = 0.55f;

    private MealVariety() {}

    /** How happy it can get at most. {@code excused}: it has no village, or one without food, and that is worry enough. */
    public static float ceiling(int meals, int dishes, boolean excused) {
        return excused || meals < MEALS_TO_JUDGE ? 100f : CEILINGS[Math.max(0, Math.min(CEILINGS.length - 1, dishes))];
    }

    /** Learns this much faster: 5, 10 and 15% with 3, 4 and 5 or more different dishes. */
    public static float learning(int dishes) {
        return dishes < WELL_FED ? 1f : 1f + 0.05f * Math.min(3, dishes - WELL_FED + 1);
    }

    /**
     * What the villager's screen says about its meals, as one small number: 0 = nothing to say,
     * else its ceiling times ten plus its different dishes (at most 6).
     */
    public static int note(int meals, int dishes, boolean excused) {
        if (excused || meals < MEALS_TO_JUDGE) return 0;
        return Math.round(ceiling(meals, dishes, false)) * 10 + Math.min(6, dishes);
    }

    public static int noteCeiling(int note) {
        return note / 10;
    }

    public static int noteDishes(int note) {
        return note % 10;
    }

    /** Whether a meal goes in the memory: breakfast, lunch and dinner, and any real dish besides. */
    public static boolean remembers(boolean properMeal, boolean realMeal) {
        return properMeal || realMeal;
    }
}
