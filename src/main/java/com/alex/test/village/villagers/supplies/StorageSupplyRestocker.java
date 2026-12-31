package com.alex.test.village.villagers.supplies;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.stats.DietMemory;
import com.alex.test.village.stats.FoodCatalog;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.FarmerInventory;
import com.alex.test.village.villagers.rancher.RancherFeedReserve;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolUpgradeHelper;
import com.alex.test.village.villagers.tradesman.behavior.TradesmanActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared restocking for food, profession tools, and future supplies during storage visits. */
public final class StorageSupplyRestocker {

    private StorageSupplyRestocker() {}

    public static int restockAfterStorageVisit(Activity.Context ctx, StorageBuilding storage) {
        return restockAfterStorageVisit(ctx, storage, null);
    }

    public static int restockAfterStorageVisit(
            Activity.Context ctx,
            StorageBuilding storage,
            @Nullable ProfessionToolRequirement skippedToolRequirement) {
        if (storage == null) return 0;
        returnUnusableFood(ctx, storage);
        int moved = restockTools(ctx, storage, skippedToolRequirement);
        moved += restockFood(ctx, storage);
        return moved;
    }

    /**
     * Food in the pack the villager may not eat (a player's, picked up before
     * villagers only took plain crops from players, or another village's)
     * goes into the storage room, or on the floor when it is full: kept, it
     * held slots for good and the villager could not fetch real food.
     */
    private static void returnUnusableFood(Activity.Context ctx, StorageBuilding storage) {
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (stack.isEmpty() || inv.mayUse(stack)) continue;
            // raw food data: food a villager may not eat (a player's, the ominous bottle) goes back.
            if (stack.get(net.minecraft.core.component.DataComponents.FOOD) == null
                    && !com.alex.test.village.tokens.VillageFood.isDish(stack.getItem())) continue;
            ItemStack out = stack.copy();
            String name = out.getCount() + "x " + out.getItem().getDescriptionId();
            inv.reduceSlot(i, stack.getCount());
            String where = "in storage";
            if (!storage.returnUnusable(ctx.level(), out)) {
                where = "on the floor (storage full)";
                net.minecraft.world.Containers.dropItemStack(ctx.level(),
                        ctx.npc().getX(), ctx.npc().getY() + 0.5, ctx.npc().getZ(), out);
            }
            ctx.brain().diary().log(String.format("%s supplies  put back %s it may not eat, %s",
                    VillagerDiary.ts(ctx.level()), name, where));
        }
    }

    /**
     * Food for the pack, taken while the villager is at {@code storage} anyway: up to five different
     * foods, real meals first ({@link LunchPacker}). Crops it carries go back on the shelf where it
     * can have real meals instead. Nobody comes here for that alone (user 12-25).
     */
    public static int restockFood(Activity.Context ctx, StorageBuilding storage) {
        List<LunchPacker.Food<Item>> foods = foods(ctx, storage);
        foods.sort(LunchPacker.GOES_IN_FIRST);
        int[] after = LunchPacker.plan(foods, people(ctx), kindsAllowed(ctx), plantingFood(ctx));
        int before = lunchCount(ctx);
        // A tradesman's crops may be on their way to the merchant: what is left goes back in the evening.
        boolean keepsCrops = ctx.npc().getProfession() == Profession.TRADESMAN;
        int wanted = 0, handedIn = 0, taken = 0;
        for (int i = 0; i < after.length; i++) {
            wanted += after[i];
            int back = foods.get(i).carried() - after[i];
            if (back > 0 && !keepsCrops) handedIn += handIn(ctx, storage, foods.get(i).item(), back);
        }
        for (int i = 0; i < after.length; i++) {
            int more = after[i] - foods.get(i).carried();
            if (more > 0) taken += withdrawFood(ctx, storage, foods.get(i).item(), more);
        }
        // A chest gave less than it seemed to hold: crops for the rest, or it leaves with less than it had.
        int missing = Math.min(wanted, before) - (before - handedIn + taken);
        for (LunchPacker.Food<Item> food : foods) {
            if (missing <= 0) break;
            if (food.kind() != LunchPacker.Kind.CROP) continue;
            int got = withdrawFood(ctx, storage, food.item(), missing);
            missing -= got;
            taken += got;
        }
        if (handedIn + taken > 0) {
            ctx.brain().diary().log(String.format(
                    "%s supplies  restocked %dx food from storage, handed in %d (now carrying %d)",
                    VillagerDiary.ts(ctx.level()), taken, handedIn, before - handedIn + taken));
        }
        return handedIn + taken;
    }

    /**
     * What a copper golem may bring this villager out of {@code storage}, one of these a trip, the best first: the choice and the
     * share are those of {@link #restockFood}. The counts are how many he may have.
     */
    public static List<ItemStack> lunches(Activity.Context ctx, StorageBuilding storage) {
        List<LunchPacker.Food<Item>> foods = foods(ctx, storage);
        foods.sort(LunchPacker.GOES_IN_FIRST);
        int people = people(ctx), kinds = kindsAllowed(ctx), planting = plantingFood(ctx);
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < foods.size(); i++) {
            Item item = foods.get(i).item();
            int count = LunchPacker.bring(foods, i, people, kinds, planting);
            if (new ItemStack(item).getMaxStackSize() == 1) count = Math.min(Math.min(count, roomUnstacked(ctx, item)), 1);
            if (count > 0) out.add(new ItemStack(item, count));
        }
        return out;
    }

    /**
     * What this villager may have for lunch: everything on the shelves it may take (what the Stock
     * tab holds back is not a meal, same rule as FetchFromStorageActivity) and all it carries.
     */
    private static List<LunchPacker.Food<Item>> foods(Activity.Context ctx, StorageBuilding storage) {
        StockReserves reserves = StockReserves.get(ctx.level().getServer());
        Profession profession = ctx.npc().getProfession();
        Map<Item, Integer> onShelves = storage.countResourceByItem(ctx.level(), StorageBuilding.ResourceType.FOOD,
                item -> reserves.free(ctx.mgr(), ctx.level(), item, profession) <= 0);
        // Raw meat and fish are the cook's to cook while one works with a stove; a hungry
        // villager with nothing else to take still takes some.
        boolean cookWaits = ctx.mgr() != null && CookActivity.cookWaitsForRawFood(ctx.mgr(), ctx.level().getGameTime());
        // A rancher's carrots are the pigs' (RancherFeedReserve), fetched on purpose like the
        // others' wheat: its lunch only when there is nothing else.
        Set<Item> feeds = RancherFeedReserve.feeds(ctx.npc());
        DietMemory diet = ctx.brain().needs().diet;
        diet.ensureRolled(ctx.npc().getRandom());
        Map<Item, Integer> carried = carriedFoodByType(ctx);
        Set<Item> all = new LinkedHashSet<>(onShelves.keySet());
        all.addAll(carried.keySet());
        List<LunchPacker.Food<Item>> foods = new ArrayList<>();
        boolean onlyFeed = true;
        for (Item item : all) {
            LunchPacker.Kind kind = kind(item, cookWaits);
            int stock = Math.min(onShelves.getOrDefault(item, 0),
                    reserves.free(ctx.mgr(), ctx.level(), item, profession));
            if (stock > 0 && kind != LunchPacker.Kind.LAST && !feeds.contains(item)) onlyFeed = false;
            foods.add(new LunchPacker.Food<>(item, kind, FoodCatalog.baseTaste(item) + diet.adjustment(item),
                    Math.max(0, stock), carried.getOrDefault(item, 0), FoodCatalog.isRationed(item)));
        }
        if (!onlyFeed && !feeds.isEmpty()) {
            foods.replaceAll(food -> !feeds.contains(food.item()) ? food : new LunchPacker.Food<>(food.item(),
                    LunchPacker.Kind.LAST, food.liking(), food.stock(), food.carried(), food.rationed()));
        }
        return foods;
    }

    private static LunchPacker.Kind kind(Item item, boolean cookWaits) {
        ItemStack sample = new ItemStack(item);
        FoodCatalog.Tier tier = FoodCatalog.tier(sample, VillageItemOwnership.villagerFood(sample, null));
        if (tier == FoodCatalog.Tier.SPOILED || cookWaits && CookActivity.isRawForCook(item)) {
            return LunchPacker.Kind.LAST;
        }
        if (FoodCatalog.isRealMeal(item)) return LunchPacker.Kind.MEAL;
        return tier == FoodCatalog.Tier.TREAT ? LunchPacker.Kind.TREAT : LunchPacker.Kind.CROP;
    }

    /** How many different foods fit without taking the room for the work. */
    private static int kindsAllowed(Activity.Context ctx) {
        Profession profession = ctx.npc().getProfession();
        // A cook needs its slots for ingredients and comes back here several times a day.
        int most = profession == Profession.COOK ? LunchPacker.SURE_KINDS : LunchPacker.MAX_KINDS;
        return LunchPacker.kinds(lunchSlots(ctx), freeSlots(ctx), most, profession == Profession.FARMER);
    }

    private static int freeSlots(Activity.Context ctx) {
        int free = 0;
        for (ItemStack stack : ctx.npc().getInventory().getSlots()) if (stack.isEmpty()) free++;
        return free;
    }

    /** Different foods with a slot of their own; lunch on top of planting carrots leaves no slot free when it goes. */
    private static int lunchSlots(Activity.Context ctx) {
        Set<Item> foods = new java.util.HashSet<>();
        InventoryManager inventory = ctx.npc().getInventory();
        int[] forWork = heldForWork(ctx);
        for (int slot = 0; slot < forWork.length; slot++) {
            ItemStack stack = inventory.getSlot(slot);
            if (forWork[slot] == 0 && inventory.mayUse(stack)
                    && VillageItemOwnership.villagerFood(stack, ctx.npc()) != null) foods.add(stack.getItem());
        }
        return foods.size();
    }

    /**
     * Pieces of a food that does not stack (a cake, a player's stew) that may go in, a slot each: the
     * slots over the ones the work needs, or the first piece of it. A farmer's harvest that does not
     * fit falls on the ground.
     */
    private static int roomUnstacked(Activity.Context ctx, Item item) {
        int forWork = ctx.npc().getProfession() == Profession.FARMER ? 1 : LunchPacker.WORK_SLOTS;
        return Math.max(carriedFoodByType(ctx).containsKey(item) ? 0 : 1, freeSlots(ctx) - forWork);
    }

    private static int people(Activity.Context ctx) {
        return Math.max(1, ctx.mgr() != null ? ctx.mgr().getVillagers().size() : 1);
    }

    /**
     * How much food this villager may carry after a storage visit: a full pack while the shelves hold
     * plenty, else a fair share of what is there among the village's eaters.
     *
     * <p>Until 0.1.3 every visit topped the pack up to 16. A town of 23 needs 368 meals in storage
     * before everyone has a full pack, so while food was short the first few villagers at the chest
     * carried it all off and the rest found it empty and starved beside full pockets.
     */
    public static int fairFoodTarget(Activity.Context ctx, StorageBuilding storage) {
        int onShelves = 0, carried = 0;
        for (LunchPacker.Food<Item> food : foods(ctx, storage)) {
            carried += food.carried();
            if (food.kind() != LunchPacker.Kind.LAST) onShelves += food.stock();
        }
        return LunchPacker.target(onShelves, carried, people(ctx));
    }

    /** Up to {@code max} of a food from the pack back into storage; what it carries for its work stays. */
    private static int handIn(Activity.Context ctx, StorageBuilding storage, Item item, int max) {
        InventoryManager inventory = ctx.npc().getInventory();
        int[] forWork = heldForWork(ctx);
        int back = 0;
        for (int slot = 0; slot < InventoryManager.SIZE && back < max; slot++) {
            ItemStack stack = inventory.getSlot(slot);
            if (!stack.is(item) || !inventory.mayUse(stack)) continue;
            int offer = Math.min(max - back, stack.getCount() - forWork[slot]);
            if (offer <= 0) continue;
            ItemStack out = stack.copyWithCount(offer);
            storage.depositItems(ctx.level(), out);
            int gone = offer - out.getCount();
            if (gone <= 0) continue;
            inventory.reduceSlot(slot, gone);
            back += gone;
        }
        return back;
    }

    /** Up to {@code max} of {@code item} from any chest in the storage, straight into the inventory. */
    private static int withdrawFood(Activity.Context ctx, StorageBuilding storage, Item item, int max) {
        InventoryManager inventory = ctx.npc().getInventory();
        ItemStack wanted = new ItemStack(item);
        int took = 0;
        for (BlockPos pos : storage.findChestsWithItem(ctx.level(), wanted)) {
            if (took >= max) break;
            // Size the withdrawal by the stack this chest will actually hand
            // out, not the plain sample: a chest can hold village-bound food,
            // which never stacks onto an unbound stack in the pack, so room
            // measured for the sample overstated it and addItem refused the lot.
            ItemStack first = storage.peekItemFromChest(ctx.level(), pos, wanted);
            if (first.isEmpty()) continue;
            int room = Math.min(max - took, inventory.capacityFor(first));
            if (first.getMaxStackSize() == 1) room = Math.min(room, roomUnstacked(ctx, item));
            // Another chest may hold a kind of this food that does fit.
            if (room <= 0) continue;
            ItemStack taken = storage.withdrawItemFromChest(ctx.level(), pos, wanted, room);
            if (taken.isEmpty()) continue;
            if (!inventory.addItem(taken)) {
                // Back into the chest it came from first: its deposit filter
                // may refuse the ordinary route even though it handed these out.
                storage.returnToChest(ctx.level(), pos, taken);
                if (!taken.isEmpty()) storage.depositItems(ctx.level(), taken);
                ItemLossLog.drop(ctx, taken, "food restock could not carry or return it (chest "
                        + pos.toShortString() + ")");
                break;
            }
            took += taken.getCount();
            com.alex.test.village.brain.PlayerGifts.tookFood(ctx, pos, taken);
        }
        return took;
    }

    private static Map<Item, Integer> carriedFoodByType(Activity.Context ctx) {
        Map<Item, Integer> counts = new HashMap<>();
        InventoryManager inventory = ctx.npc().getInventory();
        int[] forWork = heldForWork(ctx);
        for (int slot = 0; slot < forWork.length; slot++) {
            ItemStack stack = inventory.getSlot(slot);
            int lunch = stack.getCount() - forWork[slot];
            if (lunch > 0 && inventory.mayUse(stack) && VillageItemOwnership.villagerFood(stack, ctx.npc()) != null) {
                counts.merge(stack.getItem(), lunch, Integer::sum);
            }
        }
        return counts;
    }

    /** Lunch in the pack: food that is not there for the work. */
    private static int lunchCount(Activity.Context ctx) {
        int count = 0;
        for (int n : carriedFoodByType(ctx).values()) count += n;
        return count;
    }

    /** Food a farmer carries for planting, which it eats when it has nothing else. */
    private static int plantingFood(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.getProfession() != Profession.FARMER) return 0;
        int[] forWork = heldForWork(ctx);
        int count = 0;
        for (int slot = 0; slot < forWork.length; slot++) {
            ItemStack stack = npc.getInventory().getSlot(slot);
            if (forWork[slot] > 0 && VillageItemOwnership.villagerFood(stack, npc) != null) count += forWork[slot];
        }
        return count;
    }

    /**
     * Units of each pack slot that are no lunch: a rancher's feed, a cook's ingredients
     * ({@link WorkFood}), a tradesman's sell box goods, which are the player's (as {@code
     * EatActivity.setAside}), and a farmer's carrots and potatoes for planting. Those 16 of each counted
     * as a full lunch, so a farmer that grew carrots never took anything else to eat (12-25). It
     * still eats them when it has nothing else, and does not walk to storage while it has them
     * ({@link #countCarriedFood}).
     */
    private static int[] heldForWork(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        InventoryManager inventory = npc.getInventory();
        int[] aside = new int[InventoryManager.SIZE];
        if (npc.getProfession() == Profession.TRADESMAN) {
            Map<Item, Integer> forBox = new HashMap<>(TradesmanActivity.sellBoxHoldings(npc, ctx.level().getGameTime()));
            for (int slot = 0; slot < aside.length && !forBox.isEmpty(); slot++) {
                ItemStack stack = inventory.getSlot(slot);
                int left = forBox.getOrDefault(stack.getItem(), 0);
                if (left <= 0 || !VillageItemOwnership.mayTrade(stack, ctx.mgr())) continue;
                aside[slot] = Math.min(left, stack.getCount());
                forBox.put(stack.getItem(), left - aside[slot]);
            }
            return aside;
        }
        if (npc.getProfession() != Profession.FARMER) return WorkFood.heldBack(npc);
        Map<Item, Integer> kept = new HashMap<>();
        for (int slot = 0; slot < aside.length; slot++) {
            ItemStack stack = inventory.getSlot(slot);
            if (stack.isEmpty() || !inventory.mayUse(stack) || !FarmerInventory.isKeptSupply(npc, stack)) continue;
            aside[slot] = FarmerInventory.plantingReserveToKeep(stack.getItem(), stack.getCount(), kept);
        }
        return aside;
    }

    private static int restockTools(
            Activity.Context ctx,
            StorageBuilding storage,
            @Nullable ProfessionToolRequirement skippedToolRequirement) {
        int moved = 0;
        for (ProfessionToolRequirement requirement :
                ProfessionSupplyRules.toolRequirements(ctx.npc().getProfession())) {
            if (requirement == skippedToolRequirement) continue;
            moved += restockTool(ctx, storage, requirement);
        }
        return moved;
    }

    private static int restockTool(
            Activity.Context ctx,
            StorageBuilding storage,
            ProfessionToolRequirement requirement) {
        InventoryManager inventory = ctx.npc().getInventory();
        var allowedTools = requirement.allowedTools(ctx);
        if (allowedTools.isEmpty()) return 0;

        int currentSlot = ToolUpgradeHelper.workingToolSlot(ctx, requirement);

        if (currentSlot < 0) {
            // Tools promised to other villagers on their way here are left for them.
            ItemStack available = storage.peekToolOfTypes(
                    ctx.level(), requirement.toolTag(), allowedTools,
                    stack -> requirement.canPlaceAcquiredTool(ctx, stack),
                    requirement.quality(ctx), ctx.model().npcId);
            if (available.isEmpty()) return 0;
            ItemStack tool = storage.withdrawToolOfTypes(
                    ctx.level(), requirement.toolTag(), allowedTools,
                    stack -> requirement.canPlaceAcquiredTool(ctx, stack),
                    requirement.quality(ctx), ctx.model().npcId);
            if (tool.isEmpty()) return 0;
            if (!requirement.placeAcquiredTool(ctx, tool)) {
                storage.depositItems(ctx.level(), tool);
                ItemLossLog.drop(ctx, tool, "tool restock could not place or return it");
                return 0;
            }
            requirement.onAcquireSuccess(ctx);
            com.alex.test.village.brain.PlayerGifts.kept(ctx.npc());
            logTool(ctx, "took", tool);
            return 1;
        }

        // The old tool goes into this storage; the villager never keeps it.
        if (!ToolUpgradeHelper.upgradeAt(ctx, storage, requirement)) return 0;
        requirement.onAcquireSuccess(ctx);
        com.alex.test.village.brain.PlayerGifts.kept(ctx.npc());
        int working = ToolUpgradeHelper.workingToolSlot(ctx, requirement);
        if (working >= 0) logTool(ctx, "upgraded to", inventory.getSlot(working));
        return 1;
    }

    /**
     * Food items this villager carries and may eat: its personal reserve, what decides whether it
     * goes for food. A rancher's feed for its animals and a cook's ingredients (WorkFood) are not
     * part of it; a farmer's planting carrots are.
     */
    public static int countCarriedFood(Activity.Context ctx) {
        InventoryManager inventory = ctx.npc().getInventory();
        int[] forWork = WorkFood.heldBack(ctx.npc());
        int count = 0;
        for (int slot = 0; slot < forWork.length; slot++) {
            ItemStack stack = inventory.getSlot(slot);
            if (inventory.mayUse(stack)
                    && VillageItemOwnership.villagerFood(stack, ctx.npc()) != null) {
                count += stack.getCount() - forWork[slot];
            }
        }
        return count;
    }

    private static void logTool(Activity.Context ctx, String action, ItemStack tool) {
        ctx.brain().diary().log(String.format(
                "%s supplies  %s %s from storage",
                VillagerDiary.ts(ctx.level()), action, tool.getItem().getDescriptionId()));
    }
}
