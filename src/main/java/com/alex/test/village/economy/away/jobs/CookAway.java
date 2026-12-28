package com.alex.test.village.economy.away.jobs;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.KitchenStations;
import com.alex.test.village.economy.AwayClock;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.economy.away.AwayContext;
import com.alex.test.village.economy.away.AwayJob;
import com.alex.test.village.economy.away.AwayKitchen;
import com.alex.test.village.economy.away.AwayRun;
import com.alex.test.village.economy.away.AwayXp;
import com.alex.test.village.tokens.VillageFood;
import com.alex.test.village.villagers.cook.CookBalance;
import com.alex.test.village.villagers.cook.CookPlanner;
import com.alex.test.village.villagers.cook.CookPlanner.Pantry;
import com.alex.test.village.villagers.cook.CookPlanner.Plan;
import com.alex.test.village.villagers.cook.KitchenBoard;
import com.alex.test.village.villagers.cook.KitchenBrain;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.cook.behavior.CookActivity.Recipe;
import com.alex.test.village.villagers.cook.settings.CookSettings;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * A cook's away day (round 4 of the plan), in the village's kitchens, worked
 * as one ({@link AwayKitchen}), on the storage copies. The cooks take their turns
 * after the farmers, so today's harvest is in the pantry.
 *
 * <p>Live rules it copies, and where they live:
 * <ul>
 *   <li>What to cook: the same list for one trip as live ({@code CookPlanner.shoppingList}): the Stock
 *       tab's rows first, then {@code KitchenBrain}'s pick, with the planks, bowls and sugar for them.</li>
 *   <li>Time: the day's work hours at {@code AwayClock.AWAY_PACE}; a round {@code CookBalance.batchTicks}
 *       at the station's own speed ({@code CookPlanner.stationTicks}: table, smoker, furnace, campfire),
 *       with several dishes in one round ({@code CookPlanner.pots}); a trip to storage and back
 *       ({@code VillageKitchens.storageTrip}) per list. One cook at a time at each crafting table,
 *       smoker, furnace and campfire ({@link AwayKitchen}).</li>
 *   <li>Fuel: a piece only when the fire holds less than an item's heat ({@code ensureHeat}), the one
 *       {@code CookPlanner.bestFuel} picks; the heat left stays in the station ({@code keepWarmth}).</li>
 *   <li>Ingredients: the village's own and a player's fish, rabbits and mushrooms ({@code mayCook}), the pack first; gold above
 *       "Gold to leave" except for the Stock tab's rows; what the Stock tab holds is left for its rows.</li>
 *   <li>Yield: the staple's extra dish ({@code extraStapleChance}) or Baker's Hands, as an average.</li>
 *   <li>Banking: dishes into the pack, to storage with the next list or when the pack is full; the
 *       dishes it carried before the day first; all of them, and charcoal, at the end of the day.</li>
 *   <li>XP: each batch as live ({@link AwayXp#cookBatch}).</li>
 * </ul>
 * A snag (no fuel, no room, the table or the heat taken) skips that dish for the day; the cook
 * goes on with the next. Not done away: the fetching itself, the station's flames and sounds.
 */
public final class CookAway implements AwayJob {

    public static final CookAway INSTANCE = new CookAway();

    private static final Logger LOGGER = LogUtils.getLogger();

    /** The walk to storage with a full pack, on top of the trip for the next list. */
    static final double WALK_TICKS = 200.0;
    /** From one dish of the list to the next, at another station. */
    private static final double NEXT_DISH_TICKS = KitchenBrain.NEXT_DISH_TICKS;
    /** Pack slots left for its lunch and for what comes off the stove. */
    private static final int SLOTS_KEPT = 3;
    /** Toward the next extra dish (a staple's extra, Baker's Hands), per dish id. */
    static final String TAG_EXTRA = "CookAwayExtraCarry";
    /** Most lists a day: a guard, should one ever make nothing and miss the skip list. */
    private static final int MAX_TRIPS = 200;

    private CookAway() {}

    @Override
    @Nullable
    public String cannotWork(AwayContext ctx) {
        if (!CookSettings.of(ctx.npc()).works()) return "work off";
        if (ctx.kitchen().building() == null) return "no kitchen";
        if (!ctx.hasStorage()) return "no storage";
        return null;
    }

    @Override
    public void workDay(AwayContext ctx) {
        new Shift(ctx).run();
    }

    /** One cook's day. */
    private static final class Shift {
        private final AwayContext ctx;
        private final NpcEntity npc;
        private final InventoryManager pack;
        private final CookSettings settings;
        private final AwayKitchen kitchen;
        private final KitchenStations building;
        private final StockReserves reserves;
        private final double dayTicks;
        private double ticksLeft;
        private boolean outOfTime;
        private final CompoundTag extra;
        /** Dishes (and side jobs) that hit a snag today. */
        private final Set<Item> skip = new HashSet<>();
        private final Map<String, Integer> snags = new TreeMap<>();
        /** Whole items made and used today, for the net made / used. */
        private final Map<Item, Integer> made = new LinkedHashMap<>();
        private final Map<Item, Integer> used = new LinkedHashMap<>();
        private int batches;
        private int visits;
        private int deposits;

        Shift(AwayContext ctx) {
            this.ctx = ctx;
            this.npc = ctx.npc();
            this.pack = npc.getInventory();
            this.settings = CookSettings.of(npc);
            this.kitchen = ctx.kitchen();
            this.building = kitchen.building();
            this.reserves = StockReserves.get(ctx.level.getServer());
            this.dayTicks = ctx.day.workTicks() * AwayClock.AWAY_PACE;
            this.ticksLeft = dayTicks;
            this.extra = npc.getBrainData().getCompound(TAG_EXTRA).copy();
        }

        void run() {
            // The dishes it carried from before go to storage first, those of a player's order among them.
            bankFromBefore();
            for (int guard = 0; guard < MAX_TRIPS && !outOfTime; guard++) {
                if (!trip()) break;
            }
            bank(false);
            finish();
        }

        // ---------------------------------------------------------------------
        // Choosing
        // ---------------------------------------------------------------------

        /** One shopping list, fetched and cooked; false when nothing is left to cook today. */
        private boolean trip() {
            bank(false);
            Pantry pantry = pantry();
            List<Plan> list = CookPlanner.shoppingList(building, pantry, settings, level(), skip, new CookPlanner.Bag(
                    CookBalance.carryItems(level()), InventoryManager.SIZE - SLOTS_KEPT, ticksLeft));
            if (list.isEmpty()) return false;
            if (ticksLeft < pantry.trip()) {
                outOfTime = true;
                return false;
            }
            ticksLeft -= pantry.trip();
            for (Plan plan : list) {
                if (outOfTime) break;
                // A side job that failed takes its dishes with it: they come up short themselves.
                if (cook(plan, pantry) == 0 && !outOfTime) skip.addAll(KitchenBoard.dishesOf(list, plan));
                // What the Stock tab held for the order is spent: the shelves have the rest again.
                if (plan.order() != null) pantry = pantry();
                ticksLeft = Math.max(0.0, ticksLeft - NEXT_DISH_TICKS);
            }
            return true;
        }

        // ---------------------------------------------------------------------
        // Cooking
        // ---------------------------------------------------------------------

        /** One station visit of {@code plan}: the batches cooked. */
        private int cook(Plan plan, Pantry pantry) {
            Recipe recipe = plan.recipe();
            boolean onTable = !recipe.needsFurnace();
            HeatSource heat = onTable || plan.heat() == null ? plan.heat() : heatWithTime(recipe, plan.heat(), pantry);
            if (!onTable && heat == null) {
                snag("no station");
                return 0;
            }
            if (onTable && building.getCraftingTablePos() == null) {
                snag("no table");
                return 0;
            }
            boolean burns = CookPlanner.burnsFuel(heat);
            int batchTicks = CookBalance.batchTicks(level(), CookPlanner.stationTicks(heat));
            double credit = burns ? kitchen.takeWarmth(heat) : 0.0;
            StockReserves.Want order = plan.order();
            boolean forOrder = order != null;
            UUID row = forOrder && order.once() ? order.row() : null;
            int orderLeft = row != null ? order.units() : 0;
            boolean forPlayer = row != null && forPlayer(row);
            int pots = CookPlanner.pots(heat, recipe);
            int potsFree = 0;
            int done = 0;
            while (done < plan.batches()) {
                String shortOf = shortOf(recipe, forOrder, pantry);
                if (shortOf != null) {
                    if (done == 0) snag(shortOf);
                    break;
                }
                boolean extraDish = extraDue(recipe);
                int amount = recipe.outputPerBatch() + (extraDish ? 1 : 0);
                ItemStack out = VillageFood.chef(new ItemStack(recipe.result(), amount), ctx.mgr);
                if (out.isEmpty() || (pack.capacityFor(out) < amount && !ctx.storageTakes(out))) {
                    if (done == 0) snag("no room");
                    break;
                }
                // Several dishes cook at once: only the first of a round takes time.
                double time = potsFree > 0 ? 0.0 : batchTicks;
                if (ticksLeft < time) {
                    outOfTime = true;
                    break;
                }
                if (onTable && kitchen.tableTicksLeft() < time) {
                    if (done == 0) snag("table busy");
                    break;
                }
                if (!onTable && kitchen.heatTicksLeft(heat) < time) {
                    if (done == 0) snag(heat.name().toLowerCase(Locale.ROOT) + " busy");
                    break;
                }
                if (burns && credit < 1.0) {
                    Pantry free = forOrder ? pantry : pantry.shelves();
                    Item fuel = CookPlanner.bestFuel(free, settings, CookPlanner.coalScarce(pantry), free.kept());
                    if (fuel == null || !takeAll(Map.of(fuel, 1), pantry)) {
                        if (done == 0) snag("no fuel");
                        break;
                    }
                    credit += CookPlanner.smeltsPerFuel(fuel);
                }
                if (!takeAll(recipe.inputsPerBatch(), pantry)) {
                    if (done == 0) snag("ingredients held back");
                    break;
                }
                ticksLeft -= time;
                if (onTable) kitchen.useTable(time);
                else kitchen.useHeat(heat, time);
                potsFree = potsFree > 0 ? potsFree - 1 : pots - 1;
                if (burns) credit -= 1.0;
                useExtra(recipe, extraDish);
                give(out, pantry);
                done++;
                batches++;
                kitchen.cooked(recipe.result(), amount);
                AwayXp.cookBatch(ctx, recipe.result());
                if (row != null) {
                    // Past the order's units, the rest is the village's (StockReserves.onMade).
                    int forRow = Math.min(amount, orderLeft);
                    orderLeft -= forRow;
                    kitchen.onOrderMade(row, recipe.result(), npc.getNpcId(), forRow);
                    if (forPlayer) ctx.holdForPlayer(recipe.result(), forRow);
                }
                if (!goOn(plan, orderLeft)) break;
            }
            if (burns) kitchen.keepWarmth(heat, credit);
            if (done > 0) visits++;
            return done;
        }

        /** {@code planned}, or another kind that can cook it when the others used up that one's day. */
        private HeatSource heatWithTime(Recipe recipe, HeatSource planned, Pantry pantry) {
            for (HeatSource heat : CookPlanner.heatsInstead(building, recipe, planned)) {
                double batch = CookBalance.batchTicks(level(), CookPlanner.stationTicks(heat));
                if (kitchen.heatTicksLeft(heat) < batch) continue;
                // Another kind only when a dish comes of it: time for one, and something to burn.
                if (heat == planned || ticksLeft >= batch && wouldBurn(heat, pantry.shelves())) return heat;
            }
            return planned;
        }

        private boolean wouldBurn(HeatSource heat, Pantry shelves) {
            return !CookPlanner.burnsFuel(heat) || kitchen.isWarm(heat)
                    || CookPlanner.bestFuel(shelves, settings, false, shelves.kept()) != null;
        }

        /** Why one more batch cannot start ("short of sugar"), or null. Gold above the reserve, cane above the enchanters' share. */
        @Nullable
        private String shortOf(Recipe recipe, boolean forOrder, Pantry pantry) {
            Pantry free = forOrder ? pantry : pantry.shelves();
            for (Map.Entry<Item, Integer> input : recipe.inputsPerBatch().entrySet()) {
                Item item = input.getKey();
                int have = item == Items.SUGAR_CANE && recipe.result() == Items.SUGAR ? free.spareCane() : free.count(item);
                if (item == Items.GOLD_INGOT && !forOrder) have -= settings.goldReserve();
                if (have < input.getValue()) return "short of " + BuiltInRegistries.ITEM.getKey(item).getPath();
            }
            return null;
        }

        /** Whether the order still wants another batch; the village's own dishes were counted on the list. */
        private boolean goOn(Plan plan, int orderLeft) {
            if (plan.order() == null) return true;
            if (plan.order().once()) return orderLeft > 0;
            reserves.forgetCounts();
            return reserves.shortfall(ctx.mgr, ctx.level, plan.recipe().result()) > 0;
        }

        private boolean forPlayer(UUID row) {
            for (StockReserves.Row candidate : reserves.rows(ctx.mgr.getVillageId())) {
                if (candidate.id.equals(row)) return candidate.forPlayer();
            }
            return false;
        }

        // ---------------------------------------------------------------------
        // The extra dish (no dice)
        // ---------------------------------------------------------------------

        /** Chance of one extra dish a batch: the staple's, else Baker's Hands (not a cake), as tickProcessing. */
        private double extraChance(Recipe recipe) {
            int level = level();
            if (CookActivity.isBonusStaple(recipe)) return CookBalance.extraStapleChance(level);
            if (level >= CookBalance.BAKERS_HANDS_LEVEL && VillageFood.isDish(recipe.result())
                    && recipe.result() != Items.CAKE) return CookBalance.BAKERS_HANDS_CHANCE;
            return 0.0;
        }

        private boolean extraDue(Recipe recipe) {
            double chance = extraChance(recipe);
            return chance > 0.0 && extra.getDouble(key(recipe.result())) + chance >= 1.0 - 1e-9;
        }

        private void useExtra(Recipe recipe, boolean gotOne) {
            double chance = extraChance(recipe);
            if (chance <= 0.0) return;
            String key = key(recipe.result());
            extra.putDouble(key, extra.getDouble(key) + chance - (gotOne ? 1.0 : 0.0));
        }

        // ---------------------------------------------------------------------
        // The pantry and the items
        // ---------------------------------------------------------------------

        /**
         * Storage plus what the cook carries, as {@code CookActivity.pantry}: the
         * heat left in the stations, the Stock tab's rows (less what was cooked
         * for them while away) and what they hold back (the player's dishes too).
         */
        private Pantry pantry() {
            reserves.forgetCounts();
            List<StockReserves.Want> wants = new ArrayList<>();
            for (StockReserves.Want want : reserves.wants(ctx.mgr, ctx.level, Profession.COOK, npc.getNpcId())) {
                if (!want.once() || want.row() == null) {
                    wants.add(want);
                    continue;
                }
                int units = want.units() - kitchen.madeFor(want.row());
                if (units > 0) wants.add(new StockReserves.Want(want.row(), want.item(), units, true));
            }
            Map<Item, Integer> held = new HashMap<>(reserves.heldFor(ctx.mgr, ctx.level, Profession.COOK));
            // Orders cooked while away have spent their materials.
            kitchen.madeByDish().forEach((dish, units) -> StockReserves.materialsFor(dish, units)
                    .forEach((material, n) -> held.merge(material, -n, Integer::sum)));
            held.replaceAll((item, n) -> Math.max(0, n));
            for (Recipe recipe : CookActivity.recipes()) {
                Item dish = recipe.result();
                int locked = reserves.lockedAmount(ctx.mgr.getVillageId(), dish) + ctx.heldForPlayer(dish);
                if (locked > 0) held.merge(dish, locked, Integer::sum);
            }
            Pantry pantry = new Pantry(ctx.materialCounts()).forVillage(ctx.mgr)
                    .withWarmth(kitchen.warmth())
                    .withTrip(kitchen.building() == null ? WALK_TICKS : kitchen.building().storageTrip(ctx.mgr))
                    .withOrders(wants, held);
            for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (!stack.isEmpty() && pack.mayCook(stack)) pantry.add(stack.getItem(), stack.getCount());
            }
            return pantry;
        }

        /**
         * Takes every {@code wanted} item, the pack first, then storage (the village's own only),
         * or nothing: what was taken goes back when one runs short.
         */
        private boolean takeAll(Map<Item, Integer> wanted, Pantry pantry) {
            List<ItemStack> fromPack = new ArrayList<>();
            List<ItemStack> fromStorage = new ArrayList<>();
            for (Map.Entry<Item, Integer> entry : wanted.entrySet()) {
                Item item = entry.getKey();
                int need = entry.getValue();
                int got = takeFromPack(item, need, fromPack);
                if (got < need) {
                    for (ItemStack stack : ctx.takeMaterial(item, need - got, Profession.COOK)) {
                        got += stack.getCount();
                        fromStorage.add(stack);
                    }
                }
                if (got < need) {
                    for (ItemStack stack : fromPack) {
                        if (!pack.addItem(stack)) ctx.store(stack);
                    }
                    for (ItemStack stack : fromStorage) ctx.store(stack);
                    return false;
                }
            }
            for (Map.Entry<Item, Integer> entry : wanted.entrySet()) {
                pantry.add(entry.getKey(), -entry.getValue());
                used.merge(entry.getKey(), entry.getValue(), Integer::sum);
                // The empty containers go back to storage, like the live cook's (a cake's Milk Buckets give Buckets).
                ItemStack left = new ItemStack(entry.getKey()).getCraftingRemainingItem();
                if (left.isEmpty()) continue;
                ItemStack back = com.alex.test.village.tokens.VillageItemOwnership.produce(
                        left.copyWithCount(left.getCount() * entry.getValue()), ctx.mgr);
                if (back.isEmpty()) continue;
                int stored = ctx.store(back.copy());
                if (stored < back.getCount()) pack.addItem(back.copyWithCount(back.getCount() - stored));
            }
            return true;
        }

        private int takeFromPack(Item item, int amount, List<ItemStack> taken) {
            int got = 0;
            for (int slot = 0; slot < InventoryManager.SIZE && got < amount; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (stack.isEmpty() || !stack.is(item) || !pack.mayCook(stack)) continue;
                int take = Math.min(amount - got, stack.getCount());
                taken.add(stack.copyWithCount(take));
                pack.reduceSlot(slot, take);
                got += take;
            }
            return got;
        }

        /** What a batch made: into the pack, a deposit walk when it is full, else straight to storage. */
        private void give(ItemStack out, Pantry pantry) {
            int count = out.getCount();
            pantry.add(out.getItem(), count);
            made.merge(out.getItem(), count, Integer::sum);
            if (pack.addItem(out)) return;
            if (bankable(out) && bank(true) > 0 && pack.addItem(out)) return;
            int stored = ctx.store(out);
            if (stored < count) {
                LOGGER.warn("[AwayCook] {} {} cooked with no room anywhere, lost", count - stored,
                        BuiltInRegistries.ITEM.getKey(out.getItem()));
            }
        }

        /** {@link #bank} of what was in the pack before the day; dishes on their way to a player are held for them. */
        private void bankFromBefore() {
            Map<Item, Integer> before = new LinkedHashMap<>();
            for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (CookActivity.isDish(stack)) before.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
            bank(false);
            for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (CookActivity.isDish(stack)) before.merge(stack.getItem(), -stack.getCount(), Integer::sum);
            }
            before.forEach((dish, stored) -> {
                if (stored <= 0) return;
                ctx.holdForPlayer(dish, kitchen.carriedStored(dish, stored,
                        reserves.onTheWayToPlayer(ctx.mgr.getVillageId(), dish)));
            });
        }

        /** Dishes and charcoal from the pack to storage; with {@code walk}, a deposit walk. How many went. */
        private int bank(boolean walk) {
            int moved = 0;
            for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (stack.isEmpty() || !bankable(stack)) continue;
                int in = ctx.store(stack.copy());
                if (in <= 0) continue;
                pack.reduceSlot(slot, in);
                moved += in;
            }
            if (walk && moved > 0) {
                ticksLeft = Math.max(0.0, ticksLeft - WALK_TICKS);
                deposits++;
            }
            return moved;
        }

        private static boolean bankable(ItemStack stack) {
            return CookActivity.isDish(stack) || stack.is(Items.CHARCOAL);
        }

        // ---------------------------------------------------------------------
        // The day's books
        // ---------------------------------------------------------------------

        private int level() {
            return ctx.model().brain().cookSkillLevel();
        }

        private void snag(String reason) {
            snags.merge(reason, 1, Integer::sum);
            kitchen.snag(reason);
        }

        private void finish() {
            extra.getAllKeys().removeIf(key -> extra.getDouble(key) < 1e-6);
            npc.getBrainData().put(TAG_EXTRA, extra);
            Set<Item> items = new HashSet<>(made.keySet());
            items.addAll(used.keySet());
            for (Item item : items) {
                int net = made.getOrDefault(item, 0) - used.getOrDefault(item, 0);
                if (net > 0) ctx.made(item, net);
                else ctx.used(item, -net);
            }
            LOGGER.info("[AwayCook] {} day {}: {} batch(es) in {} visit(s), {} deposit walk(s), {} tick(s) left of {};"
                            + " made {}; used {}; snags {}",
                    npc.getNpcId().toString().substring(0, 8), ctx.day.index() + 1, batches, visits, deposits,
                    Math.round(ticksLeft), Math.round(dayTicks), AwayRun.counts(made), AwayRun.counts(used),
                    snags.isEmpty() ? "none" : snags);
        }

        private static String key(Item item) {
            return BuiltInRegistries.ITEM.getKey(item).toString();
        }
    }
}
