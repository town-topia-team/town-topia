package com.alex.test.village.villagers.cook;

import java.util.ArrayList;
import java.util.List;

/**
 * How well a village will eat a day from now: its people eat for a day, the cooks cook for a
 * day by {@link KitchenBrain}, and what stands on the shelves then is counted. The Menu page
 * asks it "and if there were eggs, a smoker, a second cook?" and tells the player the one
 * change that helps most ({@link KitchenMenu}). Plain numbers, no Minecraft types.
 */
public final class KitchenOutlook {

    /** Ticks a cook works in a day, meals and talks taken off. */
    private static final double WORK_DAY = 9_000.0;
    /** Dishes on one shopping trip, about: the walk is counted once for them. */
    private static final int DISHES_A_TRIP = 3;
    /** Different meals on the shelf that count as a full choice. */
    private static final int FULL_CHOICE = 4;
    /** Being fed counts this much more than having a choice. */
    private static final double FED = 2.0;
    private static final int WHEAT_PER_LOAF_BATCH = 3;
    private static final int WHEAT_PER_COOKIE_BATCH = 2;

    private KitchenOutlook() {}

    /**
     * 0 (nothing to eat) to 3 (two days of food, four different meals or more). {@code wheat} is
     * what the cooks may use, {@code walk} the ticks of one trip to storage and back.
     */
    public static double score(int people, double wheat, List<KitchenBrain.Dish> now, double walk, int cooks,
                               int mostBatches, int room) {
        if (people <= 0) return 0;
        List<KitchenBrain.Dish> dishes = eaten(people, now);
        for (int cook = 0; cook < cooks; cook++) {
            double left = WORK_DAY;
            for (int made = 0; left > 0; made++) {
                boolean first = made % DISHES_A_TRIP == 0;
                KitchenBrain.Pick pick = KitchenBrain.choose(KitchenBrain.look(people, wheat, dishes),
                        new KitchenBrain.Trip(walk, first, mostBatches, room, left));
                if (pick == null) break;
                KitchenBrain.Dish dish = pick.dish();
                left -= dish.ticks * pick.batches() + (first ? walk : KitchenBrain.NEXT_DISH_TICKS);
                dish.have += pick.batches() * dish.perBatch;
                dish.batches -= pick.batches();
                dish.ready -= pick.batches();
                if (dish.usesWheat) {
                    wheat = Math.max(0, wheat - pick.batches() * (dish.kind == KitchenBrain.Kind.TREAT
                            ? WHEAT_PER_COOKIE_BATCH : WHEAT_PER_LOAF_BATCH));
                }
            }
        }
        double fed = Math.min(1, KitchenBrain.food(dishes)
                / (people * (double) KitchenBrain.NUTRITION_A_DAY * KitchenBrain.DAYS_READY));
        // A dish is a choice once there is one for every fourth villager.
        double enough = Math.max(1, people * 0.25);
        double choice = 0;
        for (KitchenBrain.Dish dish : dishes) {
            if (dish.kind == KitchenBrain.Kind.MEAL || dish.kind == KitchenBrain.Kind.BREAD) {
                choice += Math.min(1, dish.have / enough);
            }
        }
        return fed * FED + Math.min(FULL_CHOICE, choice) / FULL_CHOICE;
    }

    /** Copies of {@code now} after the village ate from them for a day, of everything alike. */
    private static List<KitchenBrain.Dish> eaten(int people, List<KitchenBrain.Dish> now) {
        double food = KitchenBrain.food(now);
        double left = food <= 0 ? 0 : Math.max(0, 1 - people * (double) KitchenBrain.NUTRITION_A_DAY / food);
        List<KitchenBrain.Dish> dishes = new ArrayList<>();
        for (KitchenBrain.Dish dish : now) {
            KitchenBrain.Dish copy = new KitchenBrain.Dish(dish.id, dish.kind, dish.perBatch, dish.nutrition, dish.usesWheat);
            copy.have = dish.have * left;
            copy.batches = dish.batches;
            copy.ready = dish.ready;
            copy.ticks = dish.ticks;
            copy.joy = dish.joy;
            dishes.add(copy);
        }
        return dishes;
    }
}
