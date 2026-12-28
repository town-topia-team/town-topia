package com.alex.test.village.villagers.cook.behavior;

import com.alex.test.ModItems;
import com.alex.test.village.NavGraph;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.ClaimsRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingBubble;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.EveningSchedule;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.KitchenBuilding;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.cook.CookBalance;
import com.alex.test.village.villagers.cook.CookMoves;
import com.alex.test.village.villagers.cook.CookPlanner;
import com.alex.test.village.villagers.cook.CookPlanner.Pantry;
import com.alex.test.village.villagers.cook.CookPlanner.Plan;
import com.alex.test.village.villagers.cook.KitchenBoard;
import com.alex.test.village.villagers.cook.KitchenBrain;
import com.alex.test.village.villagers.cook.KitchenQueue;
import com.alex.test.village.villagers.cook.LastStep;
import com.alex.test.village.villagers.cook.VillageKitchens;
import com.alex.test.village.villagers.cook.settings.CookSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The Cook's working day: turn the village's raw food into meals.
 *
 * <p>Every dish the cook can make is one row in {@link #RECIPES}. What to make next is
 * {@link CookPlanner}'s call: a list of dishes for one trip to storage, kept on the
 * {@link KitchenBoard} so a meal or a talk in between does not lose it. He fetches everything
 * for it, cooks it from the top down, and takes the dishes to storage when he goes for the next
 * list. Two kinds of station exist: the crafting table, and heat (smoker, furnace or campfire);
 * a recipe declares which one it needs via {@link Recipe#needsFurnace()}. Each station is worked
 * by one cook at a time, and an oven or a campfire cooks several dishes at once.
 */
public final class CookActivity extends WorkActivity {

    /** Wheat per loaf, as the vanilla recipe. */
    public static final int WHEAT_PER_BREAD = 3;

    /** Cook-made stews stack this high, where vanilla's stack to one. */
    private static final int STEW_STACK = 16;

    /**
     * One recipe batch. {@code needsFurnace} means "needs heat": a smoker,
     * furnace or campfire, whichever {@link CookPlanner#pickHeat} allows.
     */
    public record Recipe(Item result, int outputPerBatch,
                           Map<Item, Integer> inputsPerBatch, boolean needsFurnace,
                           int nutrition) {
    }

    private static Map<Item, Integer> ingredients(Object... pairs) {
        Map<Item, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Item) pairs[i], (Integer) pairs[i + 1]);
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    /**
     * The recipe table, best first.
     *
     * <p>Three tiers, in the order a cook should reach for them: rich dishes,
     * then roast meat, fish and stews, then plain staples. The old table put
     * bread above steak, so a village with a butcher ate loaves while the beef
     * sat in the chest. Within the top tier the gold-free dishes come first, so
     * gold is only ever touched when nothing else will do.
     *
     * <p>Each row carries the nutrition its output should have, which is
     * applied to the stack as a food component when it is made. That is what
     * makes cooking worth doing over eating the ingredients raw — and it is the
     * only way a cake is edible at all, since vanilla cake has no food data and
     * is eaten a slice at a time off a placed block. A stew's bowl comes back
     * through {@code brain.MealLeftovers}, not through the food itself.
     */
    private static final List<Recipe> RECIPES = List.of(
            // --- rich: worth a detour, and the reason to build an economy ---
            // Vanilla cake: 3 wheat + 2 sugar + 1 egg + 3 milk buckets, which come
            // back empty (consumeInputs).
            new Recipe(Items.CAKE, 1,
                    ingredients(Items.WHEAT, 3, Items.SUGAR, 2,
                            Items.EGG, 1, Items.MILK_BUCKET, 3), false, 13),
            // Vanilla rabbit stew wants cooked rabbit and a baked potato. Those
            // are the cook's own dishes, which it banks rather than keeps, so
            // here the pot goes on the heat with the raw ones instead.
            new Recipe(Items.RABBIT_STEW, 1,
                    ingredients(Items.RABBIT, 1, Items.CARROT, 1, Items.POTATO, 1,
                            Items.BROWN_MUSHROOM, 1, Items.BOWL, 1), true, 13),
            // Vanilla pumpkin pie: 1 pumpkin + 1 sugar + 1 egg.
            new Recipe(Items.PUMPKIN_PIE, 1,
                    ingredients(Items.PUMPKIN, 1, Items.SUGAR, 1, Items.EGG, 1), false, 12),
            // Vanilla: 1 carrot + 8 gold nuggets. Nuggets aren't a resource
            // this economy mines or stores (the miner/blacksmith chain produces
            // ingots), so 1 gold ingot stands in for the 8-nugget cost.
            new Recipe(Items.GOLDEN_CARROT, 1,
                    ingredients(Items.CARROT, 1, Items.GOLD_INGOT, 1), false, 12),
            new Recipe(Items.GOLDEN_APPLE, 1,
                    ingredients(Items.APPLE, 1, Items.GOLD_INGOT, 8), false, 13),
            // --- roast, fish and stews: what a working village lives on -----
            new Recipe(Items.COOKED_BEEF, 1, ingredients(Items.BEEF, 1), true, 10),
            new Recipe(Items.COOKED_PORKCHOP, 1, ingredients(Items.PORKCHOP, 1), true, 10),
            new Recipe(Items.COOKED_CHICKEN, 1, ingredients(Items.CHICKEN, 1), true, 9),
            new Recipe(Items.COOKED_MUTTON, 1, ingredients(Items.MUTTON, 1), true, 9),
            new Recipe(Items.COOKED_RABBIT, 1, ingredients(Items.RABBIT, 1), true, 9),
            // Vanilla: one of each mushroom + a bowl; 6 beetroot + a bowl.
            new Recipe(Items.MUSHROOM_STEW, 1,
                    ingredients(Items.RED_MUSHROOM, 1, Items.BROWN_MUSHROOM, 1,
                            Items.BOWL, 1), false, 9),
            new Recipe(Items.BEETROOT_SOUP, 1,
                    ingredients(Items.BEETROOT, 6, Items.BOWL, 1), false, 9),
            // Our own dishes (ModItems): what a village does with a heap of carrots. The pork comes
            // first of the stew's inputs: that is what lies in the pan.
            new Recipe(ModItems.PORK_STEW.get(), 2,
                    ingredients(Items.PORKCHOP, 1, Items.CARROT, 3, Items.BOWL, 2), true, 9),
            new Recipe(ModItems.GLAZED_CARROTS.get(), 1,
                    ingredients(Items.CARROT, 3, Items.SUGAR, 1), true, 9),
            new Recipe(ModItems.CARROT_SOUP.get(), 1,
                    ingredients(Items.CARROT, 3, Items.BOWL, 1), false, 9),
            new Recipe(Items.COOKED_SALMON, 1, ingredients(Items.SALMON, 1), true, 8),
            new Recipe(Items.COOKED_COD, 1, ingredients(Items.COD, 1), true, 7),
            // --- staples: always available, always last --------------------
            // A cook gets two loaves out of the wheat a villager makes one of (BakeBreadActivity).
            new Recipe(Items.BREAD, 2, ingredients(Items.WHEAT, WHEAT_PER_BREAD), false, 7),
            // Vanilla baked potato: 1 potato, smelted.
            new Recipe(Items.BAKED_POTATO, 1, ingredients(Items.POTATO, 1), true, 7),
            // Vanilla cookie: 2 wheat + 1 cocoa bean -> 8 cookies.
            new Recipe(Items.COOKIE, 8,
                    ingredients(Items.WHEAT, 2, Items.COCOA_BEANS, 1), false, 4),
            new Recipe(Items.DRIED_KELP, 1, ingredients(Items.KELP, 1), true, 2));

    /** Ordered cooking rules shared by live work and offline reconciliation. */
    public static List<Recipe> recipes() {
        return RECIPES;
    }

    /**
     * Every item that is an ingredient of something the cook can make.
     *
     * <p>Exposed so the deposit rules can let a cook hold onto what it just
     * fetched. Without it the cook walks to the chest, takes one wheat, and the
     * next decision sees a depositable item and walks it straight back --
     * forever. That is the same trap the rancher hit with breeding wheat and
     * the lumberjack with its axe.
     */
    public static final Set<Item> INGREDIENTS = RECIPES.stream()
            .flatMap(recipe -> recipe.inputsPerBatch().keySet().stream())
            .collect(Collectors.toUnmodifiableSet());

    /** Every dish the cook makes: what it banks as its product. */
    private static final Set<Item> DISHES = RECIPES.stream()
            .map(Recipe::result)
            .collect(Collectors.toUnmodifiableSet());

    public static boolean isDish(ItemStack stack) {
        return DISHES.contains(stack.getItem());
    }

    @Nullable private Recipe recipe;
    /** The heat {@link #recipe} cooks on; null at the crafting table. */
    @Nullable private HeatSource heat;
    /** Batches of it on the list. */
    private int plannedBatches;
    /** The storage room's Stock tab row {@link #recipe} is cooked for, or null. */
    @Nullable private StockReserves.Want order;
    /**
     * Items the fire in front of the cook can still smelt. A piece of fuel goes
     * in only when this is too little for the next round, and whatever is left
     * stays in the station for the next visit.
     */
    private double fuelCredit;
    @Nullable private MoveActivity move;
    private final LastStep lastStep = new LastStep();
    @Nullable private Activity sub;
    private boolean finishAfterSub;
    private int workTimer;
    /** Batches of the dish still to make at this station, and how many of them cook right now. */
    private int itemsToProcess;
    private int round;
    @Nullable private BlockPos station;
    /** Where to stand and face for {@link #station}; holds the claim on it. */
    @Nullable private CraftingStation workStation;
    @Nullable private BlockPos stand;
    /** Walked up; taking the last step onto {@link #stand} before starting. */
    private boolean settling;
    /** Set while another villager is at the station and this one is waiting. */
    private boolean waiting;
    /** While waiting: game time of the next look for something to make meanwhile. */
    private long nextLook;
    private static final int LOOK_TICKS = 20;
    /** Crafting tables in the village's kitchens when he last looked. */
    private int tables;
    private boolean furnaceLit;
    private boolean workedThisSession;
    /** A mid-shift deposit ran and no batch has finished since. */
    private boolean depositedSinceLastBatch;
    /** What {@link #sub} fetches, and whether it is for the fire. */
    @Nullable private Item fetching;
    private boolean fetchesFuel;
    /** Ingredients that ran out under his hands once since the last batch, and fuel he could not get at. */
    private final Set<Item> gone = new HashSet<>();
    private final Set<Item> noFuel = new HashSet<>();
    /** Pack slots his own lunch takes. */
    private static final int LUNCH_SLOTS = com.alex.test.village.villagers.supplies.LunchPacker.SURE_KINDS;

    // The cook's moves (docs/features/cook/2026-12-21-cook-animations-redo.plan.md):
    // only the looks. A batch takes exactly as long as before; CookMoves lays its
    // moves inside it and tickProcessing starts each one on its tick.

    /** The batch under way's moves, in time order. May be read-only: walked by index, never changed. */
    private List<CookMoves.Piece> pieces = List.of();
    /** The next of {@link #pieces} to start. */
    private int nextPiece;
    /** Ticks the batch under way lasts, so its ticks can be counted from its start. */
    private int batchTicks;
    /** Batch tick the furnace block lights on (the fuel goes in during cook_fuel_in); -1 for none. */
    private int lightTick = -1;
    /** Campfire: batch tick the food in the pan turns from raw to cooked, while it is in the air; -1 for none. */
    private int cookedTick = -1;
    /** The loop playing as the batch under way ends, which the next batch goes on with; null for none. */
    @Nullable private CookMoves.Running running;
    /** Rounds this visit to the station set out to make: a stew is chopped in its first half, stirred in its second. */
    private int expectedRounds;
    /** Rounds done so far. */
    private int roundsDone;
    /** The fuel the batch under way burned, shown while it goes in; null when none was. */
    @Nullable private Item burnedFuel;
    /** The batch under way ends with the dish held up (the last of a showpiece, when there is time for it). */
    private boolean presenting;
    /** The last batch came out one extra: the next one opens with the chef's kiss, unless he leaves the station first. */
    private boolean kissNext;
    /** Game time his shrug is over by, seen through or not. */
    private long shrugUntil;
    private static final int SHRUG_TICKS = 40;
    /** cook_heat_stand is playing while this cook waits for a busy station. */
    private boolean waitClip;
    /** The top of the cook's hat above the floor, in blocks: the bubble over its station floats above it. */
    private static final float HAT_TOP = 2.55f;
    /** A waiting cook turns to the station only when it is this close, as it looks over at it ({@link CraftingStation}). */
    private static final double WAIT_FACE_DIST_SQ = 12.0 * 12.0;

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        KitchenBoard.touch(ctx.npc().getNpcId(), ctx.level().getGameTime());
        if (tables > 0) {
            KitchenQueue.worked(ctx.mgr().getVillageId(), ctx.level().getGameTime(), tables, waiting && heat == null);
        }
        // A shrug holds the legs too, so he stands it out (it ends itself): walking off he glided.
        if (ctx.level().getGameTime() < shrugUntil && ctx.npc().getAnimation() == VillagerAnimationState.SHRUG) {
            return Status.RUNNING;
        }

        if (!CookSettings.of(ctx.npc()).works() && workTimer <= 0 && sub == null) {
            if (!list(ctx).isEmpty()) dropList(ctx, "switched off");
            return depositOrFinish(ctx);
        }

        if (sub != null) {
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            boolean wasDeposit = sub instanceof DepositActivity;
            sub.stop(ctx);
            sub = null;
            // The trip moved things in or out of storage.
            STORAGE_COUNTS.remove(ctx.mgr());
            if (finishAfterSub) return Status.DONE;
            if (status == Status.FAILED) {
                // The same trip again next tick would fail the same way: a cook with a full pack
                // walked to the chest, found nowhere to put the fetch, and repeated that for ever.
                if (wasDeposit) {
                    diary(ctx, "COOK deposit failed, ending shift");
                    return workedThisSession ? Status.DONE : Status.FAILED;
                }
                fetchFailed(ctx);
            }
            fetching = null;
            fetchesFuel = false;
            return Status.RUNNING;
        }

        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) {
                boolean walkOver = stand != null && ctx.model().hasRecentMoveSuccess(stand);
                if (lastStep.askAgain(walkOver, walkOver && nobodyOn(ctx, stand))) {
                    move = new MoveActivity(stand, VillagerModel.WALK_SPEED, true);
                }
                return Status.RUNNING;
            }
            move.stop(ctx);
            move = null;
            if (status == Status.FAILED) {
                HeatSource source = heat;
                abandonRecipe(ctx);
                leaveStation(ctx, source, "could not reach station " + station);
                return Status.RUNNING;
            }
            settling = true;
            return Status.RUNNING;
        }

        if (waiting) {
            // The kitchens read afresh: one may have gone up or come down.
            VillageKitchens kitchens = findKitchen(ctx);
            if (kitchens == null) {
                abandonRecipe(ctx);
                return depositOrFinish(ctx);
            }
            return startWalkToStation(ctx, kitchens);
        }

        if (settling) {
            if (workStation == null || stand == null || workStation.settle(ctx, stand)) {
                settling = false;
                beginProcessing(ctx);
            }
            return Status.RUNNING;
        }

        if (workTimer > 0) return tickProcessing(ctx);

        return chooseNext(ctx);
    }

    @Override
    public void doStop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        // Clears the prop too.
        abandonRecipe(ctx);
        extinguishFurnace(ctx);
        // A shrug (gave up waiting, out of fuel) ends itself: the shift often
        // ends on the same tick, and IDLE here would cut it off unseen.
        if (ctx.npc().getAnimation() != VillagerAnimationState.SHRUG) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() {
        return move != null;
    }

    public boolean isProcessingBatch() {
        return workTimer > 0;
    }

    /** The batch in hand is finished before it turns to the player. */
    @Override
    public boolean carriesOnWithScreenOpen() {
        return isProcessingBatch();
    }

    @Override
    public boolean allowsRoutineInterruption() {
        return workTimer <= 0;
    }

    // =========================================================================
    // Selection: one shopping trip at a time
    // =========================================================================

    /**
     * The next step of the list on the slate ({@link KitchenBoard}): everything for it is fetched
     * in one trip, then it is cooked from the top down. With no list left: what he made goes to
     * storage, and a new list is written there.
     */
    private Status chooseNext(Context ctx) {
        VillageKitchens kitchen = findKitchen(ctx);
        if (kitchen == null) return depositOrFinish(ctx);
        tables = kitchen.getCraftingTablePositions().size();
        CookSettings settings = CookSettings.of(ctx.npc());
        List<Plan> list = list(ctx);
        if (list.isEmpty()) {
            // Nothing more for the station he stood at: the next cook may have it.
            releaseStation(ctx);
            if ((madeInHand(ctx) > 0 || !hasFreeSlot(ctx)) && mayBank(ctx)) return bank(ctx);
            list = CookPlanner.shoppingList(kitchen, pantry(ctx), settings, ctx.brain().cookSkillLevel(),
                    leftForNow(ctx), bag(ctx));
            if (list.isEmpty()) return depositOrFinish(ctx);
            startList(ctx, list);
        }
        Status trip = gather(ctx, kitchen, settings, list);
        if (trip != null) {
            releaseStation(ctx);
            return trip;
        }
        return startCooking(ctx, kitchen, list.get(0));
    }

    /**
     * Fetches the next thing the list still lacks: ingredients first, then fuel for all of it.
     * One item at a time, going from chest to chest without walking back in between. Null when
     * everything is in hand.
     */
    @Nullable
    private Status gather(Context ctx, VillageKitchens kitchen, CookSettings settings, List<Plan> list) {
        for (Map.Entry<Item, Integer> need : KitchenBoard.needs(list).entrySet()) {
            Item item = need.getKey();
            int missing = need.getValue() - countItem(ctx, item);
            if (missing <= 0) continue;
            if (storageWithItem(ctx, item) == null) {
                // Somebody was quicker. Once: a new list from what there is. Twice: another dish.
                if (gone.add(item)) dropList(ctx, "no more " + itemName(item));
                else leave(ctx, KitchenBoard.dishesWith(list, item), "no " + itemName(item));
                return Status.RUNNING;
            }
            return fetch(ctx, ingredientSample(ctx, item), missing);
        }
        double lacking = 0;
        for (HeatSource source : HeatSource.values()) {
            if (!CookPlanner.burnsFuel(source)) continue;
            int batches = 0;
            Recipe any = null;
            for (Plan plan : list) {
                if (plan.heat() != source) continue;
                batches += plan.batches();
                any = plan.recipe();
            }
            // Counting the heat the station kept from last time.
            if (any != null) lacking += Math.max(0, batches - warmthAt(ctx, stationFor(ctx, kitchen, any, source, null)));
        }
        lacking -= CookPlanner.fuelSmelts(spareInHand(ctx, list), settings, list.get(0).recipe(), 0);
        if (lacking <= 0.001) return null;
        Pantry all = pantry(ctx);
        Pantry storage = new Pantry(storageCounts(ctx)).withOrders(List.of(), held(ctx)).shelves();
        noFuel.forEach(item -> storage.add(item, -storage.count(item)));
        // An order is the player's: it may take the last logs.
        boolean ordered = list.stream().anyMatch(plan -> plan.order() != null && CookPlanner.burnsFuel(plan.heat()));
        int logsKept = ordered ? 0 : all.shelves().kept();
        Item fuel = CookPlanner.bestFuel(storage, settings, CookPlanner.coalScarce(all), logsKept);
        // None to be had: he cooks on what is in the stove and in his hands until that is gone.
        if (fuel == null) return null;
        fetchesFuel = true;
        int amount = (int) Math.ceil(lacking / CookPlanner.smeltsPerFuel(fuel));
        int spareLogs = storage.count(ItemTags.LOGS) - logsKept;
        if (new ItemStack(fuel).is(ItemTags.LOGS) && amount > spareLogs) {
            // Too few logs above those he leaves: coal instead, as his list has one slot for fuel.
            Item other = CookPlanner.bestFuel(storage, settings, false, Integer.MAX_VALUE);
            amount = other == null ? spareLogs : (int) Math.ceil(lacking / CookPlanner.smeltsPerFuel(other));
            if (other != null) fuel = other;
        }
        return fetch(ctx, new ItemStack(fuel), amount);
    }

    private Status fetch(Context ctx, ItemStack sample, int amount) {
        fetching = sample.getItem();
        sub = FetchFromStorageActivity.forItem(sample, Math.clamp(amount, 1, fetching.getDefaultMaxStackSize()),
                "fetch_" + itemName(fetching));
        return Status.RUNNING;
    }

    /** The fetch of {@link #fetching} came to nothing: something else is cooked first, or burned. */
    private void fetchFailed(Context ctx) {
        Item item = fetching;
        boolean fuel = fetchesFuel;
        fetching = null;
        fetchesFuel = false;
        diary(ctx, "COOK could not fetch " + (item == null ? "?" : itemName(item)));
        if (item == null) {
            dropList(ctx, "no fetch");
        } else if (fuel) {
            noFuel.add(item);
        } else {
            leave(ctx, KitchenBoard.dishesWith(list(ctx), item), "cannot fetch " + itemName(item));
        }
    }

    // ---------------------------------------------------------------- the slate

    private static List<Plan> list(Context ctx) {
        return KitchenBoard.list(ctx.npc().getNpcId(), ctx.level().getGameTime());
    }

    private static Set<Item> leftForNow(Context ctx) {
        return KitchenBoard.left(ctx.npc().getNpcId(), ctx.level().getGameTime());
    }

    private static void write(Context ctx, List<Plan> list) {
        KitchenBoard.write(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), list, ctx.level().getGameTime());
    }

    private void startList(Context ctx, List<Plan> list) {
        write(ctx, list);
        for (Plan plan : list) claim(ctx, plan);
        diary(ctx, "COOK list: " + list.stream().map(plan -> itemName(plan.recipe().result()) + " x" + plan.output())
                .collect(Collectors.joining(", ")));
    }

    /** An order this cook is making is not planned again by another cook. */
    private static void claim(Context ctx, Plan plan) {
        if (plan.order() == null || !plan.order().once()) return;
        StockReserves.get(ctx.level().getServer()).claim(ctx.mgr().getVillageId(), plan.order().row(),
                ctx.npc().getNpcId(), plan.output(), ctx.level().getGameTime());
    }

    private static void letGo(Context ctx, Plan plan) {
        letGo(ctx.level(), ctx.mgr().getVillageId(), ctx.npc().getNpcId(), plan);
    }

    private static void letGo(ServerLevel level, UUID village, UUID cook, Plan plan) {
        if (plan.order() == null || !plan.order().once()) return;
        StockReserves.get(level.getServer()).release(village, plan.order().row(), cook);
    }

    /**
     * {@code villager} is dead, gone or has another job: if it was a cook, the orders on its list
     * are free for the next one at once. Not for a raid, a meal or the night: it comes back to its list.
     */
    public static void forget(ServerLevel level, UUID village, UUID villager) {
        for (Plan plan : KitchenBoard.forget(villager)) letGo(level, village, villager, plan);
    }

    /** The list is off; the next one starts from what he has in hand and what storage holds now. */
    private static void dropList(Context ctx, String why) {
        for (Plan plan : list(ctx)) letGo(ctx, plan);
        write(ctx, List.of());
        diary(ctx, "COOK new list: " + why);
    }

    /** {@code dishes} cannot be made right now: he leaves them for a minute and makes a new list. */
    private static void leave(Context ctx, Set<Item> dishes, String why) {
        for (Item dish : dishes) {
            KitchenBoard.leave(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), dish, ctx.level().getGameTime());
        }
        dropList(ctx, why);
    }

    /** Leaves every dish of the list that wants the kind of station {@code source} (null: the table). */
    private static void leaveStation(Context ctx, @Nullable HeatSource source, String why) {
        Set<Item> dishes = new HashSet<>();
        List<Plan> list = list(ctx);
        for (Plan plan : list) if (plan.heat() == source) dishes.addAll(KitchenBoard.dishesOf(list, plan));
        leave(ctx, dishes, why);
    }

    /** The top of the list by {@code batches}; off the list once all of it is made. */
    private static void tick(Context ctx, int batches) {
        List<Plan> list = new ArrayList<>(list(ctx));
        if (list.isEmpty()) return;
        Plan top = list.get(0);
        if (top.batches() > batches) {
            list.set(0, top.times(top.batches() - batches));
        } else {
            list.remove(0);
            letGo(ctx, top);
        }
        write(ctx, list);
    }

    /** What he can do in one trip: dishes to carry back, slots for ingredients, ticks until his work ends. */
    private static CookPlanner.Bag bag(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        int other = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!stack.isEmpty() && !(inv.mayCook(stack) && isForCooking(stack.getItem()))) other++;
        }
        // A slot for what comes off the stove first, and for the lunch he picks up at storage.
        int slots = InventoryManager.SIZE - 1 - Math.max(other, LUNCH_SLOTS);
        long dayTime = ctx.level().getDayTime();
        long time = EveningSchedule.timeOfDay(dayTime);
        if (time >= EveningSchedule.WAKE_TIME) time -= EveningSchedule.DAY_TICKS;
        return new CookPlanner.Bag(
                Math.max(1, CookBalance.carryItems(ctx.brain().cookSkillLevel()) - madeInHand(ctx)),
                Math.max(2, slots), Math.max(0, ctx.brain().tonight(dayTime).endWork() - time));
    }

    private static boolean isForCooking(Item item) {
        return INGREDIENTS.contains(item) || item == Items.SUGAR_CANE || CookPlanner.isSideJob(item)
                || CookPlanner.isFuel(item);
    }

    /** Dishes he made and has not taken to storage yet; his own lunch is not among them. */
    private static int madeInHand(Context ctx) {
        return KitchenBoard.madeBy(ctx.npc().getNpcId()).values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Whether a trip to put things away makes sense: once per batch at most, or a full pack sends him back for ever. */
    private boolean mayBank(Context ctx) {
        return !depositedSinceLastBatch && DepositActivity.countDepositable(ctx) > 0;
    }

    private Status bank(Context ctx) {
        depositedSinceLastBatch = true;
        // Off to storage: the station he may still hold is free meanwhile.
        releaseStation(ctx);
        sub = new DepositActivity();
        return Status.RUNNING;
    }

    private Status startCooking(Context ctx, VillageKitchens kitchen, Plan plan) {
        recipe = plan.recipe();
        heat = plan.heat();
        plannedBatches = plan.batches();
        order = plan.order();
        claim(ctx, plan);
        station = stationFor(ctx, kitchen, recipe, heat, null);
        return startWalkToStation(ctx, kitchen);
    }

    /**
     * Head for {@link #station}. A station (the crafting table, a smoker,
     * furnace or campfire) is worked by one villager at a time: while somebody
     * else is at it the cook makes something else of its list ({@link #meanwhile}),
     * or waits where it is, and this is called again each tick until the station frees up.
     *
     * <p>Only the table used to be claimed, so every cook with something to
     * cook on heat went to the same smoker and they all cooked on it at once.
     */
    private Status startWalkToStation(Context ctx, VillageKitchens kitchen) {
        if (recipe == null || station == null) {
            HeatSource gone = heat;
            abandonRecipe(ctx);
            leaveStation(ctx, gone, "the station is gone");
            return Status.RUNNING;
        }
        // Waiting at a busy table or smoker: another of its kind may have come free.
        BlockPos pick = stationFor(ctx, kitchen, recipe, heat, station);
        if (pick != null) station = pick;
        long now = ctx.level().getGameTime();
        if ((!waiting || now >= nextLook) && takenByAnother(ctx, station)) {
            // Looked at once a second while he waits: whether a stove would burn takes a count of the whole storage.
            nextLook = now + LOOK_TICKS;
            if (meanwhile(ctx, kitchen)) return Status.RUNNING;
        }
        if (workStation == null || !workStation.table().equals(station)) {
            if (workStation != null) releaseStation(ctx);
            workStation = new CraftingStation(station);
        }
        waiting = false;
        switch (workStation.acquire(ctx)) {
            case WAIT -> {
                waiting = true;
                // Arms folded, foot tapping; no item, or his peel would lean on the oven already.
                if (!waitClip) {
                    waitClip = true;
                    ctx.npc().setCookProp(ItemStack.EMPTY);
                    ctx.npc().startWorkAnimation(VillagerAnimationState.COOK_HEAT_STAND, 1f);
                }
                if (ctx.npc().blockPosition().distSqr(station) <= WAIT_FACE_DIST_SQ) {
                    CraftingStation.face(ctx.npc(), station);
                }
                return Status.RUNNING;
            }
            case GIVE_UP -> {
                waitClip = false;
                shrug(ctx);
                HeatSource busy = heat;
                abandonRecipe(ctx);
                // Something for another station, once the shrug is over.
                leaveStation(ctx, busy, "gave up waiting for station " + station);
                return Status.RUNNING;
            }
            case MINE -> endWaitClip(ctx);
        }

        // Worked from inside the room it stands in, a furnace or smoker from in front of its mouth.
        KitchenBuilding room = kitchen.kitchenOf(station);
        stand = room == null ? null : recipe.needsFurnace()
                ? room.getStandBeside(ctx.level(), station, ctx.mgr().getGraph(), ctx.npc().blockPosition())
                : workStation.standFor(ctx, room);
        if (stand == null) {
            HeatSource blocked = heat;
            abandonRecipe(ctx);
            leaveStation(ctx, blocked, "no stand beside station " + station);
            return Status.RUNNING;
        }
        // On the tile itself, not just near it: the furnace may stand between him and the tile before its mouth.
        if (NavGraph.feetCell(ctx.npc()).equals(stand)) {
            settling = true;
        } else {
            lastStep.setOff();
            move = new MoveActivity(stand, VillagerModel.WALK_SPEED, true);
        }
        return Status.RUNNING;
    }

    /** Whether no other villager stands on {@code tile}, as the route search sees it. */
    private static boolean nobodyOn(Context ctx, BlockPos tile) {
        return ctx.level().getEntitiesOfClass(NpcEntity.class, new AABB(tile).inflate(1),
                other -> other != ctx.npc() && other.isAlive() && NavGraph.feetCell(other).equals(tile)).isEmpty();
    }

    /**
     * The table or stove he wants is taken: another kind of stove for the same dish, or the next
     * dish of his list that has a free one goes first ({@link KitchenBrain#meanwhile}). Everything
     * for the list is in his pack already. False when there is nothing of the kind, and he waits.
     */
    private boolean meanwhile(Context ctx, VillageKitchens kitchen) {
        List<Plan> steps = list(ctx);
        Map<Item, Integer> carried = KitchenBoard.needs(steps);
        int level = ctx.brain().cookSkillLevel();
        List<Plan> list = KitchenBrain.meanwhile(steps, new KitchenBrain.Work<>() {
            @Override
            public Plan now(Plan plan) {
                return startable(ctx, kitchen, plan);
            }

            @Override
            public boolean ordered(Plan plan) {
                return plan.order() != null;
            }

            @Override
            public double ticks(Plan plan) {
                return CookPlanner.roundsOf(plan) * (double) CookBalance.batchTicks(level, CookPlanner.stationTicks(plan.heat()));
            }

            @Override
            public boolean inHand(List<Plan> order) {
                // Before its bowls a stew would need some from storage.
                return KitchenBoard.needs(order).equals(carried);
            }
        });
        if (list.isEmpty()) return false;
        diary(ctx, "COOK " + itemName(list.get(0).recipe().result()) + " first: " + station.toShortString() + " is taken");
        abandonRecipe(ctx);
        // Back to the list: another stove may still need fuel.
        write(ctx, list);
        return true;
    }

    /** {@code plan} as he could start it now: at its own station, or on another kind of stove; null when those are taken or would not burn. */
    @Nullable
    private static Plan startable(Context ctx, VillageKitchens kitchen, Plan plan) {
        if (plan.heat() == null) {
            return takenByAnother(ctx, stationFor(ctx, kitchen, plan.recipe(), null, null)) ? null : plan;
        }
        for (HeatSource source : CookPlanner.heatsInstead(kitchen, plan.recipe(), plan.heat())) {
            BlockPos at = stationFor(ctx, kitchen, plan.recipe(), source, null);
            if (!takenByAnother(ctx, at) && wouldBurn(ctx, source, at)) return source == plan.heat() ? plan : plan.on(source);
        }
        return null;
    }

    private static boolean takenByAnother(Context ctx, @Nullable BlockPos station) {
        if (station == null) return true;
        UUID holder = ctx.mgr().getClaims().holder(station);
        return holder != null && !holder.equals(ctx.model().npcId);
    }

    /** Drops the current dish and lets go of the station for the next villager. */
    private void abandonRecipe(Context ctx) {
        abandonRecipe(ctx, false);
    }

    /** As {@link #abandonRecipe(Context)}; {@code keepStation} holds on to the station's claim. */
    private void abandonRecipe(Context ctx, boolean keepStation) {
        order = null;
        // The heat stays in the station for the next visit (see WARM_STATIONS).
        if (station != null && CookPlanner.burnsFuel(heat)) keepWarmth(ctx, station, fuelCredit);
        recipe = null;
        heat = null;
        plannedBatches = 0;
        fuelCredit = 0;
        stand = null;
        settling = false;
        waiting = false;
        endWaitClip(ctx);
        workTimer = 0;
        itemsToProcess = 0;
        // Nothing left in the fist (stopAtStation and doStop come through here too).
        pieces = List.of();
        nextPiece = 0;
        lightTick = -1;
        cookedTick = -1;
        running = null;
        roundsDone = 0;
        expectedRounds = 0;
        round = 0;
        burnedFuel = null;
        presenting = false;
        ctx.npc().setCookProp(ItemStack.EMPTY);
        if (!keepStation) releaseStation(ctx);
    }

    /** Stops cook_heat_stand, if it plays for a wait: the cook got the station, or the wait ended another way. */
    private void endWaitClip(Context ctx) {
        if (!waitClip) return;
        waitClip = false;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    private void releaseStation(Context ctx) {
        // The kiss is for the batch right after the bonus dish, not for one across the room.
        kissNext = false;
        if (workStation != null) {
            workStation.release(ctx);
            workStation = null;
        }
    }

    // =========================================================================
    // Processing
    // =========================================================================

    private void beginProcessing(Context ctx) {
        if (recipe == null || station == null) return;
        if (!stationThere(ctx)) {
            leaveGoneStation(ctx);
            return;
        }
        if (!mayMake(ctx, recipe, order)) {
            // Switched off on the Menu, or the order is gone: off the list with it.
            tick(ctx, Integer.MAX_VALUE);
            abandonRecipe(ctx, true);
            return;
        }
        itemsToProcess = craftableBatches(ctx, recipe, plannedBatches, order != null);
        if (itemsToProcess <= 0) {
            leaveTop(ctx, "nothing in hand for it");
            return;
        }
        if (!fitsAfterBatch(ctx, recipe, producedStack(ctx, recipe, recipe.outputPerBatch()))) {
            makeRoom(ctx);
            return;
        }
        CraftingStation.face(ctx.npc(), station);
        // Cook on what the last visit left in the fire first.
        if (CookPlanner.burnsFuel(heat)) fuelCredit += takeWarmth(ctx, station);
        roundsDone = 0;
        expectedRounds = rounds(itemsToProcess);
        if (!startBatch(ctx)) {
            noHeat(ctx);
            return;
        }
        // A cold furnace or smoker lights when cook_fuel_in puts the fuel in
        // (tickProcessing); a warm one, or a campfire, lights now as before.
        if (heat != null && lightTick < 0) lightFurnace(ctx, true);
        diary(ctx, "COOK " + itemName(recipe.result()) + " x" + itemsToProcess
                + " at " + (heat == null ? "table" : heat.name().toLowerCase(Locale.ROOT))
                + " " + station.toShortString());
    }

    /** Times the station runs for {@code batches} of the dish in hand. */
    private int rounds(int batches) {
        int pots = CookPlanner.pots(heat, recipe);
        return (batches + pots - 1) / pots;
    }

    /** The dish at the top of the list cannot be made after all: another one first. */
    private void leaveTop(Context ctx, String why) {
        List<Plan> list = list(ctx);
        Set<Item> dishes = list.isEmpty() ? Set.of() : KitchenBoard.dishesOf(list, list.get(0));
        abandonRecipe(ctx, true);
        leave(ctx, dishes, why);
    }

    /** No slot for the dish: to storage with what he made, and on with the list; with nothing to put away, another dish. */
    private void makeRoom(Context ctx) {
        diary(ctx, "COOK no room for " + itemName(recipe.result()));
        if (!mayBank(ctx)) {
            leaveTop(ctx, "no room");
            return;
        }
        abandonRecipe(ctx);
        bank(ctx);
    }

    /** Whether he could cook at that stove: it needs no fuel, is still warm, or there is something to burn. */
    private static boolean wouldBurn(Context ctx, HeatSource source, @Nullable BlockPos at) {
        if (!CookPlanner.burnsFuel(source) || warmthAt(ctx, at) >= 1.0) return true;
        Pantry shelves = pantry(ctx).shelves();
        return CookPlanner.bestFuel(shelves, CookSettings.of(ctx.npc()), false, shelves.kept()) != null;
    }

    /** The fire is out and nothing to burn: he shrugs, and makes what needs none. */
    private void noHeat(Context ctx) {
        HeatSource cold = heat;
        abandonRecipe(ctx);
        leaveStation(ctx, cold, "out of fuel");
        shrug(ctx);
    }

    /**
     * Feeds the fire if the round needs it, then lays out its moves and starts the first.
     * Several dishes cook at once where the station has the room ({@link CookPlanner#pots}).
     * False only when the fire needs fuel and none is left.
     */
    private boolean startBatch(Context ctx) {
        burnedFuel = null;
        round = Math.min(itemsToProcess, CookPlanner.pots(heat, recipe));
        if (CookPlanner.burnsFuel(heat)) {
            while (fuelCredit < round && burnOne(ctx)) { }
            round = Math.min(round, (int) Math.floor(fuelCredit));
            if (round < 1) return false;
            fuelCredit -= round;
        }
        int level = ctx.brain().cookSkillLevel();
        int stationTicks = CookPlanner.stationTicks(heat);
        workTimer = CookBalance.batchTicks(level, stationTicks);
        planMoves(ctx);
        return true;
    }

    /**
     * The batch's moves ({@link CookMoves#plan}), laid inside {@link #workTimer}
     * without changing it: the chef's kiss after a batch that came out one extra,
     * the fuel going in when one was burned, the dish's own moves, and the dish
     * held up on the last batch of a showpiece. The moves due at tick 0 start now.
     */
    private void planMoves(Context ctx) {
        batchTicks = workTimer;
        // The plate stands on an oven's top, so not where a chimney or a second oven does.
        boolean clearTop = heat == null || station != null && ctx.level().getBlockState(station.above()).isAir();
        // RandomGenerator needs only nextLong(): the villager's own random serves.
        CookMoves.Plan plan = CookMoves.plan(new CookMoves.Batch(moveStation(heat), itemName(recipe.result()),
                        batchTicks, roundsDone, Math.max(roundsDone + 1, expectedRounds), burnedFuel != null, kissNext, clearTop),
                running, ctx.npc().getRandom()::nextLong);
        kissNext = false;
        pieces = plan.pieces();
        nextPiece = 0;
        // The block lights when the fuel goes into its mouth.
        lightTick = plan.fuelInTick();
        cookedTick = plan.cookedTick();
        running = plan.running();
        presenting = plan.plays(VillagerAnimationState.COOK_SHOW_PLATE);
        startDueMoves(ctx, 0);
    }

    /** Starts every move of {@link #pieces} due by batch tick {@code elapsed}, with what it shows. */
    private void startDueMoves(Context ctx, int elapsed) {
        while (nextPiece < pieces.size() && pieces.get(nextPiece).start() <= elapsed) {
            CookMoves.Piece piece = pieces.get(nextPiece++);
            // First the item, then the clip: its first frame never shows the last move's.
            ctx.npc().setCookProp(propFor(piece.clip(), elapsed));
            // A loop from the batch before just goes on, unless something else cut in.
            if (piece.goesOn() && ctx.npc().getAnimation() == piece.clip()) continue;
            // Every other move through startWorkAnimation, a repeat of the same clip
            // too: its new sequence is what restarts the clip on the client.
            ctx.npc().startWorkAnimation(piece.clip(), piece.speed());
        }
    }

    /** A pause (a cleric held him mid batch) ends a loop, or puts it back at full speed: it goes on at its own. */
    private void keepLoop(Context ctx) {
        if (nextPiece == 0) return;
        CookMoves.Piece piece = pieces.get(nextPiece - 1);
        VillagerAnimationState shown = ctx.npc().getAnimation();
        if (piece.clip().isCookLoop() && (shown == VillagerAnimationState.IDLE
                || shown == piece.clip() && ctx.npc().getWorkAnimationSpeed() != piece.speed())) {
            ctx.npc().startWorkAnimation(piece.clip(), piece.speed());
        }
    }

    /**
     * The item a move shows at batch tick {@code elapsed} (drawn only, never taken
     * from the pack): the fuel going in, the raw food going in, the food in the pan,
     * raw then cooked, and the dish at the table, coming out or held up; nothing for
     * the rest. The clips draw their tools themselves, coloured and shaped by it.
     */
    private ItemStack propFor(VillagerAnimationState clip, int elapsed) {
        if (recipe == null) return ItemStack.EMPTY;
        return switch (clip) {
            // Any wood is the clip's own billet, which it draws for an oak log.
            case COOK_FUEL_IN -> burnedFuel == null ? ItemStack.EMPTY
                    : new ItemStack(CookPlanner.isWood(burnedFuel) ? Items.OAK_LOG : burnedFuel);
            // The waits show no food, only the peel leaning on the oven, and that only with an item.
            case COOK_PEEL_IN, COOK_HEAT_PEEK, COOK_HEAT_STAND, COOK_SMOKE_WAVE -> mainInput(recipe);
            // Raw until its first toss; from the second batch on it stays cooked, or it would turn raw again in the pan.
            case COOK_PAN_SHAKE, COOK_PAN_FLIP -> elapsed < cookedTick && roundsDone == 0
                    ? mainInput(recipe) : cookedInPan(recipe);
            case COOK_PEEL_OUT, COOK_SHOW_PLATE -> new ItemStack(recipe.result());
            default -> clip.isCookTable() ? new ItemStack(recipe.result()) : ItemStack.EMPTY;
        };
    }

    /** The recipe's main raw input: its first one that is not a bowl. */
    private static ItemStack mainInput(Recipe recipe) {
        for (Item item : recipe.inputsPerBatch().keySet()) {
            if (item != Items.BOWL) return new ItemStack(item);
        }
        return ItemStack.EMPTY;
    }

    /** What lies in the pan once cooked: the dish, but the stew's meat (its bowl would be tossed as well). */
    private static ItemStack cookedInPan(Recipe recipe) {
        return new ItemStack(recipe.result() == Items.RABBIT_STEW ? Items.COOKED_RABBIT
                : recipe.result() == ModItems.PORK_STEW.get() ? Items.COOKED_PORKCHOP : recipe.result());
    }

    /** The kind of station the moves are planned for; a blast furnace plays the furnace's. */
    private static CookMoves.Station moveStation(@Nullable HeatSource heat) {
        if (heat == null) return CookMoves.Station.TABLE;
        return switch (heat) {
            case SMOKER -> CookMoves.Station.SMOKER;
            case FURNACE, BLAST_FURNACE -> CookMoves.Station.FURNACE;
            case CAMPFIRE -> CookMoves.Station.CAMPFIRE;
        };
    }

    /** Puts one piece of the fuel he carries on the fire ({@link #burnedFuel}); false when he has none to spare. */
    private boolean burnOne(Context ctx) {
        CookSettings settings = CookSettings.of(ctx.npc());
        Item fuel = CookPlanner.bestFuel(spareInHand(ctx, list(ctx)), settings, CookPlanner.coalScarce(pantry(ctx)), 0);
        if (fuel == null || !consumeItems(ctx, fuel, 1)) return false;
        fuelCredit += CookPlanner.smeltsPerFuel(fuel);
        burnedFuel = fuel;
        return true;
    }

    /** What he carries beyond the ingredients of {@code list}: the logs for charcoal do not go on the fire. */
    private static Pantry spareInHand(Context ctx, List<Plan> list) {
        Pantry spare = carriedPantry(ctx);
        KitchenBoard.needs(list).forEach((item, n) -> spare.add(item, -n));
        return spare;
    }

    private boolean stationThere(Context ctx) {
        return KitchenBuilding.isStation(ctx.level().getBlockState(station), heat);
    }

    /**
     * The table or oven went while he walked to it or under his hands: nothing is used for this batch, and the kitchen is
     * read again, since a piston, an explosion or a command tells it nothing and he would come straight back.
     */
    private void leaveGoneStation(Context ctx) {
        ctx.mgr().noteBlockChanged(station);
        furnaceLit = false;
        takeWarmth(ctx, station); // its heat went with it
        fuelCredit = 0;
        stopAtStation(ctx);
        releaseStation(ctx);
        // The dishes for it go on another station, or wait.
        dropList(ctx, "the station is gone");
    }

    private Status tickProcessing(Context ctx) {
        if (station != null && !stationThere(ctx)) {
            leaveGoneStation(ctx);
            return Status.RUNNING;
        }
        if (station != null) CraftingStation.face(ctx.npc(), station);
        if (recipe != null) CraftingBubble.working(ctx.level(), station, recipe.result(), HAT_TOP);
        workTimer--;
        int elapsed = batchTicks - workTimer;
        if (lightTick >= 0 && elapsed >= lightTick) {
            lightTick = -1;
            lightFurnace(ctx, true);
        }
        if (elapsed == cookedTick && recipe != null) ctx.npc().setCookProp(cookedInPan(recipe));
        if (workTimer > 0) {
            startDueMoves(ctx, elapsed);
            keepLoop(ctx);
            return Status.RUNNING;
        }

        if (recipe == null) {
            stopAtStation(ctx);
            return Status.RUNNING;
        }
        int cookLevel = ctx.brain().cookSkillLevel();
        int done = 0;
        int dishes = 0;
        boolean full = false;
        for (; done < round; done++) {
            if (craftableBatches(ctx, recipe, 1, order != null) <= 0) break;
            int amount = recipe.outputPerBatch();
            if (isBonusStaple(recipe) && ctx.npc().getRandom().nextDouble()
                    < CookBalance.extraStapleChance(cookLevel)) {
                amount++;
            } else if (!isBonusStaple(recipe) && cookLevel >= CookBalance.BAKERS_HANDS_LEVEL
                    && com.alex.test.village.tokens.VillageFood.isDish(recipe.result())
                    && recipe.result() != Items.CAKE // a cake does not stack
                    && ctx.npc().getRandom().nextDouble() < CookBalance.BAKERS_HANDS_CHANCE) {
                // Baker's Hands: any other dish may come out one extra too.
                amount++;
            }
            ItemStack cooked = producedStack(ctx, recipe, amount);
            if (!fitsAfterBatch(ctx, recipe, cooked)) {
                full = true;
                break;
            }
            if (!consumeInputs(ctx, recipe)) break;
            // Counted before it goes in: the pack takes the stack itself.
            int count = cooked.getCount();
            ctx.npc().getInventory().addItem(cooked);
            if (order != null && order.once()) {
                StockReserves.get(ctx.level().getServer()).onMade(ctx.mgr().getVillageId(), order.row(),
                        ctx.npc().getNpcId(), recipe.result(), count);
            }
            KitchenBoard.made(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), recipe.result(), count, order != null);
            ctx.brain().onCookBatchCompleted(ctx, recipe.result());
            // One extra: the next round opens with the chef's kiss.
            if (amount > recipe.outputPerBatch()) kissNext = true;
            dishes += amount;
        }
        // Heat for what did not get cooked is still in the stove.
        if (CookPlanner.burnsFuel(heat)) fuelCredit += round - done;
        if (done == 0) {
            extinguishFurnace(ctx);
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
            if (full) makeRoom(ctx);
            else leaveTop(ctx, "its ingredients are gone");
            return Status.RUNNING;
        }
        depositedSinceLastBatch = false;
        workedThisSession = true;
        gone.clear();
        CraftingBubble.made(ctx.level(), station, producedStack(ctx, recipe, dishes), HAT_TOP);
        ctx.level().playSound(null, station,
                recipe.needsFurnace() ? SoundEvents.FURNACE_FIRE_CRACKLE
                        : SoundEvents.VILLAGER_WORK_FARMER,
                SoundSource.NEUTRAL, 0.6f, 1.0f);
        // Bowls, sugar, charcoal and planks are for its own dishes: no dish of the day.
        if (!CookPlanner.isSideJob(recipe.result())) {
            com.alex.test.village.brain.DiaryWork.made(ctx, "DISH", recipe.result(), dishes);
        }
        itemsToProcess -= done;
        roundsDone++;
        tick(ctx, done);
        boolean more = !full && itemsToProcess > 0 && mayMake(ctx, recipe, order)
                && craftableBatches(ctx, recipe, 1, order != null) > 0;
        if (more && startBatch(ctx)) {
            return Status.RUNNING;
        }
        boolean shown = presenting; // stopAtStation forgets it
        if (more) {
            // Another round was wanted and the fire had no fuel for it: the station is free while he shrugs.
            extinguishFurnace(ctx);
            noHeat(ctx);
            return Status.RUNNING;
        }
        stopAtStation(ctx);
        // The dish is done: a small nod, unless it was just held up for show.
        if (!shown) ctx.npc().nod();
        return Status.RUNNING;
    }

    /** Gave up waiting, or no fuel: he shrugs, and goes on once it is over. */
    private void shrug(Context ctx) {
        ctx.npc().setAnimation(VillagerAnimationState.SHRUG);
        shrugUntil = ctx.level().getGameTime() + SHRUG_TICKS;
    }

    private void stopAtStation(Context ctx) {
        // The next dish may be for this station too: it stays this cook's until he walks off.
        extinguishFurnace(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        // Clears the prop as well.
        abandonRecipe(ctx, true);
    }

    public static boolean isBonusStaple(Recipe recipe) {
        Item result = recipe.result();
        return result == Items.BREAD || result == Items.BAKED_POTATO
                || result == Items.COOKED_BEEF || result == Items.COOKED_PORKCHOP
                || result == Items.COOKED_CHICKEN || result == Items.COOKED_MUTTON
                || result == Items.COOKED_RABBIT || result == Items.COOKED_COD
                || result == Items.COOKED_SALMON || result == Items.DRIED_KELP;
    }

    private static ItemStack producedStack(Context ctx, Recipe recipe, int amount) {
        return com.alex.test.village.tokens.VillageFood.chef(new ItemStack(recipe.result(), amount), ctx.mgr());
    }

    /** Shared with offline production so its food components match live dishes. */
    public static void applyProducedFoodProperties(ItemStack stack) {
        for (Recipe recipe : RECIPES) {
            if (recipe.result() != stack.getItem()) continue;
            if (recipe.nutrition() > 0) stack.set(DataComponents.FOOD,
                    new FoodProperties.Builder()
                            .nutrition(recipe.nutrition())
                            .saturationModifier(0.6f)
                            .build());
            // A villager's nine slots cannot hold a food reserve of stews one
            // per slot, which is all vanilla allows.
            if (recipe.inputsPerBatch().containsKey(Items.BOWL)) {
                stack.set(DataComponents.MAX_STACK_SIZE, STEW_STACK);
            }
            return;
        }
    }

    private Status depositOrFinish(Context ctx) {
        // The shift is ending: no station is kept for a next dish, and no
        // wait at one goes on playing on the walk to storage.
        releaseStation(ctx);
        endWaitClip(ctx);
        if (DepositActivity.countDepositable(ctx) > 0) {
            sub = new DepositActivity();
            finishAfterSub = true;
            return Status.RUNNING;
        }
        return workedThisSession ? Status.DONE : Status.FAILED;
    }

    // =========================================================================
    // Furnace theatre
    // =========================================================================

    // The station remains visual only. Putting synthetic ingredients in a real
    // furnace or campfire lets vanilla produce an unbound second output and can
    // delete a player's contents when the villager clears the station.

    private void lightFurnace(Context ctx, boolean lit) {
        if (station == null) return;
        BlockState state = ctx.level().getBlockState(station);
        if (state.getBlock() instanceof AbstractFurnaceBlock
                && state.hasProperty(AbstractFurnaceBlock.LIT)) {
            ctx.level().setBlock(station, state.setValue(AbstractFurnaceBlock.LIT, lit), 3);
            furnaceLit = lit;
        } else if (state.getBlock() instanceof CampfireBlock
                && state.hasProperty(CampfireBlock.LIT)) {
            // A campfire the player put out stays out; this only ever lights
            // one, which is what a cook arriving to work would do.
            if (lit) {
                ctx.level().setBlock(station, state.setValue(CampfireBlock.LIT, true), 3);
                furnaceLit = true;
            }
        }
    }

    private void extinguishFurnace(Context ctx) {
        if (furnaceLit) lightFurnace(ctx, false);
    }

    // =========================================================================
    // Recipe helpers
    // =========================================================================

    /**
     * The block to cook {@code recipe} on, of every kitchen's crafting tables or
     * stations of {@code heat}: the one this cook already holds, else the
     * nearest one nobody holds, else {@code current} when it is one of them (a
     * cook waiting at a busy station keeps its place and its wait), else the nearest.
     *
     * <p>Only the first table and the first station of each kind used to be
     * handed out, so a second smoker or table stood unused while every cook
     * went to the first.
     */
    @Nullable
    private static BlockPos stationFor(Context ctx, VillageKitchens kitchen, Recipe recipe,
                                       @Nullable HeatSource heat, @Nullable BlockPos current) {
        if (recipe.needsFurnace() && heat == null) return null;
        List<BlockPos> stations = recipe.needsFurnace()
                ? kitchen.getHeatPositions(heat) : kitchen.getCraftingTablePositions();
        if (stations.isEmpty()) return null;
        ClaimsRegistry claims = ctx.mgr().getClaims();
        UUID me = ctx.model().npcId;
        BlockPos from = ctx.npc().blockPosition();
        BlockPos nearestFree = null;
        BlockPos nearest = null;
        for (BlockPos pos : stations) {
            UUID holder = claims.holder(pos);
            if (me.equals(holder)) return pos;
            if (holder == null && (nearestFree == null || pos.distSqr(from) < nearestFree.distSqr(from))) {
                nearestFree = pos;
            }
            if (nearest == null || pos.distSqr(from) < nearest.distSqr(from)) nearest = pos;
        }
        if (nearestFree != null) return nearestFree;
        return current != null && stations.contains(current) ? current : nearest;
    }

    /** How many whole batches of {@code recipe} the carried inventory covers, up to {@code cap}. */
    private static int craftableBatches(Context ctx, Recipe recipe, int cap, boolean ignoreReserve) {
        int batches = cap;
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            int have = countItem(ctx, entry.getKey());
            if (entry.getKey() == Items.GOLD_INGOT && !ignoreReserve) {
                have = Math.min(have, have + storageCounts(ctx).getOrDefault(Items.GOLD_INGOT, 0)
                        - CookSettings.of(ctx.npc()).goldReserve());
            }
            batches = Math.min(batches, have / entry.getValue());
        }
        return Math.max(0, batches);
    }

    private static boolean consumeInputs(Context ctx, Recipe recipe) {
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            if (countItem(ctx, entry.getKey()) < entry.getValue()) return false;
        }
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            if (!consumeItems(ctx, entry.getKey(), entry.getValue())) return false;
        }
        // What the ingredients leave behind stays the village's, as in a crafting table: a cake's
        // 3 Milk Buckets give back 3 empty Buckets. Without this the Blacksmith forged 3 new
        // buckets (9 iron) for every cake.
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            ItemStack left = new ItemStack(entry.getKey()).getCraftingRemainingItem();
            if (left.isEmpty()) continue;
            ItemStack back = com.alex.test.village.tokens.VillageItemOwnership.produce(
                    left.copyWithCount(left.getCount() * entry.getValue()), ctx.mgr());
            if (!back.isEmpty() && !ctx.npc().getInventory().addItem(back)) ctx.npc().spawnAtLocation(back);
        }
        return true;
    }

    /**
     * What the cook holds onto through a deposit: what the list on the slate still needs, and fuel
     * for it. After work, and with no list, nothing: it all goes back to storage, where the others
     * can use it too. Built once per deposit pass.
     */
    public static Predicate<ItemStack> depositKeepRule(Context ctx) {
        CookSettings settings = CookSettings.of(ctx.npc());
        List<Plan> list = settings.works() && com.alex.test.village.brain.VillagerBrain.isWorkHours(ctx)
                ? list(ctx) : List.of();
        if (list.isEmpty()) return stack -> false;
        Set<Item> needed = KitchenBoard.needs(list).keySet();
        boolean fire = list.stream().anyMatch(plan -> CookPlanner.burnsFuel(plan.heat()));
        return stack -> needed.contains(stack.getItem()) || fire && CookPlanner.mayBurn(stack.getItem(), settings);
    }

    /**
     * Units of each pack slot that are for the dishes on his list, slot by slot in pack order: not
     * his lunch, and not counted as one ({@code supplies.WorkFood}).
     */
    public static int[] heldForCooking(com.alex.test.entity.NpcEntity npc) {
        int[] held = new int[InventoryManager.SIZE];
        List<Plan> list = KitchenBoard.list(npc.getNpcId(), npc.level().getGameTime());
        if (list.isEmpty()) return held;
        Map<Item, Integer> needs = KitchenBoard.needs(list);
        InventoryManager inv = npc.getInventory();
        for (int slot = 0; slot < held.length; slot++) {
            ItemStack stack = inv.getSlot(slot);
            int need = stack.isEmpty() ? 0 : needs.getOrDefault(stack.getItem(), 0);
            if (need <= 0 || !inv.mayCook(stack)) continue;
            held[slot] = Math.min(need, stack.getCount());
            needs.put(stack.getItem(), need - held[slot]);
        }
        return held;
    }

    private static String itemName(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    /**
     * Whether the dish on the list may still be made: it is ON on the Menu and the player's gold
     * stays; an order, while the storage room's Stock tab still asks for it, whatever the Menu
     * says. Bowls, sugar, planks and charcoal always.
     */
    private static boolean mayMake(Context ctx, Recipe recipe, @Nullable StockReserves.Want order) {
        CookSettings settings = CookSettings.of(ctx.npc());
        if (!settings.works()) return false;
        if (order != null) {
            for (StockReserves.Want want : pantry(ctx).orders()) {
                if (want.item() == recipe.result() && java.util.Objects.equals(want.row(), order.row())) return true;
            }
            return false;
        }
        return CookPlanner.isSideJob(recipe.result())
                || settings.allowsRecipe(recipe.result()) && canAffordGold(ctx, recipe);
    }

    /**
     * Whether the kitchen may spend the gold this recipe wants.
     *
     * The cook is allowed the surplus above its configured reserve.
     */
    private static boolean canAffordGold(Context ctx, Recipe recipe) {
        Integer needed = recipe.inputsPerBatch().get(Items.GOLD_INGOT);
        if (needed == null) return true;
        int available = countItem(ctx, Items.GOLD_INGOT)
                + storageCounts(ctx).getOrDefault(Items.GOLD_INGOT, 0);
        return available - needed >= CookSettings.of(ctx.npc()).goldReserve();
    }

    // =========================================================================
    // Pantry: storage and carried counts
    // =========================================================================

    /** {@code playersOwn}: ingredients that lie there but are a player's, so the cook leaves them. */
    private record StorageCounts(long gameTime, Map<Item, Integer> counts, Set<Item> playersOwn) {}

    /**
     * Each village's storage, counted once per tick. Every choice the cook
     * makes looks at a dozen or more items, and each used to be its own walk
     * over every chest slot.
     */
    private static final Map<Object, StorageCounts> STORAGE_COUNTS = new WeakHashMap<>();

    private static Map<Item, Integer> storageCounts(Context ctx) {
        return storageCounts(ctx.mgr(), ctx.level());
    }

    private static Map<Item, Integer> storageCounts(com.alex.test.village.VillageManager mgr, ServerLevel level) {
        long now = level.getGameTime();
        StorageCounts cached = STORAGE_COUNTS.get(mgr);
        if (cached != null && cached.gameTime() == now) return cached.counts();
        Map<Item, Integer> counts = new HashMap<>();
        Set<Item> playersOwn = new HashSet<>();
        for (Building building : mgr.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (var chest : storage.inventories(level)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (!stack.isEmpty() && storage.mayCook(level, stack)) {
                        counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    } else if (!stack.isEmpty() && INGREDIENTS.contains(stack.getItem())) {
                        playersOwn.add(stack.getItem());
                    }
                }
            }
        }
        STORAGE_COUNTS.put(mgr, new StorageCounts(now, counts, playersOwn));
        return counts;
    }

    /** Ingredients in storage that are a player's own ({@link StorageCounts}). */
    public static Set<Item> playersIngredients(Context ctx) {
        return playersIngredients(ctx.mgr(), ctx.level());
    }

    /** The same with no cook at hand; the village's storage must be loaded. */
    public static Set<Item> playersIngredients(com.alex.test.village.VillageManager mgr, ServerLevel level) {
        storageCounts(mgr, level);
        StorageCounts counted = STORAGE_COUNTS.get(mgr);
        return counted == null ? Set.of() : counted.playersOwn();
    }

    // =========================================================================
    // Warm stations
    // =========================================================================

    private record Warmth(double credit, long until) {}

    /**
     * How long a smoker or furnace keeps the heat a cook left in it. A coal
     * cooks eight items; a cook leaving after two used to throw the other six
     * away, which is most of the coal a kitchen burned.
     */
    private static final long WARM_TICKS = 24_000L;

    /** Each village's stations and the heat left in them. Not saved: a reload cools them. */
    private static final Map<Object, Map<BlockPos, Warmth>> WARM_STATIONS = new WeakHashMap<>();

    /** Items {@code station} can still cook on the heat left in it. */
    private static double warmthAt(Context ctx, @Nullable BlockPos station) {
        return warmthAt(ctx.mgr(), ctx.level(), station);
    }

    private static double warmthAt(com.alex.test.village.VillageManager mgr, ServerLevel level, @Nullable BlockPos station) {
        if (station == null) return 0.0;
        Map<BlockPos, Warmth> stations = WARM_STATIONS.get(mgr);
        Warmth warmth = stations == null ? null : stations.get(station);
        return warmth == null || warmth.until() < level.getGameTime() ? 0.0 : warmth.credit();
    }

    /** The heat left in {@code station}, taken out to cook on. */
    private static double takeWarmth(Context ctx, BlockPos station) {
        double credit = warmthAt(ctx, station);
        Map<BlockPos, Warmth> stations = WARM_STATIONS.get(ctx.mgr());
        if (stations != null) stations.remove(station);
        return credit;
    }

    /** Leaves {@code credit} items of heat in {@code station} for the next visit. */
    private static void keepWarmth(Context ctx, BlockPos station, double credit) {
        if (credit <= 0.0) return;
        double total = credit + warmthAt(ctx, station);
        WARM_STATIONS.computeIfAbsent(ctx.mgr(), mgr -> new HashMap<>())
                .put(station.immutable(), new Warmth(total, ctx.level().getGameTime() + WARM_TICKS));
    }

    /** The heat left in the stove he would go to: the one kind of oven he prefers, and of those the one he would pick. */
    private static double stoveWarmth(Context ctx, VillageKitchens kitchen) {
        for (HeatSource source : List.of(HeatSource.SMOKER, HeatSource.FURNACE)) {
            if (kitchen.getHeatPos(source) != null) {
                return warmthAt(ctx, stationFor(ctx, kitchen, RECIPES.stream().filter(Recipe::needsFurnace)
                        .findFirst().orElseThrow(), source, null));
            }
        }
        return 0;
    }

    /**
     * Storage plus everything the cook carries, with the heat his stove still holds, what the
     * other cooks are making, and how far storage is.
     */
    public static Pantry pantry(Context ctx) {
        return pantry(ctx, KitchenBoard.others(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), ctx.level().getGameTime()));
    }

    /** The same for the cook's Menu page: what the others have only planned is not there yet. */
    public static Pantry shownPantry(Context ctx) {
        return pantry(ctx, KitchenBoard.onTheWay(ctx.mgr().getVillageId(), ctx.npc().getNpcId(), ctx.level().getGameTime()));
    }

    private static Pantry pantry(Context ctx, Map<Item, Integer> coming) {
        Pantry pantry = new Pantry(storageCounts(ctx)).forVillage(ctx.mgr())
                .withComing(coming)
                .withOrders(StockReserves.get(ctx.level().getServer()).wants(ctx.mgr(), ctx.level(),
                        Profession.COOK, ctx.npc().getNpcId()), held(ctx));
        VillageKitchens kitchen = findKitchen(ctx);
        if (kitchen != null) {
            pantry.withWarmth(stoveWarmth(ctx, kitchen)).withTrip(kitchen.storageTrip(ctx.mgr()));
        }
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!stack.isEmpty() && inv.mayCook(stack)) pantry.add(stack.getItem(), stack.getCount());
        }
        return pantry;
    }

    /**
     * The same for the village as a whole, for a window opened with no cook at hand: storage, what
     * all its cooks have made and what they carry to cook with. The village's storage must be loaded.
     */
    public static Pantry pantry(com.alex.test.village.VillageManager mgr, ServerLevel level) {
        Pantry pantry = new Pantry(storageCounts(mgr, level)).forVillage(mgr)
                .withComing(KitchenBoard.onTheWay(mgr.getVillageId(), null, level.getGameTime()))
                .withOrders(StockReserves.get(level.getServer()).wants(mgr, level, Profession.COOK, null),
                        held(mgr, level));
        for (com.alex.test.village.VillagerModel villager : mgr.getVillagers()) {
            com.alex.test.entity.NpcEntity cook = villager.puppet();
            if (cook == null || cook.getProfession() != Profession.COOK) continue;
            InventoryManager inv = cook.getInventory();
            for (int i = 0; i < InventoryManager.SIZE; i++) {
                ItemStack stack = inv.getSlot(i);
                // Dishes in a pack are among those being made already.
                if (!stack.isEmpty() && !DISHES.contains(stack.getItem()) && inv.mayCook(stack)) {
                    pantry.add(stack.getItem(), stack.getCount());
                }
            }
        }
        VillageKitchens kitchen = VillageKitchens.of(mgr);
        if (kitchen == null) return pantry;
        double warmth = 0;
        for (HeatSource source : List.of(HeatSource.SMOKER, HeatSource.FURNACE)) {
            List<BlockPos> stoves = kitchen.getHeatPositions(source);
            if (stoves.isEmpty()) continue;
            for (BlockPos stove : stoves) warmth = Math.max(warmth, warmthAt(mgr, level, stove));
            break;
        }
        return pantry.withWarmth(warmth).withTrip(kitchen.storageTrip(mgr));
    }

    /**
     * What the Stock tab holds back from the cook's own targets: the ingredients its
     * rows still need, and the player's dishes, which are not on the village's shelf.
     */
    private static Map<Item, Integer> held(Context ctx) {
        return held(ctx.mgr(), ctx.level());
    }

    private static Map<Item, Integer> held(com.alex.test.village.VillageManager mgr, ServerLevel level) {
        StockReserves reserves = StockReserves.get(level.getServer());
        Map<Item, Integer> held = new HashMap<>(reserves.heldFor(mgr, level, Profession.COOK));
        for (Item dish : DISHES) {
            int locked = reserves.lockedAmount(mgr.getVillageId(), dish);
            if (locked > 0) held.merge(dish, locked, Integer::sum);
        }
        return held;
    }

    private static Pantry carriedPantry(Context ctx) {
        Pantry pantry = new Pantry(Map.of());
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!stack.isEmpty() && inv.mayCook(stack)) pantry.add(stack.getItem(), stack.getCount());
        }
        return pantry;
    }

    // =========================================================================
    // Inventory helpers
    // =========================================================================

    private static int countItem(Context ctx, @Nullable Item item) {
        if (item == null) return 0;
        int total = 0;
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (inv.mayCook(stack) && stack.getItem() == item) total += stack.getCount();
        }
        return total;
    }

    /**
     * Whether an inventory slot is free.
     */
    private static boolean hasFreeSlot(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            if (inv.getSlot(i).isEmpty()) return true;
        }
        return false;
    }

    /**
     * Whether {@code result} fits once one batch of {@code recipe}'s inputs is
     * gone. Replays consumeItems and then InventoryManager.addItem on copies,
     * so the slot a batch empties counts as room for what it makes.
     */
    private static boolean fitsAfterBatch(Context ctx, Recipe recipe, ItemStack result) {
        InventoryManager inv = ctx.npc().getInventory();
        ItemStack[] after = new ItemStack[InventoryManager.SIZE];
        for (int i = 0; i < InventoryManager.SIZE; i++) after[i] = inv.getSlot(i).copy();
        for (Map.Entry<Item, Integer> entry : recipe.inputsPerBatch().entrySet()) {
            int remaining = entry.getValue();
            for (int i = 0; i < InventoryManager.SIZE && remaining > 0; i++) {
                if (!inv.mayCook(inv.getSlot(i)) || after[i].getItem() != entry.getKey()) continue;
                int take = Math.min(remaining, after[i].getCount());
                after[i].shrink(take);
                remaining -= take;
            }
        }
        for (ItemStack stack : after) {
            if (!stack.isEmpty() && stack.isStackable()
                    && ItemStack.isSameItemSameComponents(stack, result)
                    && stack.getCount() + result.getCount() <= stack.getMaxStackSize()) {
                return true;
            }
        }
        for (ItemStack stack : after) if (stack.isEmpty()) return true;
        return false;
    }

    private static boolean consumeItems(Context ctx, Item item, int amount) {
        InventoryManager inv = ctx.npc().getInventory();
        int remaining = amount;
        for (int i = 0; i < InventoryManager.SIZE && remaining > 0; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!inv.mayCook(stack) || stack.getItem() != item) continue;
            int take = Math.min(remaining, stack.getCount());
            inv.reduceSlot(i, take);
            remaining -= take;
        }
        return remaining == 0;
    }

    // =========================================================================
    // Village queries
    // =========================================================================

    /** Every standing kitchen of the village, worked as one; null when it has none. */
    @Nullable
    private static VillageKitchens findKitchen(Context ctx) {
        return VillageKitchens.of(ctx.mgr());
    }

    /** What the cook fetches by: the village's own food, and of a player's only fish, rabbits and mushrooms. */
    private static ItemStack ingredientSample(Context ctx, Item item) {
        return com.alex.test.village.tokens.VillageItemOwnership.cookSample(item, ctx.mgr());
    }

    @Nullable
    private static StorageBuilding storageWithItem(Context ctx, Item item) {
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()
                    && storage.hasItem(ctx.level(), ingredientSample(ctx, item))) {
                return storage;
            }
        }
        return null;
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    /** Raw meat and fish: what villagers leave in storage for a working cook. */
    private static final Set<Item> RAW_FOR_COOK = Set.of(Items.BEEF, Items.PORKCHOP, Items.CHICKEN,
            Items.MUTTON, Items.RABBIT, Items.COD, Items.SALMON);

    public static boolean isRawForCook(Item item) {
        return RAW_FOR_COOK.contains(item);
    }

    private record CookWaiting(long gameTime, boolean waiting) {}
    /** Each village's answer to {@link #cookWaitsForRawFood}, kept for a few seconds. */
    private static final Map<Object, CookWaiting> COOK_WAITING = new WeakHashMap<>();
    private static final int COOK_WAITING_TICKS = 100;

    /**
     * Whether the village has a cook at work and a smoker, furnace or
     * campfire for it: then raw meat and fish in storage are the cook's to
     * cook, not a villager's lunch (StorageSupplyRestocker). A hungry
     * villager with nothing else to take still takes them.
     */
    public static boolean cookWaitsForRawFood(com.alex.test.village.VillageManager mgr, long gameTime) {
        CookWaiting cached = COOK_WAITING.get(mgr);
        if (cached != null && gameTime - cached.gameTime() < COOK_WAITING_TICKS
                && gameTime >= cached.gameTime()) return cached.waiting();
        boolean heat = false;
        for (Building building : mgr.getBuildings()) {
            if (building instanceof KitchenBuilding kitchen && kitchen.isValid()
                    && (kitchen.getHeatPos(HeatSource.SMOKER) != null
                        || kitchen.getHeatPos(HeatSource.FURNACE) != null
                        || kitchen.getHeatPos(HeatSource.CAMPFIRE) != null)) {
                heat = true;
                break;
            }
        }
        boolean waiting = false;
        if (heat) {
            for (com.alex.test.village.VillagerModel model : mgr.getVillagers()) {
                var npc = model.puppet();
                if (npc != null && npc.getProfession() == Profession.COOK && CookSettings.of(npc).works()) {
                    waiting = true;
                    break;
                }
            }
        }
        COOK_WAITING.put(mgr, new CookWaiting(gameTime, waiting));
        return waiting;
    }

    /** Cheap pre-check for brain scoring. */
    public static boolean hasWork(Context ctx) {
        CookSettings settings = CookSettings.of(ctx.npc());
        if (!settings.works()) {
            // Switched off at a meal: the orders on his list are for another cook.
            if (!list(ctx).isEmpty()) dropList(ctx, "switched off");
            return WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        }
        VillageKitchens kitchen = findKitchen(ctx);
        if (kitchen == null) return WorkTrouble.because(WorkReason.NO_WORKPLACE);
        // In the middle of a list: a meal or a talk came between.
        if (!list(ctx).isEmpty()) return true;
        Pantry pantry = pantry(ctx);
        int level = ctx.brain().cookSkillLevel();
        // Laying in fuel is work too: a village with logs and no coal would have a cook
        // standing in the square all day next to the charcoal it was meant to make.
        boolean work = CookPlanner.hasWork(kitchen, pantry, settings, level, leftForNow(ctx), bag(ctx));
        if (!work) CookPlanner.whyIdle(kitchen, pantry, settings, level, playersIngredients(ctx));
        return work;
    }
}
