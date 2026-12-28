package com.alex.test.village.villagers.cook;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * What a cook makes next, and how much of it. Plain numbers, no Minecraft types: the live cook,
 * the away cook ({@link CookPlanner} fills in the numbers for both) and the build's own test
 * villages ({@code KitchenTownsTest}) all choose with this one class.
 *
 * <p>For every dish he can make now: what is one batch worth to this village, for the time it
 * takes? Worth is how empty that dish's shelf is, times how much the villagers would enjoy it
 * plus, while food runs short, how well it fills. So a hungry village gets filling food and a
 * fed one gets variety, with no "feed everyone first" step he could be stuck on: villagers are
 * always a little hungry.
 *
 * <p>Tested against 200 random villages before it was built
 * (docs/features/food/2026-12-25-food-balance.plan.md).
 */
public final class KitchenBrain {

    /** Days of cooked food he works towards. */
    public static final double DAYS_READY = 2.0;
    /** Nutrition a villager takes from the kitchen a day. */
    public static final int NUTRITION_A_DAY = 20;
    /** Ticks a dish of the village's own may take when it goes before an order that waits for its station: a minute. */
    private static final int ORDER_WAITS = 1_200;
    /** The shelf is shared over this many dishes at most, so there is a choice and not one big pile. */
    public static final int MENU = 4;
    /** Wheat (for animals and seed) and logs he leaves alone, once a day of food is ready. */
    public static final int KEPT = 16;
    /** Below this much coal and charcoal, spare logs become charcoal. */
    public static final int LOW_FUEL = 16;
    /** Ticks a further dish of the same shopping trip costs, on top of its cooking. */
    public static final double NEXT_DISH_TICKS = 60.0;

    /** With half the food ready, a dish he still has waits until this many batches are wanted: no stove lit for one steak. */
    private static final int WORTH_LIGHTING = 3;
    /** Joy counts this much less for sweets: they please, but nobody lives on them. */
    private static final double TREAT_SHARE = 0.4;
    /** Cookies on the shelf, for each villager, before he stops making them only for fun. */
    private static final double COOKIES_EACH = 4.0;
    private static final int COOKIES_PER_WHEAT = 4;
    private static final int WHEAT_PER_COOKIE_BATCH = 2;
    private static final int WHEAT_PER_BREAD_BATCH = 3;

    public enum Kind {
        /** A real meal. */
        MEAL,
        /** A real meal too, made of the wheat the cookies leave. */
        BREAD,
        /** Cookies: sweets, and a lot of food for little wheat. */
        TREAT,
        /** Golden food and dried kelp: a few on the shelf, never a pile. */
        EXTRA
    }

    /** One dish: what it is, how things stand with it, and (after {@link #look}) how many to have ready. */
    public static final class Dish {
        public final String id;
        public final Kind kind;
        public final int perBatch;
        public final double nutrition;
        /** Made with wheat, which bread and cookies want too. */
        public final boolean usesWheat;

        /** On the shelf, in his hands, and being made by the other cooks. */
        public double have;
        /** Batches the ingredients cover, stove and fuel aside; 0 when switched off on the Menu. */
        public double batches;
        /** Batches he could start on now: ingredients, a station and fuel for them. */
        public double ready;
        /** Station ticks for one batch, when as many cook at once as fit. */
        public double ticks = 1;
        /** Average over the villagers: how good it tastes to them, and how new it is. */
        public double joy;
        /** How many to have ready. */
        public double goal;

        public Dish(String id, Kind kind, int perBatch, double nutrition, boolean usesWheat) {
            this.id = id;
            this.kind = kind;
            this.perBatch = perBatch;
            this.nutrition = nutrition;
            this.usesWheat = usesWheat;
        }

        /** How many more the shelf wants. */
        public int missing() {
            return (int) Math.max(0, Math.ceil(goal - have));
        }
    }

    /**
     * The village's shelves as a whole. {@code lack} is 0 with {@link #DAYS_READY} days of food
     * ready and 1 with none; {@code breadWheat} is the wheat the cookies leave.
     */
    public record Shelf(int people, List<Dish> dishes, double food, double lack, double breadWheat) {
        /** Days the cooked food feeds the village. */
        public double days() {
            return people <= 0 ? Double.MAX_VALUE : food / (people * (double) NUTRITION_A_DAY);
        }
    }

    /**
     * One shopping trip. {@code walk}: ticks to storage and back to the stove, counted once;
     * {@code first} is false for a further dish on the same trip.
     */
    public record Trip(double walk, boolean first, int mostBatches, double room, double timeLeft) {}

    public record Pick(Dish dish, int batches, double score) {}

    private KitchenBrain() {}

    /** Whether there is less than a day of cooked food: then nothing is kept back. */
    public static boolean isShort(double food, int people) {
        return food < people * (double) NUTRITION_A_DAY;
    }

    /** Wheat, and logs, he leaves in storage. */
    public static int kept(double food, int people) {
        return people <= 0 || isShort(food, people) ? 0 : KEPT;
    }

    /** The cooked food on the shelves, in nutrition. */
    public static double food(List<Dish> dishes) {
        double food = 0;
        for (Dish dish : dishes) food += dish.have * dish.nutrition;
        return food;
    }

    /** How many of a dish a village of {@code people} usually wants ready, when others share the shelf with it. */
    public static double usualGoal(int people, double nutrition, Kind kind) {
        double few = Math.max(4, people * 0.5);
        if (kind == Kind.EXTRA) return few;
        return Math.max(few, people * NUTRITION_A_DAY * DAYS_READY / MENU / Math.max(1, nutrition));
    }

    /**
     * Works out every dish's {@link Dish#goal}. {@code wheat} is what he may use. Cookies get
     * wheat only as far as there is cocoa ({@code batches} of the treat), more of it while food
     * is short, since a wheat fills three times as much as a cookie than as bread.
     */
    public static Shelf look(int people, double wheat, List<Dish> dishes) {
        double need = people * NUTRITION_A_DAY * DAYS_READY;
        double food = food(dishes);
        int able = 0;
        double other = 0;
        double breadPerWheat = 0;
        double cocoaWheat = 0;
        for (Dish dish : dishes) {
            if (dish.batches < 1) continue;
            if (dish.kind == Kind.MEAL || dish.kind == Kind.BREAD) able++;
            if (dish.kind == Kind.MEAL && !dish.usesWheat) other += dish.batches * dish.perBatch * dish.nutrition;
            if (dish.kind == Kind.BREAD) breadPerWheat = dish.perBatch * dish.nutrition / WHEAT_PER_BREAD_BATCH;
            if (dish.kind == Kind.TREAT) cocoaWheat = dish.batches * WHEAT_PER_COOKIE_BATCH;
        }
        double gap = need - food - Math.min(other, need) - wheat * breadPerWheat;
        double cookieNutrition = COOKIES_PER_WHEAT * 4.0;
        double cookieWheat = gap > 0
                ? Math.min(wheat, gap / Math.max(1, cookieNutrition - breadPerWheat))
                : Math.min(wheat * 0.1, people * 0.3);
        cookieWheat = Math.min(cookieWheat, cocoaWheat);
        double few = Math.max(4, people * 0.5);
        for (Dish dish : dishes) {
            dish.goal = switch (dish.kind) {
                case TREAT -> {
                    double goal = dish.have + Math.floor(cookieWheat * COOKIES_PER_WHEAT);
                    yield gap > 0 ? goal : Math.min(goal, Math.max(8, people * COOKIES_EACH));
                }
                case EXTRA -> few;
                case MEAL, BREAD -> Math.max(few,
                        need / Math.max(1, Math.min(MENU, able)) / Math.max(1, dish.nutrition));
            };
        }
        double lack = need <= 0 ? 0 : Math.max(0, 1 - food / need);
        return new Shelf(people, dishes, food, lack, Math.max(0, wheat - cookieWheat));
    }

    /**
     * In what order a list is cooked: the first {@code orders} steps are for the player and stay
     * in front as they are, the rest goes station by station. Bowls and sugar stay before what
     * they are for: those are made at the table, the lowest {@code station}.
     */
    public static <T> List<T> cookingOrder(List<T> steps, int orders, ToIntFunction<T> station) {
        List<T> order = new ArrayList<>(steps);
        order.subList(orders, order.size()).sort(Comparator.comparingInt(station));
        return order;
    }

    /** What {@link #meanwhile} asks about the steps of a list. */
    public interface Work<T> {
        /** {@code step} as he could start it this moment, at a station nobody holds; null when he cannot. */
        @Nullable
        T now(T step);

        /** Made for the player. */
        boolean ordered(T step);

        /** How long it keeps him at the station. */
        double ticks(T step);

        /** Whether he can make {@code list} in this order from what he carries: bowls before the stew that needs them. */
        boolean inHand(List<T> list);
    }

    /**
     * The station for the top of {@code steps} is taken by another cook: the list with the first
     * step he can do this moment on top, so he need not stand and wait. That may be the top itself,
     * on another kind of stove. Nothing passes one of the player's orders but another order, or
     * what is done within {@link #ORDER_WAITS}. Empty when there is nothing of the kind: he waits.
     */
    public static <T> List<T> meanwhile(List<T> steps, Work<T> work) {
        boolean passesOrder = false;
        for (int i = 0; i < steps.size(); i++) {
            T step = steps.get(i);
            T now = work.now(step);
            if (now != null && (!passesOrder || work.ordered(step) || work.ticks(now) <= ORDER_WAITS)) {
                List<T> list = new ArrayList<>(steps);
                list.remove(i);
                list.add(0, now);
                if (work.inHand(list)) return list;
            }
            passesOrder |= work.ordered(step);
        }
        return List.of();
    }

    /** The dish worth most for his time, and how many batches; null when the shelves want nothing he can make. */
    @Nullable
    public static Pick choose(Shelf shelf, Trip trip) {
        Pick best = null;
        for (Dish dish : shelf.dishes()) {
            Pick pick = weigh(shelf, trip, dish);
            if (pick != null && (best == null || pick.score() > best.score())) best = pick;
        }
        return best;
    }

    @Nullable
    private static Pick weigh(Shelf shelf, Trip trip, Dish dish) {
        double can = dish.ready;
        if (dish.kind == Kind.BREAD) can = Math.min(can, Math.floor(shelf.breadWheat() / WHEAT_PER_BREAD_BATCH));
        if (can < 1 || dish.have >= dish.goal) return null;
        double wanted = Math.ceil((dish.goal - dish.have) / dish.perBatch);
        if (wanted < WORTH_LIGHTING && dish.have > 0 && shelf.lack() < 0.5) return null;
        double batches = Math.min(can, wanted);
        batches = Math.min(batches, Math.min(trip.mostBatches(), Math.max(1, Math.floor(trip.room() / dish.perBatch))));
        batches = Math.min(batches, Math.max(1, Math.ceil(trip.timeLeft() / dish.ticks)));
        double pleasure = (dish.kind == Kind.TREAT ? TREAT_SHARE : 1.0) * Math.max(0.3, 3 + dish.joy) / 3;
        double filling = shelf.lack() * dish.nutrition / 8;
        double worth = (1 - dish.have / dish.goal) * dish.perBatch * (pleasure + filling);
        double time = dish.ticks * batches + (trip.first() ? trip.walk() : NEXT_DISH_TICKS);
        return new Pick(dish, (int) batches, worth * batches / Math.max(1, time));
    }
}
