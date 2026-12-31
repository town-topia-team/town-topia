package com.alex.test.village.golem.copper.errand;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.building.StorageLimits;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.archer.ArcherSupplies;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.FarmerBoneMeal;
import com.alex.test.village.villagers.farmer.FarmerInventory;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.farmer.settings.FarmerSettings;
import com.alex.test.village.villagers.supplies.ProfessionSupplyRules;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** The errands the copper golems are on, so that no two run after the same thing, and the search for the next one: tools first, then the Druid's extras, then hauling. */
public final class GolemErrands {

    /** A villager whose tool broke waits this long, and a little longer when it can see the golem coming. */
    public static final int WAITS = 400, WAITS_IN_SIGHT = 200;
    private static final int WORN = 20, SEEDS = 16, SHORT_OF_SEEDS = 4, SHORT_OF_MEAL = 1, SUPPLIED_FOR = 6000, STAYS_IN_STOCK = 32, LOOKS_ABOUT = 1200;
    static final int LET_BE = 6000;
    /** Blocks a tick, walking (village/CLAUDE.md). */
    private static final double VILLAGER_PACE = 0.163;

    private static final Map<CopperGolemEntity, Errand> ACTIVE = new HashMap<>();
    /** Villagers no golem got to, or who were supplied a moment ago: not before this game time. */
    private static final Map<UUID, Long> LET_BE_UNTIL = new HashMap<>(), SUPPLIED = new HashMap<>();
    /** Rooms with nothing in them that may go: not looked at before this game time. */
    private static final Map<UUID, Long> PASSED_BY = new HashMap<>();
    /** Golems that did not get to the main room with their load: no hauling for these before this game time. The others go on. */
    private static final Map<UUID, Long> NO_HAULING = new HashMap<>();
    /** Other rooms with a chest for something that no golem got to: not chosen before this game time. */
    private static final Map<UUID, Long> NOT_THERE = new HashMap<>();
    /** Chests of a category that were over three quarters full and are being brought down to half. */
    private static final Set<GlobalPos> SPILLING = new HashSet<>();

    private GolemErrands() {}

    /** From the server's tick: whoever is gone is on no errand. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0 || ACTIVE.isEmpty()) return;
        ACTIVE.entrySet().removeIf(entry -> {
            if (!entry.getKey().isRemoved() && entry.getKey().isAlive()) return false;
            entry.getValue().letGo();
            // Gone with its chunk: nobody told it to shut the door.
            entry.getKey().errands().leaveBehind();
            return true;
        });
    }

    public static void forgetAll() {
        ACTIVE.clear();
        LET_BE_UNTIL.clear();
        SUPPLIED.clear();
        PASSED_BY.clear();
        NO_HAULING.clear();
        NOT_THERE.clear();
        SPILLING.clear();
        GolemLunch.forgetAll();
        GolemCollect.forgetAll();
        GolemHold.forgetAll();
    }

    static Set<Map.Entry<CopperGolemEntity, Errand>> all() { return ACTIVE.entrySet(); }

    public static boolean isOnOne(CopperGolemEntity golem) { return ACTIVE.containsKey(golem); }

    @Nullable static Errand of(CopperGolemEntity golem) { return ACTIVE.get(golem); }

    /** For the workshop's window. */
    public static com.alex.test.village.golem.GolemDoing doing(CopperGolemEntity golem) {
        Errand errand = ACTIVE.get(golem);
        if (errand == null) return com.alex.test.village.golem.GolemDoing.NOTHING;
        return switch (errand.kind) {
            case TOOL, SUPPLY -> com.alex.test.village.golem.GolemDoing.TOOL;
            case MEAL -> com.alex.test.village.golem.GolemDoing.LUNCH;
            case COLLECT -> com.alex.test.village.golem.GolemDoing.COLLECT;
            case HAUL -> com.alex.test.village.golem.GolemDoing.HAUL;
            case BACK -> com.alex.test.village.golem.GolemDoing.BACK;
        };
    }

    static void begin(CopperGolemEntity golem, Errand errand) {
        end(golem);
        ACTIVE.put(golem, errand);
    }

    public static void end(CopperGolemEntity golem) {
        Errand was = ACTIVE.remove(golem);
        if (was != null) was.letGo();
    }

    /** A trip came to nothing: on the way to the room, or with the load on the way to the main one. */
    static void failed(CopperGolemEntity golem, Errand errand, boolean carries) {
        long until = golem.level().getGameTime() + LET_BE;
        if (errand.kind != Errand.Kind.HAUL) return;
        if (!carries && errand.from != null) PASSED_BY.put(errand.from.getItemFrameId(), until);
        if (!carries || golem.village() == null) return;
        if (errand.to == null || errand.to == MainStorage.of(golem.village(), (ServerLevel) golem.level())) NO_HAULING.put(golem.getUUID(), until);
        else NOT_THERE.put(errand.to.getItemFrameId(), until);
    }

    static void letBe(NpcEntity npc, int ticks) { LET_BE_UNTIL.put(npc.getNpcId(), npc.level().getGameTime() + ticks); }

    private static boolean isLetBe(NpcEntity npc) { return npc.level().getGameTime() < LET_BE_UNTIL.getOrDefault(npc.getNpcId(), 0L); }

    // =========================================================================
    // Tools
    // =========================================================================

    /** What a golem brings: not armour, arrows or potions, and no leads or shovels, which are not worn down at work. */
    private static boolean isBrought(ProfessionToolRequirement need) {
        TagKey<Item> tag = need.toolTag();
        return tag == ItemTags.HOES || tag == ItemTags.AXES || tag == ItemTags.PICKAXES || tag == ItemTags.SWORDS || tag == ItemTags.BOW_ENCHANTABLE
                || need.activityName().contains("shears") || need.activityName().contains("brush");
    }

    @Nullable
    private static Map.Entry<CopperGolemEntity, Errand> bringing(NpcEntity npc, @Nullable ProfessionToolRequirement need) {
        for (Map.Entry<CopperGolemEntity, Errand> one : ACTIVE.entrySet()) {
            Errand errand = one.getValue();
            if (errand.kind == Errand.Kind.TOOL && !errand.off && errand.who == npc && (need == null || errand.need == need)) return one;
        }
        return null;
    }

    /** A villager without a tool is about to go for one: true when a golem brings it, soon enough to wait for. */
    public static boolean askFor(Activity.Context ctx, ProfessionToolRequirement need) {
        NpcEntity npc = ctx.npc();
        if (npc == null || !isBrought(need)) return false;
        Map.Entry<CopperGolemEntity, Errand> on = bringing(npc, need);
        if (on != null) {
            Errand errand = on.getValue();
            boolean soon = canCome(on.getKey()) && isSoon(on.getKey(), !GolemLoads.get(ctx.level().getServer()).carried(on.getKey().getUUID()).isEmpty(), errand.chest, npc);
            errand.urgent = soon;
            errand.off = !soon;
            if (!soon) errand.letGo();
            return soon;
        }
        if (isLetBe(npc) || GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level())) return false;
        CopperGolemEntity best = nearestFree(ctx);
        if (best == null) return false;
        Errand errand = toolFor(ctx, need, stack -> true);
        if (errand == null) return false;
        if (!isSoon(best, false, errand.chest, npc)) {
            errand.letGo();
            return false;
        }
        errand.urgent = true;
        begin(best, errand);
        return true;
    }

    /** The nearest golem of the village with nothing to do. */
    @Nullable
    static CopperGolemEntity nearestFree(Activity.Context ctx) {
        CopperGolemEntity best = null;
        for (CopperGolemEntity golem : ctx.level().getEntitiesOfClass(CopperGolemEntity.class, ctx.npc().getBoundingBox().inflate(48))) {
            if (golem.village() != ctx.mgr() || !golem.isFreeForErrands() || ACTIVE.containsKey(golem)) continue;
            if (best == null || golem.distanceToSqr(ctx.npc()) < best.distanceToSqr(ctx.npc())) best = golem;
        }
        return best;
    }

    private static boolean isSoon(CopperGolemEntity golem, boolean hasIt, BlockPos chest, NpcEntity npc) {
        double own = Math.sqrt(chest.distSqr(npc.blockPosition()));
        double way = hasIt ? golem.distanceTo(npc) : Math.sqrt(golem.blockPosition().distSqr(chest)) + own;
        return HaulRules.isWorthWaiting(way, golem.errandPace(true), own, VILLAGER_PACE, WAITS);
    }

    /** While they wait: whether it is still on its way; and where it is, to look at. */
    @Nullable
    public static CopperGolemEntity bringer(NpcEntity npc, ProfessionToolRequirement need) {
        Map.Entry<CopperGolemEntity, Errand> on = bringing(npc, need);
        return on == null || !canCome(on.getKey()) ? null : on.getKey();
    }

    /** Not while it hides, is mended, stands frozen or is on a lead. */
    static boolean canCome(CopperGolemEntity golem) {
        return golem.mayRunErrands() && golem.village() instanceof VillageManager village && !GuardAlertSystem.isVillageAlarmed(village, (ServerLevel) golem.level());
    }

    /** They go by themselves now. */
    public static void tooLate(NpcEntity npc) {
        Map.Entry<CopperGolemEntity, Errand> on = bringing(npc, null);
        if (on == null) return;
        on.getValue().off = true;
        on.getValue().letGo();
    }

    /** Worth bringing to one whose tool still holds: not nearly worn out itself, and no worse, or it would be put away again at once. */
    private static Predicate<ItemStack> isBetter(Activity.Context ctx, ProfessionToolRequirement need) {
        InventoryManager pack = ctx.npc().getInventory();
        ToLongFunction<ItemStack> quality = need.quality(ctx);
        long has = Long.MIN_VALUE;
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack tool = pack.getSlot(slot);
            if (quality != null && !tool.isEmpty() && tool.is(need.toolTag()) && pack.mayUse(tool)) has = Math.max(has, quality.applyAsLong(tool));
        }
        long atLeast = has;
        return stack -> ToolSelectionHelper.durabilityLeft(stack) * 10 > stack.getMaxDamage() && (quality == null || quality.applyAsLong(stack) >= atLeast);
    }

    /** The tool a villager would fetch now, promised to it; null when there is none in storage. */
    @Nullable
    private static Errand toolFor(Activity.Context ctx, ProfessionToolRequirement need, Predicate<ItemStack> wanted) {
        Predicate<ItemStack> fits = stack -> need.canPlaceAcquiredTool(ctx, stack) && wanted.test(stack);
        Set<Item> allowed = need.allowedTools(ctx);
        if (allowed.isEmpty()) return null;
        StorageBuilding best = null;
        for (StorageBuilding room : MainStorage.rooms(ctx.mgr())) {
            if (!MainStorage.isLoaded(ctx.level(), room) || best != null && best.getDoorPos().distSqr(ctx.npc().blockPosition()) <= room.getDoorPos().distSqr(ctx.npc().blockPosition())) continue;
            if (!room.peekToolOfTypes(ctx.level(), need.toolTag(), allowed, fits, need.quality(ctx), ctx.model().npcId).isEmpty()) best = room;
        }
        if (best == null) return null;
        ItemStack tool = best.peekToolOfTypes(ctx.level(), need.toolTag(), allowed, fits, need.quality(ctx), ctx.model().npcId).copyWithCount(1);
        if (!best.reserveToolOfTypes(ctx.level(), need.toolTag(), allowed, fits, need.quality(ctx), ctx.model().npcId)) return null;
        BlockPos chest = best.chestPromised(ctx.model().npcId);
        return chest == null ? null : new Errand(Errand.Kind.TOOL, best, chest, tool, ctx.npc(), need, ctx.level().getGameTime());
    }

    @Nullable
    static Activity.Context contextOf(VillageManager village, ServerLevel level, NpcEntity npc) {
        VillagerModel model = village.getModel(npc.getNpcId());
        return model == null || model.puppet() != npc ? null : new Activity.Context(model.brain(), model, village, level, npc);
    }

    /** All their tools for it nearly through: a tenth or 20 uses left, whichever is less. */
    static boolean isWorn(Activity.Context ctx, ProfessionToolRequirement need) {
        InventoryManager pack = ctx.npc().getInventory();
        boolean any = false;
        for (int slot = 0; slot < InventoryManager.SIZE && !any; slot++) {
            ItemStack tool = pack.getSlot(slot);
            any = !tool.isEmpty() && isNearlyThrough(tool) && tool.is(need.toolTag()) && pack.mayUse(tool);
        }
        // Which tools somebody may have takes far longer to find out, and hardly anybody's is worn.
        if (!any) return false;
        Set<Item> allowed = need.allowedTools(ctx);
        any = false;
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack tool = pack.getSlot(slot);
            if (tool.isEmpty() || !tool.is(need.toolTag()) || !allowed.contains(tool.getItem()) || !pack.mayUse(tool)) continue;
            if (!isNearlyThrough(tool)) return false;
            any = true;
        }
        return any;
    }

    private static boolean isNearlyThrough(ItemStack tool) {
        return tool.isDamageableItem() && ToolSelectionHelper.durabilityLeft(tool) <= Math.min(WORN, tool.getMaxDamage() / 10);
    }

    static boolean canBeVisited(CopperGolemEntity golem, NpcEntity npc) {
        return npc.isAlive() && !npc.isSleeping() && !npc.isPassenger() && !isLetBe(npc) && bringing(npc, null) == null && Math.abs(npc.getY() - golem.getY()) < 16
                && golem.village().contains(npc.blockPosition());
    }

    // =========================================================================
    // The next one
    // =========================================================================

    /** Null when there is nothing to do. It looks into chests: not every tick. */
    @Nullable
    static Errand next(CopperGolemEntity golem, ServerLevel level) {
        VillageManager village = golem.village();
        if (village == null) return null;
        Errand lunch = GolemLunch.next(golem, village, level);
        if (lunch != null) return lunch;
        Errand goods = GolemCollect.next(golem, village, level);
        if (goods != null) return goods;
        Errand supply = null;
        for (UUID id : village.getVillagerIds()) {
            VillagerModel model = village.getModel(id);
            NpcEntity npc = model == null ? null : model.puppet();
            if (npc == null || npc.level() != level || !canBeVisited(golem, npc)) continue;
            Activity.Context ctx = contextOf(village, level, npc);
            if (ctx == null) continue;
            for (ProfessionToolRequirement need : ProfessionSupplyRules.toolRequirements(npc.getProfession()))
                if (isBrought(need) && isWorn(ctx, need) && toolFor(ctx, need, isBetter(ctx, need)) instanceof Errand tool) return tool;
            if (supply == null && golem.waker() == GolemWaker.DRUID && npc.getProfession() == Profession.FARMER && level.isDay()) supply = forTheFields(village, level, npc);
        }
        if (supply != null) return supply;
        return level.isDay() ? haul(golem, village, level) : null;
    }

    /** A golem woken by a Druid knows what a field needs. */
    @Nullable
    private static Errand forTheFields(VillageManager village, ServerLevel level, NpcEntity farmer) {
        if (level.getGameTime() < SUPPLIED.getOrDefault(farmer.getNpcId(), 0L)) return null;
        FarmerSettings settings = FarmerSettings.of(farmer);
        InventoryManager pack = farmer.getInventory();
        for (Errand running : ACTIVE.values()) if (running.kind == Errand.Kind.SUPPLY && running.who == farmer) return null;
        if (seedsToPlant(farmer) < SHORT_OF_SEEDS) {
            Errand seeds = outOfStorage(village, level, farmer, stack -> FarmerInventory.isSupportedSeed(stack) && FarmerInventory.isKeptSupply(farmer, stack), SEEDS);
            if (seeds != null) return seeds;
        }
        if (settings.useBoneMeal() && FarmerBoneMeal.carried(pack) < SHORT_OF_MEAL) return outOfStorage(village, level, farmer, stack -> stack.is(Items.BONE_MEAL), FarmerBoneMeal.CARRY_TARGET);
        return null;
    }

    /** Not those it only carries to storage: it would put new ones like them away at once. */
    private static int seedsToPlant(NpcEntity farmer) {
        int count = 0;
        for (ItemStack stack : farmer.getInventory().getSlots())
            if (farmer.getInventory().mayUse(stack) && FarmerInventory.isSupportedSeed(stack) && FarmerInventory.isKeptSupply(farmer, stack)) count += stack.getCount();
        return count;
    }

    @Nullable
    private static Errand outOfStorage(VillageManager village, ServerLevel level, NpcEntity who, java.util.function.Predicate<ItemStack> what, int count) {
        StockReserves held = StockReserves.get(level.getServer());
        for (StorageBuilding room : MainStorage.rooms(village)) {
            if (!MainStorage.isLoaded(level, room)) continue;
            for (BlockPos pos : room.getFunctionalBlocks()) {
                StorageInventory chest = StorageContainers.inventory(level, pos);
                // Locked or set to Nothing it is the player's own. Picked items are for the villagers, so they may be brought to one.
                if (chest == null || room.isEitherHalfLocked(level, pos)) continue;
                StorageBuilding.ChestRules rules = room.chestRules(level, pos);
                for (int slot = 0; slot < chest.size(); slot++) {
                    ItemStack stack = chest.peek(slot);
                    if (stack.isEmpty() || !what.test(stack) || !room.mayUse(level, stack)) continue;
                    if (rules.belongs(stack) == HaulRules.Belongs.OWN || Math.min(held.free(village, level, stack.getItem()), held.villageTotal(village, level, stack.getItem())) < count + STAYS_IN_STOCK
                            || room.countItem(level, stack.getItem()) < count) continue;
                    ItemStack some = stack.copyWithCount(Math.min(count, stack.getCount()));
                    if (who.getInventory().capacityFor(some) < some.getCount()) continue;
                    SUPPLIED.put(who.getNpcId(), level.getGameTime() + SUPPLIED_FOR);
                    return new Errand(Errand.Kind.SUPPLY, room, room.primaryContainerPos(level, pos), some, who, null, level.getGameTime());
                }
            }
        }
        return null;
    }

    // =========================================================================
    // Hauling
    // =========================================================================

    @Nullable
    private static Errand haul(CopperGolemEntity golem, VillageManager village, ServerLevel level) {
        if (level.getGameTime() < NO_HAULING.getOrDefault(golem.getUUID(), 0L)) return null;
        StorageBuilding main = MainStorage.of(village, level);
        if (main == null || !MainStorage.isLoaded(level, main)) return null;
        StorageBuilding from = null;
        double fullest = 0;
        for (StorageBuilding room : MainStorage.rooms(village)) {
            if (room == main || level.getGameTime() < PASSED_BY.getOrDefault(room.getItemFrameId(), 0L) || !MainStorage.isLoaded(level, room)) continue;
            MainStorage.Fill fill = MainStorage.fill(level, room);
            double share = fill.slots() == 0 ? 0 : (double) fill.used() / fill.slots();
            // The other golem's room last.
            for (Errand other : ACTIVE.values()) if (other.from == room) share /= 2;
            if (HaulRules.gives(fill.used(), fill.slots()) && share > fullest) {
                fullest = share;
                from = room;
            }
        }
        if (from == null) return null;
        Errand best = outOf(from, main, village, level);
        // Nothing in it may go: the next one the next time.
        if (best == null) PASSED_BY.put(from.getItemFrameId(), level.getGameTime() + LOOKS_ABOUT);
        return best;
    }

    /** A thing in a chest that may go, and how much it wants to: the room's stacks of it, those its chest does not take any more far before all others. */
    private record Candidate(BlockPos pos, ItemStack stack, int inRoom, double stacks, boolean ofCategory) {}

    private static boolean isIn(List<ItemStack> met, ItemStack stack) {
        for (ItemStack one : met) if (ItemStack.isSameItemSameComponents(one, stack)) return true;
        return false;
    }

    /**
     * What its chests do not take any more first, then the thing the room has most of beyond what stays. All chests are read once; what costs more (the
     * village's counts, where it could go) is asked from the best one down, and the first that passes goes.
     */
    @Nullable
    private static Errand outOf(StorageBuilding room, StorageBuilding main, VillageManager village, ServerLevel level) {
        Map<Item, Integer> has = new HashMap<>();
        for (StorageInventory chest : room.inventories(level)) for (int slot = 0, size = chest.size(); slot < size; slot++) {
            ItemStack stack = chest.peek(slot);
            if (!stack.isEmpty() && room.mayUse(level, stack)) has.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        List<Candidate> all = new ArrayList<>();
        for (BlockPos pos : room.getFunctionalBlocks()) {
            StorageInventory chest = StorageContainers.inventory(level, pos);
            if (chest == null || room.isEitherHalfLocked(level, pos)) continue;
            StorageBuilding.ChestRules rules = room.chestRules(level, pos);
            // Only a chest set to categories remembers whether it spills, once one of its own things lies in it.
            boolean remembers = rules.hasCategories();
            Map<Item, HaulRules.Belongs> seen = new HashMap<>();
            Set<Item> done = new HashSet<>();
            // The same item in another shape (renamed, half worn) goes on its own: a few odd ones in front must not hide the many behind them.
            List<ItemStack> met = new ArrayList<>();
            Boolean spills = null;
            for (int slot = 0, size = chest.size(); slot < size; slot++) {
                ItemStack stack = chest.peek(slot);
                if (stack.isEmpty() || done.contains(stack.getItem())) continue;
                Item item = stack.getItem();
                int inRoom = has.getOrDefault(item, 0);
                // Too few in the whole room for a trip, whatever else is true: most kinds, in a storage with many.
                boolean enough = HaulRules.goes(inRoom, stack.getMaxStackSize(), Integer.MAX_VALUE) > 0;
                if (!enough && (!remembers || spills != null)) {
                    done.add(item);
                    continue;
                }
                HaulRules.Belongs belongs = seen.get(item);
                if (belongs == null) seen.put(item, belongs = rules.belongs(stack));
                if (belongs == HaulRules.Belongs.CATEGORY && spills == null) spills = spills(level, room, pos);
                int rank = HaulRules.rank(belongs, false, spills != null && spills);
                double stacks = (double) inRoom / stack.getMaxStackSize() + (rank - 1) * 10_000;
                if (rank == 0 || !enough) done.add(item);
                else if (!isIn(met, stack) && mayBeHauled(level, room, stack)) {
                    if (stack.getMaxStackSize() == 1) done.add(item);
                    else met.add(stack);
                    all.add(new Candidate(pos, stack, inRoom, stacks, belongs == HaulRules.Belongs.CATEGORY));
                }
            }
        }
        // Stable: of two alike the one met first.
        all.sort(Comparator.comparingDouble(Candidate::stacks).reversed());
        Map<Item, Integer> goes = new HashMap<>();
        Map<Item, Optional<StorageBuilding>> goals = new HashMap<>(), mains = new HashMap<>();
        for (Candidate one : all) {
            ItemStack stack = one.stack;
            Item item = stack.getItem();
            int count = goes.computeIfAbsent(item, i -> goes(room, village, level, stack, one.inRoom, null));
            if (count > 0) count = HaulRules.fromOneChest(count, room.countInChest(level, one.pos, stack), stack.getMaxStackSize());
            if (count <= 0) continue;
            ItemStack load = stack.copyWithCount(count);
            // A category's chest that is too full gives to the main room only: another room could be too full tomorrow, and it would never end.
            StorageBuilding goal = one.ofCategory ? mains.computeIfAbsent(item, i -> Optional.ofNullable(inMain(main, level, load))).orElse(null)
                    : goals.computeIfAbsent(item, i -> Optional.ofNullable(goalOf(load, room, main, village, level))).orElse(null);
            if (goal == null) continue;
            Errand best = new Errand(Errand.Kind.HAUL, room, room.primaryContainerPos(level, one.pos), load, null, null, level.getGameTime());
            best.to = goal;
            return best;
        }
        return null;
    }

    /** {@link HaulRules#rank} of this thing in this chest. */
    private static int rank(ServerLevel level, StorageBuilding room, BlockPos pos, ItemStack stack) {
        HaulRules.Belongs belongs = room.belongs(level, pos, stack);
        return HaulRules.rank(belongs, room.isEitherHalfLocked(level, pos), belongs == HaulRules.Belongs.CATEGORY && spills(level, room, pos));
    }

    /** Whether a category's chest is one that gives, which is remembered until it is down to half. */
    private static boolean spills(ServerLevel level, StorageBuilding room, BlockPos pos) {
        GlobalPos chest = GlobalPos.of(level.dimension(), room.primaryContainerPos(level, pos));
        boolean spills = HaulRules.spills(SPILLING.contains(chest), room.fullness(level, pos));
        if (spills) SPILLING.add(chest);
        else SPILLING.remove(chest);
        return spills;
    }

    /** How many go in one trip, as things are now; what other golems are on their way to take is spoken for. */
    private static int goes(StorageBuilding room, VillageManager village, ServerLevel level, ItemStack stack, int inRoom, @Nullable Errand own) {
        int here = 0, anywhere = 0;
        for (Map.Entry<CopperGolemEntity, Errand> one : ACTIVE.entrySet()) {
            Errand errand = one.getValue();
            if (errand == own || errand.took || errand.kind != Errand.Kind.HAUL || !errand.what.is(stack.getItem()) || one.getKey().village() != village
                    || !GolemLoads.get(level.getServer()).carried(one.getKey().getUUID()).isEmpty()) continue;
            anywhere += errand.what.getCount();
            if (errand.from == room) here += errand.what.getCount();
        }
        // What the next clear-out throws away is not worth the way.
        int over = StorageLimits.get(level.getServer()).over(village, level, stack.getItem(), own != null);
        return HaulRules.goes(inRoom - here - over, stack.getMaxStackSize(), notHeldBack(room, village, level, StockReserves.get(level.getServer()), stack) - anywhere);
    }

    /** Asked again with its hands over the chest: settings and other people may have been quicker. 0: leave it. */
    static int stillGoes(Errand errand, VillageManager village, ServerLevel level) {
        StorageBuilding main = MainStorage.of(village, level);
        // The main room never gives, also when it became that a moment ago.
        if (main == null || !MainStorage.isLoaded(level, main) || errand.from == main || !MainStorage.rooms(village).contains(errand.from)
                || rank(level, errand.from, errand.chest, errand.what) == 0) return 0;
        if (errand.from.belongs(level, errand.chest, errand.what) == HaulRules.Belongs.CATEGORY) errand.to = main;
        if (goal(errand, errand.what, village, level) == null) return 0;
        Item item = errand.what.getItem();
        int count = Math.min(errand.what.getCount(), goes(errand.from, village, level, errand.what, errand.from.countItem(level, item), errand));
        return count <= 0 ? 0 : HaulRules.fromOneChest(count, errand.from.countInChest(level, errand.chest, errand.what), errand.what.getMaxStackSize());
    }

    /** Nothing to take after all: that room is left alone for a while, or it would walk there again at once. */
    static void cameForNothing(Errand errand, ServerLevel level) {
        if (errand.kind == Errand.Kind.HAUL && errand.from != null) PASSED_BY.put(errand.from.getItemFrameId(), level.getGameTime() + LOOKS_ABOUT);
    }

    /** The room a load goes to, as things are now; null when nobody takes it. */
    @Nullable
    static StorageBuilding goal(Errand errand, ItemStack load, VillageManager village, ServerLevel level) {
        // What comes from a worker goes to the room he would have gone to himself.
        if (errand.kind == Errand.Kind.COLLECT && errand.to != null && MainStorage.rooms(village).contains(errand.to) && MainStorage.isLoaded(level, errand.to)
                && errand.to.canAccept(level, load)) return errand.to;
        StorageBuilding main = MainStorage.of(village, level);
        if (main == null || !MainStorage.isLoaded(level, main)) return null;
        // On its way to a chest meant for it, and that still is.
        if (errand.to != null && errand.to != main && MainStorage.rooms(village).contains(errand.to) && isMeant(errand.to, level, load, HaulRules.TAKES_TO)) return errand.to;
        return main.canAccept(level, load) ? main : null;
    }

    /** The main room when it has a chest set up for it, else another room that has one, else the main room all the same. */
    @Nullable
    private static StorageBuilding goalOf(ItemStack load, StorageBuilding from, StorageBuilding main, VillageManager village, ServerLevel level) {
        StorageBuilding inMain = inMain(main, level, load);
        if (inMain != null && isMeant(main, level, load, 1)) return main;
        for (StorageBuilding room : MainStorage.rooms(village))
            if (room != main && room != from && level.getGameTime() >= NOT_THERE.getOrDefault(room.getItemFrameId(), 0L) && isMeant(room, level, load, HaulRules.TAKES_TO)) return room;
        return inMain;
    }

    @Nullable
    private static StorageBuilding inMain(StorageBuilding main, ServerLevel level, ItemStack load) {
        MainStorage.Fill there = MainStorage.fill(level, main);
        return HaulRules.hasRoom(there.used(), there.slots()) && main.canAccept(level, load) ? main : null;
    }

    private static boolean isMeant(StorageBuilding room, ServerLevel level, ItemStack load, double fullest) {
        return MainStorage.isLoaded(level, room) && room.chestMeantFor(level, load, fullest, pos -> true) != null;
    }

    /** All food and all tools stay where they are, and whatever is not the village's. */
    private static boolean mayBeHauled(ServerLevel level, StorageBuilding room, ItemStack stack) {
        // With the village's mark: some things it may use are a player's all the same.
        return stack.getMaxStackSize() > 1 && !stack.isDamageableItem() && VillageItemOwnership.mayTrade(stack, room.owner(level)) && !VillageItemOwnership.isVillagerFood(stack)
                && !ToolSelectionHelper.isProfessionTool(stack);
    }

    private static int notHeldBack(StorageBuilding room, VillageManager village, ServerLevel level, StockReserves held, ItemStack stack) {
        Item item = stack.getItem();
        int free = Math.min(held.free(village, level, item), held.villageTotal(village, level, item) - ArcherSupplies.keptForArchers(village, item));
        // Somebody is on the way for this wood.
        if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)) free = Math.min(free, room.freeWood(level, null) - stack.getMaxStackSize());
        return free;
    }
}
