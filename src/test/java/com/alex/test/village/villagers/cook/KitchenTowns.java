package com.alex.test.village.villagers.cook;

import com.alex.test.village.stats.MealVariety;
import com.alex.test.village.villagers.supplies.LunchPacker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Made-up villages that cook, pack and eat for some weeks, with the game's own rules for what the
 * cook makes ({@link KitchenBrain}), what goes into a pack ({@link LunchPacker}) and what varied
 * meals do ({@link MealVariety}). Everything around those (walking, getting hungry, jobs) is a
 * rough copy in steps of 200 ticks: good for "did this change make villages eat worse", not for
 * telling one village's future. The long version with all the variants: tools/kitchen-sim.
 */
final class KitchenTowns {

    // ------------------------------------------------------------------ food

    private static final List<String> THINGS = List.of("wheat", "cocoa", "cane", "egg", "milk", "pumpkin",
            "carrot", "potato", "beetroot", "berries", "melon", "apple", "porkchop", "beef", "chicken", "mutton");
    /** Chance that a village has a thing at all. */
    private static final double[] COMMON = {.9, .35, .5, .45, .3, .35, .6, .5, .35, .3, .25, .25, .4, .4, .45, .35};
    /** Nutrition one piece gives once cooked the best way; 0 = only good in a dish with others. */
    private static final double[] WORTH = {4.67, 0, 0, 0, 0, 8, 3, 7, 1.5, 2, 2, 4, 10, 10, 9, 9};

    /** A dish the cook makes from {@code needs}, or (with none) a thing eaten as it is. */
    private static final class Food {
        final int id = FOODS.size();
        final String name;
        final LunchPacker.Kind kind;
        final double nutrition, taste;
        final boolean heat;
        final int[] things, counts;
        final KitchenBrain.Dish dish;

        Food(String name, LunchPacker.Kind kind, double nutrition, double taste, boolean heat, int perBatch, String needs) {
            this.name = name;
            this.kind = kind;
            this.nutrition = nutrition;
            this.taste = taste;
            this.heat = heat;
            String[] parts = needs.isEmpty() ? new String[0] : needs.split(" ");
            things = new int[parts.length];
            counts = new int[parts.length];
            boolean wheat = false;
            for (int i = 0; i < parts.length; i++) {
                String[] part = parts[i].split("x");
                counts[i] = Integer.parseInt(part[0]);
                things[i] = THINGS.indexOf(part[1]);
                wheat |= things[i] == 0;
            }
            dish = needs.isEmpty() ? null : new KitchenBrain.Dish(name, name.equals("bread") ? KitchenBrain.Kind.BREAD
                    : kind == LunchPacker.Kind.TREAT ? KitchenBrain.Kind.TREAT : KitchenBrain.Kind.MEAL, perBatch, nutrition, wheat);
            FOODS.add(this);
        }

        boolean meal() {
            return kind == LunchPacker.Kind.MEAL;
        }

        boolean rationed() {
            return name.equals("cake") || name.equals("pie");
        }

        /** Where a raw food lies among the things; -1 for a dish. */
        int thing() {
            return dish == null ? THINGS.indexOf(name) : -1;
        }
    }

    private static final List<Food> FOODS = new ArrayList<>();

    static {
        dish("cake", 13, 8, false, 1, "3xwheat 2xcane 1xegg 3xmilk");
        dish("pie", 12, 6, false, 1, "1xpumpkin 1xcane 1xegg");
        dish("steak", 10, 4, true, 1, "1xbeef");
        dish("cooked porkchop", 10, 4, true, 1, "1xporkchop");
        dish("cooked chicken", 9, 3, true, 1, "1xchicken");
        dish("cooked mutton", 9, 2, true, 1, "1xmutton");
        dish("beetroot soup", 9, 3, false, 1, "6xbeetroot");
        dish("pork stew", 9, 4, true, 2, "1xporkchop 3xcarrot");
        dish("glazed carrots", 9, 3.5, true, 1, "3xcarrot 1xcane");
        dish("carrot soup", 9, 2.5, false, 1, "3xcarrot");
        dish("bread", 7, 1.5, false, 2, "3xwheat");
        dish("baked potato", 7, .5, true, 1, "1xpotato");
        new Food("cookie", LunchPacker.Kind.TREAT, 4, 2, false, 8, "2xwheat 1xcocoa");
        raw("carrot", 3, -.5);
        raw("potato", 1, -1);
        raw("beetroot", 1, -1);
        raw("berries", 2, .5);
        raw("melon", 2, 1);
        raw("apple", 4, 1);
        for (String meat : List.of("porkchop", "beef", "chicken", "mutton")) {
            new Food(meat, LunchPacker.Kind.LAST, 3, -2, false, 1, "");
        }
    }

    private static void dish(String name, double nutrition, double taste, boolean heat, int perBatch, String needs) {
        new Food(name, LunchPacker.Kind.MEAL, nutrition, taste, heat, perBatch, needs);
    }

    private static void raw(String name, double nutrition, double taste) {
        new Food(name, LunchPacker.Kind.CROP, nutrition, taste, false, 1, "");
    }

    // ------------------------------------------------------------------ a village

    /** What makes one village different from the next. */
    static final class Town {
        int people, cooks, level, distance, stations;
        /** 0 campfire, 1 furnace, 2 smoker. */
        int stove;
        final double[] income = new double[THINGS.size()], start = new double[THINGS.size()];
        double coal, logs;
        long seed;
        /** Days (from, to) in which nothing grows, and in which nobody cooks; -1 for none. */
        int dryFrom = -1, dryTo = -1, noCookFrom = -1, noCookTo = -1;
    }

    /** {@code count} random villages that bring in enough to eat, of at least two kinds. */
    static List<Town> random(int count, long seed) {
        Random random = new Random(seed);
        List<Town> towns = new ArrayList<>();
        while (towns.size() < count) {
            Town town = random(random);
            double food = 0;
            for (int i = 0; i < town.income.length; i++) food += town.income[i] * WORTH[i];
            if (food >= 1.15 * 20 * town.people && cookable(town) >= 2) towns.add(town);
        }
        return towns;
    }

    private static int cookable(Town town) {
        int able = 0;
        for (Food food : FOODS) {
            if (food.dish == null || !food.meal()) continue;
            if (IntStream.of(food.things).allMatch(thing -> town.income[thing] > 0)) able++;
        }
        return able;
    }

    private static Town random(Random random) {
        Town town = new Town();
        town.people = (int) Math.round(4 * Math.exp(random.nextDouble() * Math.log(20)));
        town.cooks = Math.max(1, (int) Math.round(town.people / (18.0 + random.nextInt(20))));
        town.level = 1 + random.nextInt(100);
        town.distance = 5 + random.nextInt(90);
        town.stove = new int[] {0, 1, 1, 2, 2, 2}[random.nextInt(6)];
        town.stations = 1 + random.nextInt(town.cooks + 1);
        double[] weight = new double[THINGS.size()];
        double sum = 0;
        for (int i = 0; i < weight.length; i++) {
            if (WORTH[i] > 0 && random.nextDouble() < COMMON[i]) sum += weight[i] = .15 + random.nextDouble();
        }
        double rich = 1 + random.nextDouble() * 2;
        for (int i = 0; i < weight.length; i++) {
            if (weight[i] > 0) town.income[i] = town.people * 20 * rich * weight[i] / sum / WORTH[i];
        }
        for (int i = 1; i <= 4; i++) {
            if (random.nextDouble() < COMMON[i]) town.income[i] = town.people * .3 * random.nextDouble();
        }
        town.coal = random.nextDouble() < .75 ? town.people * random.nextDouble() * .5 : 0;
        town.logs = town.people * random.nextDouble() * 2;
        for (int i = 0; i < weight.length; i++) town.start[i] = town.income[i] * 2;
        town.seed = random.nextLong();
        return town;
    }

    /** The same village on its first days: a handful of people, one new cook, nothing in storage. */
    static Town brandNew(Town town, int stove) {
        int people = 4 + (int) (town.seed & 3);
        for (int i = 0; i < town.income.length; i++) town.income[i] *= people / (double) town.people;
        Arrays.fill(town.start, 0);
        town.people = people;
        town.cooks = town.level = town.stations = 1;
        town.stove = stove;
        town.coal = 0;
        town.logs = people;
        return town;
    }

    // ------------------------------------------------------------------ living there

    /** Shares are of all nutrition eaten, in percent; {@code hungry} of all waking time. */
    record Result(double meals, double raw, double hungry, double threeDishes, double mood) {}

    static List<Result> run(List<Town> towns, int fromDay, int toDay) {
        return towns.parallelStream().map(town -> new Life(town, fromDay).live(toDay)).toList();
    }

    /** The village a share of {@code part} is worse than (0.5 = the middle one). */
    static double at(List<Result> results, java.util.function.ToDoubleFunction<Result> what, double part) {
        List<Double> values = new ArrayList<>(results.stream().map(what::applyAsDouble).toList());
        Collections.sort(values);
        return values.get((int) Math.min(values.size() - 1, part * values.size()));
    }

    private static final class Villager {
        final int[] pack = new int[FOODS.size()];
        final List<Integer> lately = new ArrayList<>();
        int foods, favourite, disliked, endWork, sleepAt, wakeAt, dinnerAt;
        double hunger, mood = 80, visits;
        boolean guard, farmer, dined, shopped;

        int differentDishes() {
            return (int) lately.stream().distinct().filter(id -> FOODS.get(id).meal()).count();
        }

        /** What eating it adds, as DietMemory: the favourite is never dull. */
        double variety(Food food) {
            return food.id == favourite ? 2 : wish(food);
        }

        /** What it adds to wanting it next, as DietMemory.adjustment: here the favourite gets dull too. */
        double wish(Food food) {
            double joy = new double[] {2, 0, -1, -2, -3, -3, -3}[Collections.frequency(lately, food.id)];
            if (food.dish == null) joy = Math.min(0, joy);
            return joy + (food.id == favourite ? 2 : food.id == disliked ? -2 : 0);
        }
    }

    private record Coming(double at, Food food, double count) {}

    private static final class Life {
        final Town town;
        final int fromDay;
        final Random random;
        final double[] things;
        final double[] shelf = new double[FOODS.size()], making = new double[FOODS.size()];
        final List<Villager> villagers = new ArrayList<>();
        final List<Coming> coming = new ArrayList<>();
        final List<KitchenBrain.Dish> dishes = new ArrayList<>();
        final double[] cookFree, stationFree;
        final double speed;
        final int batches, carries, walk;
        double coal, logs;
        boolean counting;
        double mealFood, rawFood, allFood, awake, hungry, days, threeDishes, mood;

        Life(Town town, int fromDay) {
            this.town = town;
            this.fromDay = fromDay;
            random = new Random(town.seed);
            things = town.start.clone();
            coal = town.coal * 3;
            logs = town.logs * 3;
            double skill = (town.level - 1) / 99.0;
            speed = 1 + .25 * skill;
            batches = 2 * (4 + (int) Math.round(4 * skill));
            carries = 16 + (int) Math.round(48 * skill);
            walk = (int) (town.distance * 14.0) + 120;
            cookFree = new double[town.cooks];
            stationFree = new double[town.stations];
            for (Food food : FOODS) {
                if (food.dish == null) continue;
                KitchenBrain.Dish d = food.dish;
                dishes.add(new KitchenBrain.Dish(d.id, d.kind, d.perBatch, d.nutrition, d.usesWheat));
            }
            for (int i = 0; i < town.people; i++) {
                Villager villager = new Villager();
                int job = random.nextInt(100);
                villager.guard = job < 28;
                villager.farmer = job >= 28 && job < 45;
                villager.visits = villager.guard || job > 80 ? 0 : 1.3;
                villager.favourite = random.nextInt(FOODS.size());
                villager.disliked = random.nextInt(FOODS.size());
                villager.hunger = 60 + random.nextInt(40);
                villagers.add(villager);
            }
        }

        Result live(int toDay) {
            for (int day = 0; day < toDay; day++) {
                counting = day >= fromDay;
                for (Villager villager : villagers) newDay(villager);
                for (int step = 0; step < 120; step++) {
                    int time = step * 200;
                    double now = day * 24000.0 + time;
                    if (time >= 1000 && time < 9000 && !(day >= town.dryFrom && day < town.dryTo)) harvest();
                    coming.removeIf(food -> {
                        if (food.at() > now) return false;
                        shelf[food.food().id] += food.count();
                        making[food.food().id] = Math.max(0, making[food.food().id] - food.count());
                        return true;
                    });
                    if (time >= 400 && time < 12000 && !(day >= town.noCookFrom && day < town.noCookTo)) {
                        for (int cook = 0; cook < cookFree.length; cook++) {
                            if (cookFree[cook] > now) continue;
                            double busy = shoppingTrip(now, 12000 - time);
                            cookFree[cook] = now + (busy > 0 ? busy : 400);
                        }
                    }
                    for (Villager villager : villagers) live(villager, time);
                }
                if (!counting) continue;
                for (Villager villager : villagers) {
                    days++;
                    if (villager.differentDishes() >= MealVariety.WELL_FED) threeDishes++;
                }
            }
            double eaten = Math.max(1, allFood);
            return new Result(100 * mealFood / eaten, 100 * rawFood / eaten, 100 * hungry / awake,
                    100 * threeDishes / days, mood / awake);
        }

        private void newDay(Villager villager) {
            villager.wakeAt = 23200 + random.nextInt(700);
            villager.endWork = 11800 + random.nextInt(700);
            villager.sleepAt = 14500 + random.nextInt(1000);
            villager.dinnerAt = villager.endWork + 300 + random.nextInt(900);
            villager.dined = villager.shopped = false;
        }

        private void harvest() {
            for (int i = 0; i < things.length; i++) things[i] += town.income[i] / 40 * (.5 + random.nextDouble());
            coal += town.coal / 40;
            logs += town.logs / 40;
        }

        // -------------------------------------------------------------- the cook

        /** One shopping trip, several dishes; the ticks it took, 0 when there was nothing to make. */
        private double shoppingTrip(double now, double left) {
            double used = 0, carried = 0;
            boolean first = true;
            for (int round = 0; round < 8; round++) {
                KitchenBrain.Pick pick = KitchenBrain.choose(look(),
                        new KitchenBrain.Trip(walk, first, batches, carries - carried, left - used - walk));
                if (pick == null) break;
                Food food = FOODS.stream().filter(f -> f.name.equals(pick.dish().id)).findFirst().orElseThrow();
                used += make(food, pick.batches(), now + walk + used);
                carried += pick.batches() * pick.dish().perBatch;
                first = false;
                if (used > Math.min(5000, left * .6) || carried >= carries) break;
            }
            return first ? 0 : used + walk;
        }

        private KitchenBrain.Shelf look() {
            for (KitchenBrain.Dish dish : dishes) {
                Food food = food(dish);
                dish.have = shelf[food.id] + making[food.id];
            }
            double kept = KitchenBrain.kept(KitchenBrain.food(dishes), town.people);
            double wheat = Math.max(0, things[0] - kept);
            double fires = town.stove == 0 ? 1e6 : Math.floor(coal * 8 + Math.max(0, logs - kept) * 1.5);
            for (KitchenBrain.Dish dish : dishes) {
                Food food = food(dish);
                double can = 1e6;
                for (int i = 0; i < food.things.length; i++) {
                    can = Math.min(can, Math.floor((food.things[i] == 0 ? wheat : things[food.things[i]]) / food.counts[i]));
                }
                dish.batches = can;
                dish.ready = food.heat ? Math.min(can, fires) : can;
                dish.ticks = ticks(food);
                dish.joy = villagers.stream().mapToDouble(v -> food.taste + v.wish(food)).average().orElse(0);
            }
            return KitchenBrain.look(town.people, wheat, dishes);
        }

        private Food food(KitchenBrain.Dish dish) {
            return FOODS.get(dishes.indexOf(dish));
        }

        private double ticks(Food food) {
            if (!food.heat) return 100 / speed;
            double one = new double[] {1200, 400, 200}[town.stove] / speed;
            return food.dish.perBatch > 1 ? one : one / (town.stove == 0 ? 4 : 2);
        }

        private double make(Food food, int count, double now) {
            for (int i = 0; i < food.things.length; i++) things[food.things[i]] -= food.counts[i] * count;
            double time = ticks(food) * count + 25 * food.things.length;
            if (food.heat && town.stove > 0) {
                double fromCoal = Math.min(coal, count / 8.0);
                coal -= fromCoal;
                logs = Math.max(0, logs - (count - fromCoal * 8) / 1.5);
            }
            int station = 0;
            for (int i = 1; i < stationFree.length; i++) if (stationFree[i] < stationFree[station]) station = i;
            double wait = Math.max(0, stationFree[station] - now);
            stationFree[station] = now + wait + time;
            double made = count * food.dish.perBatch;
            making[food.id] += made;
            coming.add(new Coming(now + wait + time + walk, food, made));
            return wait + time;
        }

        // -------------------------------------------------------------- everybody else

        private void live(Villager villager, int time) {
            if (time >= villager.sleepAt && time < villager.wakeAt) {
                villager.hunger = Math.max(0, villager.hunger - .23);
                cheer(villager, 9400.0 / (villager.wakeAt - villager.sleepAt));
                return;
            }
            boolean work = time < villager.endWork, evening = !work && time < villager.sleepAt;
            villager.hunger = Math.max(0, villager.hunger - (work ? 2.0 : 1.3));
            if (work) villager.mood = Math.max(0, villager.mood - (villager.guard ? .7 : .4));
            else if (evening) cheer(villager, villager.guard ? .4 : 1.6);
            if (villager.hunger < 25) villager.mood = Math.max(0, villager.mood - 1.6);
            if (counting) {
                awake++;
                mood += villager.mood;
                if (villager.hunger < 15) hungry++;
            }
            if (work && villager.farmer && villager.foods < LunchPacker.FULL && random.nextDouble() < .35) pickOwnCrop(villager);
            if (villager.foods == 0
                    || work && random.nextDouble() < villager.visits / 60
                    || evening && !villager.shopped && random.nextDouble() < .1 * villager.visits
                    || evening && !villager.shopped && villager.foods <= 4 && random.nextDouble() < .15) {
                if (evening) villager.shopped = true;
                restock(villager);
            }
            if (villager.foods == 0) return;
            boolean window = time >= 23200 || time < 1500 || time >= 5500 && time < 7000;
            if (evening && !villager.dined && time >= villager.dinnerAt) {
                villager.dined = true;
                if (villager.hunger < 75) eat(villager, true, 90);
            } else if (villager.hunger <= 20 || villager.hunger < (window ? 75 : 30) && !villager.guard && random.nextDouble() < .25) {
                eat(villager, window, window ? 90 : 60);
            } else if (evening && time >= villager.sleepAt - 400 && villager.hunger < 55) {
                eat(villager, false, 55);
            }
        }

        private void cheer(Villager villager, double gain) {
            float most = MealVariety.ceiling(villager.lately.size(), villager.differentDishes(), false);
            if (villager.mood < most) villager.mood = Math.min(most, villager.mood + gain);
        }

        private void pickOwnCrop(Villager villager) {
            Food own = null;
            for (Food food : FOODS) {
                if (food.kind == LunchPacker.Kind.CROP && town.income[food.thing()] > (own == null ? 0 : town.income[own.thing()])) own = food;
            }
            if (own == null) return;
            villager.pack[own.id]++;
            villager.foods++;
        }

        /** At storage: crops back for real meals, then the pack filled, as StorageSupplyRestocker does it. */
        private void restock(Villager villager) {
            int held = 0;
            for (int count : villager.pack) if (count > 0) held++;
            // A farmer carries seed, tools and the harvest: one or two slots are all it has.
            int kinds = LunchPacker.kinds(held, villager.farmer ? 2 : 4, LunchPacker.MAX_KINDS, villager.farmer);
            List<LunchPacker.Food<Food>> foods = foods(villager);
            int[] after = LunchPacker.plan(foods, town.people, kinds, 0);
            for (int i = 0; i < after.length; i++) move(villager, foods.get(i).item(), after[i] - foods.get(i).carried());
        }

        private List<LunchPacker.Food<Food>> foods(Villager villager) {
            List<LunchPacker.Food<Food>> foods = new ArrayList<>();
            for (Food food : FOODS) {
                int stock = (int) Math.floor(food.dish == null ? things[food.thing()] : shelf[food.id]);
                if (stock > 0 || villager.pack[food.id] > 0) {
                    foods.add(new LunchPacker.Food<>(food, food.kind, liking(villager, food), stock, villager.pack[food.id], food.rationed()));
                }
            }
            return foods;
        }

        private void move(Villager villager, Food food, int count) {
            if (food.dish == null) things[food.thing()] -= count;
            else shelf[food.id] -= count;
            villager.pack[food.id] += count;
            villager.foods += count;
        }

        /** As FoodCatalog.preference: real meals first, sweets next, crops last. */
        private static double liking(Villager villager, Food food) {
            return (food.meal() ? 100 : food.kind == LunchPacker.Kind.TREAT ? 50 : 0) + food.taste + villager.wish(food);
        }

        private void eat(Villager villager, boolean mealTime, double until) {
            double joy = 0;
            for (int bite = 0; bite < 6 && villager.foods > 0 && villager.hunger < until - .5; bite++) {
                Food best = null;
                for (Food food : FOODS) {
                    if (villager.pack[food.id] > 0 && (best == null || liking(villager, food) > liking(villager, best))) best = food;
                }
                villager.pack[best.id]--;
                villager.foods--;
                villager.hunger = Math.min(100, villager.hunger + best.nutrition * 8);
                if (bite == 0) {
                    joy = best.taste + (mealTime ? villager.variety(best) : 0);
                    if (MealVariety.remembers(mealTime, best.meal())) {
                        villager.lately.add(best.id);
                        if (villager.lately.size() > 6) villager.lately.remove(0);
                    }
                }
                if (!counting) continue;
                allFood += best.nutrition;
                if (best.meal()) mealFood += best.nutrition;
                if (best.dish == null) rawFood += best.nutrition;
            }
            joy = Math.max(-3, Math.min(8, joy));
            if (joy > 0) cheer(villager, joy);
            else villager.mood = Math.max(0, villager.mood + joy);
        }
    }

    private KitchenTowns() {}
}
