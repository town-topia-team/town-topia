package com.alex.test.village.villagers.cook;

import com.alex.test.ModItems;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.KitchenStations;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.stats.FoodCatalog;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.cook.behavior.CookActivity.Recipe;
import com.alex.test.village.villagers.cook.settings.CookSettings;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.settings.EnchanterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.supplies.WoodCutting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the cook makes, shared by live cooking ({@link CookActivity}) and the away cook
 * ({@code economy/away/jobs/CookAway}) so both follow the same rules.
 *
 * <ul>
 *   <li><b>Choosing.</b> The storage room's Stock tab first, in the player's order. Then
 *       {@link KitchenBrain}: the dish worth most to this village for a minute of his time.
 *       This class only fills in its numbers from the game ({@link #shelf}).</li>
 *   <li><b>One shopping trip.</b> {@link #shoppingList}: several dishes, with the planks, bowls
 *       and sugar made for them, fetched in one go and cooked one after the other.</li>
 *   <li><b>Stations.</b> Smoker 10 s, furnace 20 s, both 2 dishes at a time; campfire 60 s, 4 at
 *       a time and no fuel; crafting table 5 s. A blast furnace cooks no food (vanilla rules).
 *       Charcoal is furnace-only.</li>
 *   <li><b>Fuel.</b> Vanilla burn values: coal and charcoal smelt 8 items, a log or a plank 1.5.
 *       Heat left in a station is kept for the next visit, wood burns first while there is
 *       hardly any coal, and spare logs become charcoal while there is little.</li>
 *   <li><b>Left alone.</b> With a day of food ready, 16 wheat (animals and seed) and 16 logs stay
 *       in storage; always the gold the player set aside and the enchanters' sugar cane.</li>
 * </ul>
 */
public final class CookPlanner {

    /** Dishes, and ticks of cooking, on one shopping list at most, and the share of the time left it may take. */
    private static final int LIST_DISHES = 8;
    private static final double LIST_TICKS = 5_000.0;
    private static final double LIST_SHARE = 0.6;
    /** Under this much coal and charcoal, wood goes on the fire first: some stays for torches. */
    private static final int COAL_FOR_OTHERS = 4;

    /**
     * A dish to cook, where, and how many batches. {@code order} is the storage room's Stock tab
     * row it is cooked for, or null for the village's own shelves.
     */
    public record Plan(Recipe recipe, @Nullable HeatSource heat, int batches, @Nullable StockReserves.Want order) {
        public Plan(Recipe recipe, @Nullable HeatSource heat, int batches) {
            this(recipe, heat, batches, null);
        }

        public Plan times(int batches) {
            return new Plan(recipe, heat, batches, order);
        }

        public Plan on(HeatSource heat) {
            return new Plan(recipe, heat, batches, order);
        }

        public int output() {
            return batches * recipe.outputPerBatch();
        }
    }

    /** What the cook can do in one trip: dishes he can carry back, slots for ingredients, work ticks left today. */
    public record Bag(int room, int slots, double timeLeft) {}

    /** Charcoal made in one visit to the furnace. */
    public static final int CHARCOAL_BATCH = 4;

    /** Vanilla: three planks make four bowls. */
    private static final int PLANKS_PER_BOWL_BATCH = 3;
    private static final int BOWLS_PER_BATCH = 4;

    /**
     * Sugar cane the cook leaves in storage for each enchanter that presses its
     * own paper: three books' worth. Sugar is a pinch per pie; the enchanter's
     * books are a whole job's material.
     */
    public static final int CANE_KEPT_PER_ENCHANTER = 9;

    /** Heat sources in the order the cook reaches for them: fastest first. */
    private static final List<HeatSource> HEAT_PREFERENCE =
            List.of(HeatSource.SMOKER, HeatSource.FURNACE, HeatSource.CAMPFIRE);

    private CookPlanner() {}

    // =========================================================================
    // Pantry
    // =========================================================================

    /** Items the cook can draw on, by count: storage, plus whatever it carries. */
    public static final class Pantry {
        private final Map<Item, Integer> counts;
        /** The Stock tab rows the cook works on first, most urgent first. */
        private List<StockReserves.Want> orders = List.of();
        /** What those rows hold back: their ingredients, and the player's own dishes. */
        private Map<Item, Integer> held = Map.of();
        /** Dishes the village's other cooks are making or bringing: as good as on the shelf. */
        private Map<Item, Integer> coming = Map.of();
        /** Whom the cook feeds; null when unknown. */
        @Nullable private VillageManager village;
        private int villagers;
        /** Items the kitchen's warm stations can still cook without new fuel, less what a list already uses. */
        private double warmth;
        /** Ticks for one trip to storage and back. */
        private double trip = 300;
        /** Sugar cane left for the village's enchanters' paper ({@link #CANE_KEPT_PER_ENCHANTER} each). */
        private int caneKept;
        /** These are the village's own shelves ({@link #shelves}): wheat and logs are left on them. */
        private boolean shelves;
        /** {@link #shelves} of this pantry, until something is added. */
        @Nullable private Pantry free;
        /** Average joy per dish, worked out when first asked. */
        @Nullable private Map<Item, Double> joy;

        public Pantry(Map<Item, Integer> counts) {
            this.counts = new HashMap<>(counts);
        }

        private Pantry(Pantry other) {
            this(other.counts);
            orders = other.orders;
            held = other.held;
            coming = other.coming;
            village = other.village;
            villagers = other.villagers;
            warmth = other.warmth;
            trip = other.trip;
            caneKept = other.caneKept;
            shelves = other.shelves;
            // Worked out once for all copies: it asks every villager about every dish.
            other.joy(Items.BREAD);
            joy = other.joy;
        }

        /** Heat left in the kitchen's stations from earlier visits. */
        public Pantry withWarmth(double warmth) {
            this.warmth = Math.max(0.0, warmth);
            return this;
        }

        /** Dishes other cooks are making or carrying ({@link KitchenBoard#others}). */
        public Pantry withComing(Map<Item, Integer> coming) {
            this.coming = coming;
            return this;
        }

        /** How long a trip to storage takes ({@link VillageKitchens#storageTrip}). */
        public Pantry withTrip(double ticks) {
            this.trip = ticks;
            return this;
        }

        /** The storage room's Stock tab: rows to cook for, and what they hold back. */
        public Pantry withOrders(List<StockReserves.Want> orders, Map<Item, Integer> held) {
            this.orders = List.copyOf(orders);
            this.held = Map.copyOf(held);
            return this;
        }

        public List<StockReserves.Want> orders() {
            return orders;
        }

        public double trip() {
            return trip;
        }

        /** The same pantry again, to change: what the Menu page's "what if" asks with. */
        public Pantry copy() {
            return new Pantry(this);
        }

        /** Whom the cook is cooking for. */
        public Pantry forVillage(@Nullable VillageManager village) {
            if (village == null) return this;
            this.village = village;
            joy = null;
            villagers = village.getVillagers().size();
            caneKept = caneKept(village);
            return this;
        }

        /**
         * This pantry less what the Stock tab holds back, and with the wheat and logs the
         * cook leaves alone: what the village's own dishes may use, and how full its
         * shelves really are.
         */
        public Pantry shelves() {
            if (shelves) return this;
            if (free == null) {
                free = new Pantry(this);
                held.forEach((item, n) -> free.counts.merge(item, -n, Integer::sum));
                free.counts.replaceAll((item, n) -> Math.max(0, n));
                free.held = Map.of();
                free.shelves = true;
            }
            return free;
        }

        /** Sugar cane the cook may turn into sugar: what is above the enchanters' share. */
        public int spareCane() {
            return Math.max(0, count(Items.SUGAR_CANE) - caneKept);
        }

        /** Of a dish: on the shelf, in his hands, and on its way from the other cooks. */
        int have(Item dish) {
            return Math.max(0, count(dish)) + coming.getOrDefault(dish, 0);
        }

        /** Wheat, and logs, left alone: only on the village's own shelves, and only with a day of food ready. */
        public int kept() {
            if (!shelves || villagers <= 0) return 0;
            double food = 0;
            for (Recipe recipe : CookActivity.recipes()) food += have(recipe.result()) * (double) recipe.nutrition();
            return KitchenBrain.kept(food, villagers);
        }

        /** How much the villagers would enjoy {@code dish} now, on average: its taste, how new it is, who loves it. */
        double joy(Item dish) {
            if (joy == null) {
                joy = new HashMap<>();
                Collection<VillagerModel> eaters = village == null ? List.of() : village.getVillagers();
                for (Recipe recipe : CookActivity.recipes()) {
                    Item item = recipe.result();
                    double sum = 0;
                    for (VillagerModel eater : eaters) sum += eater.brain().needs().diet.adjustment(item);
                    joy.put(item, FoodCatalog.baseTaste(item) + (eaters.isEmpty() ? 0 : sum / eaters.size()));
                }
            }
            return joy.getOrDefault(dish, 0.0);
        }

        public int count(Item item) {
            return counts.getOrDefault(item, 0);
        }

        public void add(Item item, int delta) {
            counts.merge(item, delta, Integer::sum);
            free = null;
        }

        public int count(TagKey<Item> tag) {
            int total = 0;
            for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
                if (entry.getValue() > 0 && is(entry.getKey(), tag)) total += entry.getValue();
            }
            return total;
        }

        /** The items of {@code tag} there are, most plentiful first. */
        List<Map.Entry<Item, Integer>> all(TagKey<Item> tag) {
            List<Map.Entry<Item, Integer>> all = new ArrayList<>();
            for (Map.Entry<Item, Integer> entry : counts.entrySet()) {
                if (entry.getValue() > 0 && is(entry.getKey(), tag)) all.add(Map.entry(entry.getKey(), entry.getValue()));
            }
            all.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
            return all;
        }

        Map<Item, Integer> entries() {
            return counts;
        }

        /** {@code plan} is on the list: its ingredients and heat are spoken for, its dishes as good as made. */
        void spend(Plan plan) {
            boolean ordered = plan.order() != null;
            Map<Item, Integer> stillHeld = ordered ? new HashMap<>(held) : held;
            for (Map.Entry<Item, Integer> input : plan.recipe().inputsPerBatch().entrySet()) {
                int n = input.getValue() * plan.batches();
                add(input.getKey(), -n);
                if (ordered) stillHeld.computeIfPresent(input.getKey(), (item, was) -> Math.max(0, was - n));
            }
            add(plan.recipe().result(), plan.output());
            if (ordered) {
                stillHeld.merge(plan.recipe().result(), plan.output(), Integer::sum);
                held = stillHeld;
            }
            if (burnsFuel(plan.heat())) warmth -= plan.batches();
            free = null;
        }
    }

    private static boolean is(Item item, TagKey<Item> tag) {
        return item.builtInRegistryHolder().is(tag);
    }

    /** Sugar cane the cook leaves in {@code village}'s storage for its enchanters' paper. */
    public static int caneKept(VillageManager village) {
        int kept = 0;
        for (VillagerModel villager : village.getVillagers()) {
            if (pressesPaper(villager.puppet())) kept += CANE_KEPT_PER_ENCHANTER;
        }
        return kept;
    }

    /** An enchanter at work that makes its own paper from sugar cane ("Paper and Book Crafting"). */
    private static boolean pressesPaper(@Nullable NpcEntity npc) {
        if (npc == null || npc.getProfession() != Profession.ENCHANTER) return false;
        ProfessionSettings settings = ProfessionSettings.of(npc, EnchanterSettingsSchema.SCHEMA);
        return settings.getBool(EnchanterSettingsSchema.WORK_ENABLED)
                && settings.getBool(EnchanterSettingsSchema.MAKE_BOOKS);
    }

    // =========================================================================
    // Stations
    // =========================================================================

    /**
     * Ticks a batch takes at level 1 on {@code heat}; null is the crafting
     * table. Twice vanilla: smoker 10 s, furnace 20 s, campfire 60 s; table 5 s.
     */
    public static int stationTicks(@Nullable HeatSource heat) {
        if (heat == null) return CookBalance.TABLE_TICKS;
        return switch (heat) {
            case SMOKER -> CookBalance.SMOKER_TICKS;
            case FURNACE -> CookBalance.FURNACE_TICKS;
            case CAMPFIRE -> CookBalance.CAMPFIRE_TICKS;
            // Cooks no food (canCook); only here so the switch is whole.
            case BLAST_FURNACE -> CookBalance.FURNACE_TICKS;
        };
    }

    public static boolean burnsFuel(@Nullable HeatSource heat) {
        return heat == HeatSource.SMOKER || heat == HeatSource.FURNACE;
    }

    /** Vanilla's rules: smokers and campfires cook food only, blast furnaces no food. */
    public static boolean canCook(HeatSource heat, Recipe recipe) {
        return switch (heat) {
            case FURNACE -> true;
            case SMOKER, CAMPFIRE -> recipe.result() != Items.CHARCOAL;
            case BLAST_FURNACE -> false;
        };
    }

    /** Batches cooking at the same time: only what is one dish a batch, two in an oven and four round a campfire. */
    public static int pots(@Nullable HeatSource heat, Recipe recipe) {
        if (heat == null || recipe.outputPerBatch() != 1) return 1;
        return heat == HeatSource.CAMPFIRE ? CookBalance.CAMPFIRE_POTS : CookBalance.OVEN_POTS;
    }

    /** The fastest heat source that can cook {@code recipe}; one that burns fuel only when there is fuel. */
    @Nullable
    public static HeatSource pickHeat(KitchenStations kitchen, Recipe recipe, boolean hasFuel) {
        for (HeatSource heat : HEAT_PREFERENCE) {
            if (kitchen.getHeatPos(heat) == null || !canCook(heat, recipe)) continue;
            if (burnsFuel(heat) && !hasFuel) continue;
            return heat;
        }
        return null;
    }

    /**
     * The kinds of heat {@code recipe} can be cooked on instead of a busy {@code planned} one, that
     * one first, then the fastest. One that burns fuel only when the planned one does: the fuel is
     * on the list, or there is none.
     */
    public static List<HeatSource> heatsInstead(KitchenStations kitchen, Recipe recipe, HeatSource planned) {
        List<HeatSource> heats = new ArrayList<>(List.of(planned));
        for (HeatSource heat : HEAT_PREFERENCE) {
            if (heat == planned || kitchen.getHeatPos(heat) == null || !canCook(heat, recipe)) continue;
            if (!burnsFuel(heat) || burnsFuel(planned)) heats.add(heat);
        }
        return heats;
    }

    // =========================================================================
    // Fuel
    // =========================================================================

    /** Items one piece of fuel smelts, as in vanilla; 0 when it is not fuel to a cook. */
    public static double smeltsPerFuel(Item item) {
        if (item == Items.COAL || item == Items.CHARCOAL) return 8.0;
        if (isWood(item)) return 1.5;
        return 0.0;
    }

    public static boolean isWood(Item item) {
        return is(item, ItemTags.LOGS) || is(item, ItemTags.PLANKS);
    }

    public static boolean isFuel(Item item) {
        return smeltsPerFuel(item) > 0;
    }

    /** Whether {@code item} may go on the fire: wood only with "Burn wood" on. */
    public static boolean mayBurn(Item item, CookSettings settings) {
        return isFuel(item) && (!isWood(item) || settings.burnsWood());
    }

    /**
     * Items the fuel in {@code pantry} could smelt, after {@code batches} worth of the
     * recipe's own inputs, plus the heat its warm stations still hold.
     */
    public static double fuelSmelts(Pantry pantry, CookSettings settings, Recipe recipe, int batches) {
        double smelts = pantry.warmth;
        int logs = 0;
        for (Map.Entry<Item, Integer> entry : pantry.entries().entrySet()) {
            Item item = entry.getKey();
            if (!mayBurn(item, settings)) continue;
            int spare = entry.getValue() - recipe.inputsPerBatch().getOrDefault(item, 0) * batches;
            if (spare <= 0) continue;
            if (is(item, ItemTags.LOGS)) logs += spare;
            else smelts += spare * smeltsPerFuel(item);
        }
        return Math.max(0, smelts + Math.max(0, logs - pantry.kept()) * 1.5);
    }

    /** Whether there is hardly any coal and charcoal: then wood burns first, so some is left for torches. */
    public static boolean coalScarce(Pantry pantry) {
        return pantry.count(Items.COAL) + pantry.count(Items.CHARCOAL) < COAL_FOR_OTHERS;
    }

    /**
     * The fuel to take: coal and charcoal, then planks (a log makes four), then logs, with
     * {@code logsKept} of those left where they are. While coal is scarce, wood goes first.
     * Null when there is none he may burn.
     */
    @Nullable
    public static Item bestFuel(Pantry pantry, CookSettings settings, boolean coalScarce, int logsKept) {
        Item best = null;
        int bestRank = Integer.MAX_VALUE;
        boolean logs = pantry.count(ItemTags.LOGS) > logsKept;
        for (Map.Entry<Item, Integer> entry : pantry.entries().entrySet()) {
            Item item = entry.getKey();
            if (entry.getValue() <= 0 || !mayBurn(item, settings)) continue;
            boolean log = is(item, ItemTags.LOGS);
            if (log && !logs) continue;
            int rank = !isWood(item) ? (coalScarce ? 3 : 0) : log ? 2 : 1;
            if (rank < bestRank) {
                best = item;
                bestRank = rank;
            }
        }
        return best;
    }

    // =========================================================================
    // Choosing: the numbers KitchenBrain asks for
    // =========================================================================

    /** What {@link KitchenBrain} takes {@code recipe} for. */
    public static KitchenBrain.Kind kind(Item dish) {
        if (dish == Items.COOKIE) return KitchenBrain.Kind.TREAT;
        if (dish == Items.BREAD) return KitchenBrain.Kind.BREAD;
        if (dish == Items.GOLDEN_CARROT || dish == Items.GOLDEN_APPLE || dish == Items.DRIED_KELP) {
            return KitchenBrain.Kind.EXTRA;
        }
        return KitchenBrain.Kind.MEAL;
    }

    /** How many of {@code dish} a village of {@code people} wants ready: what milk and gold are brought in for. */
    public static int usualGoal(int people, Item dish) {
        Recipe recipe = StockReserves.recipeFor(dish);
        return recipe == null ? 0 : (int) Math.ceil(KitchenBrain.usualGoal(people, recipe.nutrition(), kind(dish)));
    }

    /**
     * The village's shelves as {@link KitchenBrain} sees them: one entry per recipe, in
     * {@link CookActivity#recipes()} order, with how many to have ready. {@code skip} are
     * dishes he leaves for now.
     */
    public static KitchenBrain.Shelf shelf(KitchenStations kitchen, Pantry pantry, CookSettings settings,
                                           int level, Set<Item> skip) {
        Pantry shelves = pantry.shelves();
        boolean table = kitchen.getCraftingTablePos() != null;
        boolean stove = hasStove(kitchen);
        List<KitchenBrain.Dish> dishes = new ArrayList<>();
        for (Recipe recipe : CookActivity.recipes()) {
            KitchenBrain.Dish dish = new KitchenBrain.Dish(BuiltInRegistries.ITEM.getKey(recipe.result()).getPath(),
                    kind(recipe.result()), recipe.outputPerBatch(), recipe.nutrition(),
                    recipe.inputsPerBatch().containsKey(Items.WHEAT));
            dish.have = shelves.have(recipe.result());
            dish.joy = shelves.joy(recipe.result());
            HeatSource heat = null;
            if (settings.allowsRecipe(recipe.result()) && (recipe.needsFurnace() ? stove : table)) {
                dish.batches = batchesOf(shelves, settings, recipe, false);
                dish.ready = skip.contains(recipe.result()) ? 0 : dish.batches;
                if (dish.ready >= 1 && recipe.needsFurnace()) {
                    double fuel = fuelSmelts(shelves, settings, recipe, 1);
                    heat = pickHeat(kitchen, recipe, fuel >= 1);
                    if (heat == null) dish.ready = 0;
                    else if (burnsFuel(heat)) dish.ready = Math.min(dish.ready, Math.floor(fuel));
                }
            }
            dish.ticks = CookBalance.batchTicks(level, stationTicks(heat)) / (double) pots(heat, recipe);
            dishes.add(dish);
        }
        return KitchenBrain.look(shelves.villagers, Math.max(0, shelves.count(Items.WHEAT) - shelves.kept()), dishes);
    }

    private static boolean hasStove(KitchenStations kitchen) {
        return HEAT_PREFERENCE.stream().anyMatch(heat -> kitchen.getHeatPos(heat) != null);
    }

    /**
     * Batches of {@code recipe} the pantry's ingredients cover, bowls and sugar he can still make
     * included. A Stock tab row ({@code ordered}) may use the gold the player set aside: that is
     * the village's limit, not the player's.
     */
    private static int batchesOf(Pantry pantry, CookSettings settings, Recipe recipe, boolean ordered) {
        int batches = Integer.MAX_VALUE;
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            batches = Math.min(batches, usable(pantry, settings, entry.getKey(), ordered) / Math.max(1, entry.getValue()));
        }
        return batches == Integer.MAX_VALUE ? 0 : batches;
    }

    /** How much of {@code item} the cook may cook with, counting the bowls and sugar he can still make. */
    private static int usable(Pantry pantry, CookSettings settings, Item item, boolean ordered) {
        int have = pantry.count(item);
        if (item == Items.GOLD_INGOT && !ordered) have -= settings.goldReserve();
        if (item == Items.WHEAT) have -= pantry.kept();
        if (item == Items.BOWL) have += bowlsFromPlanks(pantry);
        // The cook presses its own sugar from the cane the enchanters can spare.
        if (item == Items.SUGAR) have += pantry.spareCane();
        return Math.max(0, have);
    }

    /** Batches of {@code recipe} the ingredients on the shelves would make, ON or OFF on the Menu. */
    static int possible(Pantry shelves, CookSettings settings, Recipe recipe) {
        return batchesOf(shelves, settings, recipe, false);
    }

    /** The ingredients there are too few of for one batch of {@code recipe}. */
    static List<Item> missing(Pantry shelves, CookSettings settings, Recipe recipe) {
        List<Item> missing = new ArrayList<>();
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            if (usable(shelves, settings, entry.getKey(), false) < entry.getValue()) missing.add(entry.getKey());
        }
        return missing;
    }

    /** The dish worth most to the village now, or null when its shelves want nothing he can make. */
    @Nullable
    private static Plan chooseForShelves(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level,
                                         Set<Item> skip, KitchenBrain.Trip trip) {
        KitchenBrain.Shelf shelf = shelf(kitchen, pantry, settings, level, skip);
        KitchenBrain.Pick pick = KitchenBrain.choose(shelf, trip);
        if (pick == null || pick.batches() < 1) return null;
        Recipe recipe = CookActivity.recipes().get(shelf.dishes().indexOf(pick.dish()));
        return new Plan(recipe, heatFor(kitchen, pantry.shelves(), settings, recipe), pick.batches());
    }

    @Nullable
    private static HeatSource heatFor(KitchenStations kitchen, Pantry pantry, CookSettings settings, Recipe recipe) {
        return recipe.needsFurnace()
                ? pickHeat(kitchen, recipe, fuelSmelts(pantry, settings, recipe, 1) >= 1) : null;
    }

    /**
     * The first Stock tab row the cook can start on: a station for it, and one batch of
     * inputs. Rows ignore the Menu and the gold reserve, which are the village's limits,
     * not the player's.
     */
    @Nullable
    private static Plan chooseOrder(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level,
                                    Set<Item> skip, int room) {
        for (StockReserves.Want want : pantry.orders()) {
            if (skip.contains(want.item())) continue;
            Recipe recipe = StockReserves.recipeFor(want.item());
            if (recipe == null) continue;
            int can = batchesOf(pantry, settings, recipe, true);
            if (can < 1) continue;
            HeatSource heat = heatFor(kitchen, pantry, settings, recipe);
            if (recipe.needsFurnace() ? heat == null : kitchen.getCraftingTablePos() == null) continue;
            if (burnsFuel(heat)) can = Math.min(can, (int) Math.floor(fuelSmelts(pantry, settings, recipe, 1)));
            int batches = Math.min(Math.min(CookBalance.batchesPerVisit(level), can),
                    Math.min(StockReserves.batches(recipe, want.units()), Math.max(1, room / recipe.outputPerBatch())));
            return new Plan(recipe, heat, Math.max(1, batches), want);
        }
        return null;
    }

    // =========================================================================
    // One shopping trip
    // =========================================================================

    /** Whether there is anything to cook, or charcoal to make: what the villager's brain asks. */
    public static boolean hasWork(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level,
                                  Set<Item> skip, Bag bag) {
        return next(kitchen, pantry, settings, level, skip, bag, 0, 0, true) != null
                || !skip.contains(Items.CHARCOAL) && charcoal(kitchen, pantry, settings) != null;
    }

    @Nullable
    private static Plan next(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level, Set<Item> skip,
                             Bag bag, int carried, double used, boolean first) {
        Plan plan = chooseOrder(kitchen, pantry, settings, level, skip, bag.room() - carried);
        if (plan != null) return plan;
        return chooseForShelves(kitchen, pantry, settings, level, skip, new KitchenBrain.Trip(pantry.trip(), first,
                CookBalance.batchesPerVisit(level), bag.room() - carried, bag.timeLeft() - pantry.trip() - used));
    }

    /**
     * What to cook on one trip to storage, in the order it is cooked: the player's orders first,
     * in the order of the Stock tab, then table jobs, then stove by stove, charcoal last. Planks,
     * bowls and sugar come before what they are for.
     * Dishes are added while there is time for them, room to carry them back and slots for
     * their ingredients. Empty when there is nothing to do.
     */
    public static List<Plan> shoppingList(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level,
                                          Set<Item> skip, Bag bag) {
        List<Plan> list = new ArrayList<>();
        Pantry left = new Pantry(pantry);
        Set<Item> no = new HashSet<>(skip);
        double most = Math.min(LIST_TICKS, bag.timeLeft() * LIST_SHARE);
        double used = 0;
        int carried = 0;
        // Steps at the front that are for the player's orders.
        int orders = 0;
        for (int dishes = 0; dishes < LIST_DISHES && carried < bag.room() && used <= most; ) {
            Plan plan = next(kitchen, left, settings, level, no, bag, carried, used, list.isEmpty());
            if (plan == null) break;
            List<Plan> steps = fitting(list, left, plan, bag.slots());
            if (steps == null) {
                no.add(plan.recipe().result());
                continue;
            }
            for (Plan step : steps) {
                left.spend(step);
                used += roundsOf(step) * (double) CookBalance.batchTicks(level, stationTicks(step.heat()));
            }
            boolean front = plan.order() != null && orders == list.size();
            list.addAll(steps);
            if (front) orders = list.size();
            carried += steps.get(steps.size() - 1).output();
            dishes++;
            if (plan.order() != null) no.add(plan.recipe().result());
        }
        list = KitchenBrain.cookingOrder(list, orders, CookPlanner::station);
        // Food first: charcoal with what is left of the trip, or when there is nothing to cook.
        if (!skip.contains(Items.CHARCOAL) && used <= most) {
            Plan charcoal = charcoal(kitchen, left, settings);
            if (charcoal != null && (list.isEmpty() || slots(list, List.of(charcoal)) <= bag.slots())) list.add(charcoal);
        }
        return list;
    }

    /**
     * {@code plan} with what is made for it first, in as many batches as the pack has slots for
     * beside {@code list}; null when it does not fit at all. The list's first dish always fits
     * with one batch: a cake alone wants six slots.
     */
    @Nullable
    private static List<Plan> fitting(List<Plan> list, Pantry pantry, Plan plan, int slots) {
        List<Plan> one = steps(pantry, plan.times(1));
        if (one == null) return null;
        int fewest = slots(list, one);
        if (fewest > slots && !list.isEmpty()) return null;
        int limit = Math.max(slots, fewest);
        for (int batches = plan.batches(); batches > 1; batches--) {
            List<Plan> steps = steps(pantry, plan.times(batches));
            if (steps != null && slots(list, steps) <= limit) return steps;
        }
        return one;
    }

    /** Pack slots the ingredients of both take, and one for the fuel. */
    private static int slots(List<Plan> list, List<Plan> more) {
        List<Plan> all = new ArrayList<>(list);
        all.addAll(more);
        int slots = all.stream().anyMatch(plan -> burnsFuel(plan.heat())) ? 1 : 0;
        for (Map.Entry<Item, Integer> need : KitchenBoard.needs(all).entrySet()) {
            int stack = Math.max(1, need.getKey().getDefaultMaxStackSize());
            slots += (need.getValue() + stack - 1) / stack;
        }
        return slots;
    }

    /** Which kind of station {@code plan} is cooked at, in the order he works them: the table, then the fastest stove. */
    public static int station(Plan plan) {
        return plan.heat() == null ? -1 : HEAT_PREFERENCE.indexOf(plan.heat());
    }

    /** Times the station runs for {@code plan}: several dishes cook at once. */
    public static int roundsOf(Plan plan) {
        int pots = pots(plan.heat(), plan.recipe());
        return (plan.batches() + pots - 1) / pots;
    }

    /**
     * What one batch of {@code result} teaches, in lessons (a roast is one):
     * staples half, stews and soups one and a half, rich dishes two, and side
     * jobs (charcoal, bowls, sugar, planks) a quarter. Harder cooking teaches more.
     */
    public static double lessons(Item result) {
        if (result == Items.BREAD || result == Items.BAKED_POTATO
                || result == Items.COOKIE || result == Items.DRIED_KELP) return 0.5;
        if (result == Items.MUSHROOM_STEW || result == Items.BEETROOT_SOUP
                || result == ModItems.CARROT_SOUP.get() || result == ModItems.PORK_STEW.get()) return 1.5;
        if (result == Items.CAKE || result == Items.PUMPKIN_PIE || result == Items.RABBIT_STEW
                || result == Items.GOLDEN_CARROT || result == Items.GOLDEN_APPLE) return 2.0;
        if (isSideJob(result)) return 0.25;
        return 1.0;
    }

    // =========================================================================
    // Why he has nothing to do
    // =========================================================================

    /**
     * Why nothing can be cooked, for the villager screen, asked only after {@link #hasWork}
     * said no: the ONE next thing that is missing (round 1 of
     * docs/features/food/2026-12-25-food-balance.plan.md). First a stove that cooks food,
     * then fuel, then ingredients; {@code playersOwn} are the ingredients in storage that are
     * a player's, which the cook leaves alone. A day of cooked food on the shelves: ALL_WELL,
     * whatever some dish lacks. Makings there and nothing in the way (a dish left for a
     * moment): NONE, the screen says "Nothing to do".
     */
    public static void whyIdle(KitchenStations kitchen, Pantry pantry, CookSettings settings, int level,
                               Set<Item> playersOwn) {
        KitchenBrain.Shelf shelf = shelf(kitchen, pantry, settings, level, Set.of());
        Pantry shelves = pantry.shelves();
        boolean stove = hasStove(kitchen);
        boolean makings = false;
        boolean noStove = false;
        boolean noFuel = false;
        Item missing = null;
        Item players = null;
        for (int i = 0; i < shelf.dishes().size(); i++) {
            Recipe recipe = CookActivity.recipes().get(i);
            if (!settings.allowsRecipe(recipe.result()) || shelf.dishes().get(i).missing() <= 0) continue;
            if (batchesOf(shelves, settings, recipe, false) >= 1) {
                makings = true;
                if (!recipe.needsFurnace()) continue;
                if (!stove) noStove = true;
                else if (heatFor(kitchen, shelves, settings, recipe) == null) noFuel = true;
                continue;
            }
            // Fish, rabbits, mushrooms and kelp come from no villager, and gold is an extra:
            // a dish that waits for those is no reason to call the kitchen empty.
            if (!villageGrows(recipe)) continue;
            for (Item item : missing(shelves, settings, recipe)) {
                if (players == null && playersOwn.contains(item)) players = item;
                if (missing == null) missing = item;
            }
        }
        boolean fed = shelf.days() >= 1;
        if (noStove) because(WorkReason.NO_COOK_STOVE, null);
        // Before the fuel: with a day of food ready he leaves the last logs, and that is no trouble.
        else if (fed) because(WorkReason.ALL_WELL, null);
        else if (noFuel) because(WorkReason.NEEDS_FUEL, null);
        else if (makings) return;
        else if (missing == null) because(WorkReason.ALL_WELL, null);
        else if (players != null) because(WorkReason.PLAYERS_FOOD, players);
        else because(WorkReason.NO_INGREDIENTS, missing);
    }

    private static void because(WorkReason reason, @Nullable Item item) {
        if (item == null) WorkTrouble.because(reason);
        else WorkTrouble.because(reason, item);
    }

    /** Ingredients no villager brings in: only a player has them. */
    private static final Set<Item> ONLY_PLAYERS_HAVE = Set.of(Items.COD, Items.SALMON, Items.RABBIT,
            Items.RED_MUSHROOM, Items.BROWN_MUSHROOM, Items.KELP);

    /** Whether the village can grow all of {@code recipe} itself, gold aside. */
    static boolean villageGrows(Recipe recipe) {
        for (Item item : recipe.inputsPerBatch().keySet()) {
            if (item == Items.GOLD_INGOT || ONLY_PLAYERS_HAVE.contains(item)) return false;
        }
        return true;
    }

    // =========================================================================
    // Side jobs: sugar, bowls, planks and charcoal
    // =========================================================================

    /** Whether {@code item} is one of the cook's side jobs: made for its own dishes, not eaten. */
    public static boolean isSideJob(Item item) {
        return item == Items.BOWL || item == Items.SUGAR || item == Items.CHARCOAL || is(item, ItemTags.PLANKS);
    }

    /**
     * {@code plan} after what has to be made for all its batches first: planks from logs, bowls
     * from planks, sugar from the cane the enchanters can spare. Null when that cannot be made.
     */
    @Nullable
    static List<Plan> steps(Pantry pantry, Plan plan) {
        List<Plan> steps = new ArrayList<>();
        int bowls = plan.recipe().inputsPerBatch().getOrDefault(Items.BOWL, 0) * plan.batches()
                - Math.max(0, pantry.count(Items.BOWL));
        if (bowls > 0) {
            List<Plan> wood = bowls(pantry, bowls);
            if (wood == null) return null;
            steps.addAll(wood);
        }
        int sugar = plan.recipe().inputsPerBatch().getOrDefault(Items.SUGAR, 0) * plan.batches()
                - Math.max(0, pantry.count(Items.SUGAR));
        if (sugar > 0) {
            if (sugar > pantry.spareCane()) return null;
            steps.add(new Plan(new Recipe(Items.SUGAR, 1, Map.of(Items.SUGAR_CANE, 1), false, 0), null, sugar));
        }
        steps.add(plan);
        return steps;
    }

    /** Bowls the pantry's planks would make, and its logs once cut into planks. */
    private static int bowlsFromPlanks(Pantry pantry) {
        int planks = pantry.count(ItemTags.PLANKS) + pantry.count(ItemTags.LOGS) * WoodCutting.PLANKS_PER_LOG;
        return planks / PLANKS_PER_BOWL_BATCH * BOWLS_PER_BATCH;
    }

    /**
     * The table jobs that make {@code bowls} bowls: logs cut into planks when there are too few,
     * then three planks of one wood at a time, and of mixed woods (as vanilla allows) at the end.
     * Null when there is not enough wood.
     */
    @Nullable
    private static List<Plan> bowls(Pantry pantry, int bowls) {
        int crafts = (bowls + BOWLS_PER_BATCH - 1) / BOWLS_PER_BATCH;
        int need = crafts * PLANKS_PER_BOWL_BATCH;
        List<Plan> steps = new ArrayList<>();
        Map<Item, Integer> planks = new LinkedHashMap<>();
        int total = 0;
        for (Map.Entry<Item, Integer> wood : pantry.all(ItemTags.PLANKS)) {
            planks.put(wood.getKey(), wood.getValue());
            total += wood.getValue();
        }
        for (Map.Entry<Item, Integer> log : pantry.all(ItemTags.LOGS)) {
            if (total >= need) break;
            int cut = Math.min(log.getValue(),
                    (need - total + WoodCutting.PLANKS_PER_LOG - 1) / WoodCutting.PLANKS_PER_LOG);
            Item plank = WoodCutting.planksFor(log.getKey());
            steps.add(new Plan(new Recipe(plank, WoodCutting.PLANKS_PER_LOG, Map.of(log.getKey(), 1), false, 0), null, cut));
            planks.merge(plank, cut * WoodCutting.PLANKS_PER_LOG, Integer::sum);
            total += cut * WoodCutting.PLANKS_PER_LOG;
        }
        if (total < need) return null;
        for (Map.Entry<Item, Integer> wood : planks.entrySet()) {
            int whole = Math.min(crafts, wood.getValue() / PLANKS_PER_BOWL_BATCH);
            if (whole <= 0) continue;
            steps.add(new Plan(new Recipe(Items.BOWL, BOWLS_PER_BATCH,
                    Map.of(wood.getKey(), PLANKS_PER_BOWL_BATCH), false, 0), null, whole));
            wood.setValue(wood.getValue() - whole * PLANKS_PER_BOWL_BATCH);
            crafts -= whole;
        }
        for (; crafts > 0; crafts--) {
            Map<Item, Integer> mixed = new LinkedHashMap<>();
            int left = PLANKS_PER_BOWL_BATCH;
            for (Map.Entry<Item, Integer> wood : planks.entrySet()) {
                int take = Math.min(left, wood.getValue());
                if (take <= 0) continue;
                mixed.put(wood.getKey(), take);
                wood.setValue(wood.getValue() - take);
                left -= take;
            }
            if (left > 0) return null;
            steps.add(new Plan(new Recipe(Items.BOWL, BOWLS_PER_BATCH,
                    java.util.Collections.unmodifiableMap(mixed), false, 0), null, 1));
        }
        return steps;
    }

    /**
     * A furnace visit turning the most plentiful logs into charcoal, or null: with "Burn wood"
     * on, little coal left, and logs to spare. A log burnt straight gives a fraction of the
     * heat it gives as charcoal.
     */
    @Nullable
    public static Plan charcoal(KitchenStations kitchen, Pantry pantry, CookSettings settings) {
        if (!settings.burnsWood() || kitchen.getHeatPos(HeatSource.FURNACE) == null) return null;
        if (pantry.count(Items.COAL) + pantry.count(Items.CHARCOAL) >= KitchenBrain.LOW_FUEL) return null;
        List<Map.Entry<Item, Integer>> logs = pantry.all(ItemTags.LOGS);
        if (logs.isEmpty()) return null;
        int batches = Math.min(CHARCOAL_BATCH, logs.get(0).getValue());
        // Those, and up to three more to burn under them.
        if (pantry.count(ItemTags.LOGS) < KitchenBrain.KEPT + batches + 3) return null;
        // Nutrition 0: charcoal is fuel, not a dish.
        Recipe recipe = new Recipe(Items.CHARCOAL, 1, Map.of(logs.get(0).getKey(), 1), true, 0);
        batches = Math.min(batches, (int) Math.floor(fuelSmelts(pantry, settings, recipe, batches)));
        return batches < 1 ? null : new Plan(recipe, HeatSource.FURNACE, batches);
    }
}
