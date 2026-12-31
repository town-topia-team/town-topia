package com.alex.test.village.villagers.supplies;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a villager's pack should hold when it leaves storage, where it is anyway (food plan 12-25,
 * round 6): up to five different foods, real meals first and three of each, a few sweets, crops
 * only for what is still missing. Nobody walks to storage for this (user 12-25).
 *
 * <p>{@link #plan} works out the whole pack before anything moves, so crops only go back when
 * something comes out for them. A pack with real meals in it holds few crops ({@link #WITH_CROPS}):
 * measured, somebody with a pocket full of carrots lives on carrots while the dishes lie in storage.
 * No Minecraft types,
 * so unit tests can play whole villages with it; {@link StorageSupplyRestocker} does the moving.
 */
public final class LunchPacker {

    /** Most different foods in one pack. */
    public static final int MAX_KINDS = 5;
    /** Different foods a pack may hold however full it is; the ones above need {@link #WORK_SLOTS} left free. */
    public static final int SURE_KINDS = 3;
    /** Pack slots left free for the work before a fourth and fifth food go in. */
    public static final int WORK_SLOTS = 2;
    /** Food in a full pack. */
    public static final int FULL = ProfessionSupplyRules.FOOD_TARGET;

    /** An even share of the shelves, and half as much again: not everybody comes on the same day. */
    private static final double SHARE = 1.5;
    /** The fewest a villager may take when food is short: two meals, so a trip is worth it, and so is a whole stack of its crops. */
    private static final int FEWEST = 2;
    /** Real meals go up to a full pack; crops only fill it up to here, unless there is nothing else. */
    private static final int WITH_CROPS = 8;
    /** Raw meat for somebody with nothing else: just enough that it is not low on food at once. */
    private static final int LAST_RESORT = ProfessionSupplyRules.FOOD_RESERVE_LOW + 1;

    public enum Kind {
        /** A cooked dish that is a meal. */
        MEAL(3, 8),
        /** A cookie, honey. */
        TREAT(3, 5),
        /** Crops, fruit, dried kelp: whatever is still missing. */
        CROP(0, 0),
        /** Raw meat and fish, spoiled food: only when there is nothing else. */
        LAST(0, 0);

        /** How many of one food at first, and once every food had its turn. */
        final int first, most;

        Kind(int first, int most) {
            this.first = first;
            this.most = most;
        }

        /** Never handed back for another food. */
        boolean stays() {
            return this == MEAL || this == TREAT;
        }
    }

    /**
     * One food: how much this villager likes it next, how many lie on the shelves, how many it
     * carries. Of a {@code rationed} one (pie, cake) nobody carries more than an even share.
     */
    public record Food<T>(T item, Kind kind, double liking, int stock, int carried, boolean rationed) {}

    /** Real meals, sweets, crops, the rest; what it likes best first. The order in which food goes in. */
    public static final Comparator<Food<?>> GOES_IN_FIRST = Comparator.<Food<?>>comparingInt(food -> food.kind().ordinal())
            .thenComparingDouble(food -> -food.liking())
            .thenComparingInt(food -> -food.stock());

    private LunchPacker() {}

    /** How much food this villager may have in its pack when it leaves: a fair share of what there is. */
    public static int target(int onShelves, int carried, int people) {
        double share = Math.ceil((onShelves + carried) * SHARE / Math.max(1, people));
        return (int) Math.max(FEWEST, Math.min(FULL, share));
    }

    /**
     * Different foods this pack may hold: {@code held} now, with {@code free} slots left.
     * {@code needsRoom}: a farmer, whose harvest falls on the ground when the pack is full. It
     * always keeps a slot free, and two when it has more than one food.
     */
    public static int kinds(int held, int free, int most, boolean needsRoom) {
        int sure = needsRoom ? Math.min(1, held + free - 1) : SURE_KINDS;
        return Math.max(Math.min(most, sure), Math.min(most, held + free - WORK_SLOTS));
    }

    /**
     * How many of each food the pack should hold after this visit, in the order of {@code foods}.
     * {@code planting}: food a farmer carries to plant. It can eat that when it has to, so no more
     * crops are put on top of it; real meals are.
     */
    public static <T> int[] plan(List<Food<T>> foods, int people, int kinds, int planting) {
        int carried = 0;
        for (Food<T> food : foods) carried += food.carried();
        // A slot for real meals can cost a whole stack of crops: only when enough meals come in for it.
        for (int mealKinds = kinds; mealKinds >= 0; mealKinds--) {
            int[] after = new Pack<>(foods, people, kinds, mealKinds, planting).fill();
            if (sum(after) >= Math.min(carried, FEWEST)) return after;
        }
        int[] asItWas = new int[foods.size()];
        for (int i = 0; i < asItWas.length; i++) asItWas[i] = foods.get(i).carried();
        return asItWas;
    }

    /**
     * How many of only the food at {@code index} a copper golem may bring this villager: no more than he may have of it, nor than his whole share. Crops
     * only for somebody with few meals, as when he packs himself; raw meat never.
     */
    public static <T> int bring(List<Food<T>> foods, int index, int people, int kinds, int planting) {
        return foods.get(index).kind() == Kind.LAST ? 0 : new Pack<>(foods, people, kinds, kinds, planting).only(index);
    }

    /** One pack being filled on paper. */
    private static final class Pack<T> {
        final List<Food<T>> foods;
        final List<Integer> order = new ArrayList<>();
        final int people, kinds, mealKinds, planting;
        final int[] after;
        /** Most food in the pack when it leaves: its fair share, or what it came with. */
        final int full;
        /** Different foods it came with: those slots are taken already, so its own crops may keep them. */
        final int heldKinds;
        /** Meals and sweets it may still take, so the first at the chest does not carry off all of them. */
        int mayTake;
        int total, types;

        Pack(List<Food<T>> foods, int people, int kinds, int mealKinds, int planting) {
            this.foods = foods;
            this.people = people;
            this.kinds = kinds;
            this.mealKinds = mealKinds;
            this.planting = planting;
            after = new int[foods.size()];
            int carried = 0, shelves = 0, meals = 0, mealsHeld = 0, held = 0;
            for (int i = 0; i < after.length; i++) {
                Food<T> food = foods.get(i);
                order.add(i);
                carried += food.carried();
                if (food.kind() != Kind.LAST) shelves += food.stock();
                if (food.carried() > 0) held++;
                if (food.kind().stays()) {
                    meals += food.stock();
                    mealsHeld += food.carried();
                }
            }
            heldKinds = held;
            order.sort((a, b) -> GOES_IN_FIRST.compare(foods.get(a), foods.get(b)));
            full = Math.max(carried, target(shelves, carried, people));
            // What it holds counts, so a second look at the shelves on the same visit takes nothing more.
            mayTake = Math.max(FEWEST, share(meals + mealsHeld, people)) - mealsHeld;
            for (int i : order) if (foods.get(i).kind().stays()) put(i, foods.get(i).carried(), Integer.MAX_VALUE);
        }

        int[] fill() {
            int before = total;
            for (int i : order) takeMeals(i, foods.get(i).kind().first);
            for (int i : order) takeMeals(i, foods.get(i).kind().most);
            for (int i : order) if (foods.get(i).kind() == Kind.MEAL) takeMeals(i, FULL);
            // Its own crops stay, or a few of them when meals came in; no crop is swapped for another crop.
            int own = Math.max(kinds, heldKinds);
            int keep = total > before ? Math.min(full, WITH_CROPS) : full;
            for (int i : order) if (foods.get(i).kind() == Kind.CROP) put(i, Math.min(foods.get(i).carried(), keep - total), own);
            int take = Math.min(full, total > 0 ? WITH_CROPS : FULL) - planting;
            for (int i : order) if (foods.get(i).kind() == Kind.CROP) put(i, Math.min(foods.get(i).stock(), take - total), kinds);
            for (int i : order) if (foods.get(i).kind() == Kind.TREAT) takeMeals(i, FULL);
            for (int i : order) if (foods.get(i).kind() == Kind.LAST) put(i, Math.min(foods.get(i).carried(), full - total), own);
            lastResort();
            return after;
        }

        /** More of this one food and nothing else; what he carries stays. */
        int only(int index) {
            for (int i : order) if (!foods.get(i).kind().stays()) put(i, foods.get(i).carried(), Integer.MAX_VALUE);
            int had = after[index];
            if (foods.get(index).kind() != Kind.CROP) takeMeals(index, foods.get(index).kind().most);
            else put(index, Math.min(foods.get(index).stock(), Math.min(full, WITH_CROPS) - planting - total), kinds);
            return after[index] - had;
        }

        private void takeMeals(int i, int most) {
            Food<T> food = foods.get(i);
            if (!food.kind().stays()) return;
            int left = food.stock() - (after[i] - food.carried());
            int limit = Math.min(Math.min(Math.min(full, FULL) - total, mayTake), Math.min(most - after[i], share(left, people)));
            if (food.rationed()) limit = Math.min(limit, evenShare(food.stock(), people) - after[i]);
            mayTake -= put(i, limit, mealKinds);
        }

        /** Nothing but raw meat on the shelves: a little of it, so there is some for the next one too. */
        private void lastResort() {
            int stock = 0;
            for (Food<T> food : foods) {
                if (food.kind() == Kind.LAST) stock += food.stock();
                else if (food.stock() > 0) return;
            }
            int most = Math.max(FEWEST, Math.min(LAST_RESORT, share(stock, people)));
            for (int i : order) {
                if (foods.get(i).kind() != Kind.LAST) continue;
                int left = foods.get(i).stock() + foods.get(i).carried() - after[i];
                put(i, Math.min(left, most - planting - total), Integer.MAX_VALUE);
            }
        }

        private int put(int i, int count, int mostKinds) {
            if (count <= 0 || after[i] == 0 && types >= mostKinds) return 0;
            if (after[i] == 0) types++;
            after[i] += count;
            total += count;
            return count;
        }
    }

    private static int sum(int[] counts) {
        int sum = 0;
        for (int count : counts) sum += count;
        return sum;
    }

    private static int evenShare(int stock, int people) {
        return (stock + Math.max(1, people) - 1) / Math.max(1, people);
    }

    private static int share(int stock, int people) {
        return (int) Math.min(stock, Math.max(1, Math.ceil(stock * SHARE / Math.max(1, people))));
    }
}
