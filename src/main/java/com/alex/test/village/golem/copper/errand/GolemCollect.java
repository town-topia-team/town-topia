package com.alex.test.village.golem.copper.errand;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.golem.GolemLogs;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.FarmerBalance;
import com.alex.test.village.villagers.lumberjack.LumberjackBalance;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Goods from a Farmer, Lumberjack or Miner far from storage, whose bag is getting full (release G, 12-30): he goes on working. Only what he would put away
 * himself ({@link DepositActivity#keptPerSlot}), into a room that takes it, and written down as if he had brought it ({@link DepositActivity#banked}).
 */
public final class GolemCollect {

    /** Ticks after a trip that failed: he brings it himself, as before. */
    private static final int LET_BE = 6000;
    /** A miner's load worth a walk ({@code MinerActivity.WORTH_BANKING}). */
    private static final int MINERS_LOAD = 64;
    /** Empty slots he needs to go on past his usual load. */
    private static final int ROOM = 4;

    private static final Map<UUID, Long> FAILED = new HashMap<>();

    private GolemCollect() {}

    static void forgetAll() {
        FAILED.clear();
        FETCHED.clear();
    }

    /** What somebody got out of storage to work with (seeds, cane, scraps for the composter): no golem carries that back for a while. */
    private static final Map<UUID, Map<Item, Long>> FETCHED = new HashMap<>();
    private static final int WORKS_WITH_IT = 6000;

    public static void fetched(UUID villager, Item item, long now) {
        Map<Item, Long> his = FETCHED.computeIfAbsent(villager, id -> new HashMap<>());
        his.values().removeIf(until -> now >= until);
        his.put(item, now + WORKS_WITH_IT);
    }

    private static boolean isForHisWork(Activity.Context ctx, ItemStack stack) {
        Map<Item, Long> his = FETCHED.get(ctx.npc().getNpcId());
        return his != null && ctx.level().getGameTime() < his.getOrDefault(stack.getItem(), 0L);
    }

    /** How much of what he carries a golem could take off him. */
    private static int spare(Activity.Context ctx) {
        int count = 0;
        for (ItemStack stack : DepositActivity.depositableStacks(ctx)) if (!isForHisWork(ctx, stack)) count += stack.getCount();
        return count;
    }

    static void failed(NpcEntity npc) { FAILED.put(npc.getNpcId(), npc.level().getGameTime() + LET_BE); }

    /** The one with the fullest bag; null when nobody needs it. */
    @Nullable
    static Errand next(CopperGolemEntity golem, VillageManager village, ServerLevel level) {
        if (!WalkFeel.golemCollect || !level.isDay()) return null;
        List<Fullness> all = new ArrayList<>();
        for (UUID id : village.getVillagerIds()) {
            VillagerModel model = village.getModel(id);
            NpcEntity npc = model == null ? null : model.puppet();
            if (npc == null || npc.level() != level || limit(model, npc.getProfession()) == 0 || level.getGameTime() < FAILED.getOrDefault(id, 0L)
                    || !GolemErrands.canBeVisited(golem, npc) || isCollecting(npc)) continue;
            Activity.Context ctx = GolemErrands.contextOf(village, level, npc);
            if (ctx == null || !isAtWork(ctx) || !isFar(ctx)) continue;
            int carried = spare(ctx), limit = limit(model, npc.getProfession());
            if (CollectRules.isFullEnough(carried, limit)) all.add(new Fullness(ctx, (double) carried / limit));
        }
        all.sort(Comparator.comparingDouble(Fullness::share).reversed());
        for (Fullness one : all) {
            ItemStack load = load(one.ctx);
            StorageBuilding room = load.isEmpty() ? null : roomFor(one.ctx, load);
            if (room == null) continue;
            Errand errand = new Errand(Errand.Kind.COLLECT, null, null, load, one.ctx.npc(), null, level.getGameTime());
            errand.to = room;
            return errand;
        }
        return null;
    }

    private record Fullness(Activity.Context ctx, double share) {}

    private static boolean isCollecting(NpcEntity npc) {
        for (Map.Entry<CopperGolemEntity, Errand> one : GolemErrands.all())
            if (one.getValue().kind == Errand.Kind.COLLECT && one.getValue().who == npc && !one.getValue().took && !one.getValue().off && GolemErrands.canCome(one.getKey())) return true;
        return false;
    }

    /** How much he carries before he walks to storage himself: twice as much while a golem is on its way to him, if his pack has room for it. */
    public static int carryLimit(NpcEntity npc, int usual) {
        if (!WalkFeel.golemCollect || !isCollecting(npc)) return usual;
        int free = 0;
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) if (npc.getInventory().getSlot(slot).isEmpty()) free++;
        return free >= ROOM ? usual * 2 : usual;
    }

    /** How much he carries before he walks to storage, 0 for a job nobody collects from. */
    private static int limit(VillagerModel model, Profession job) {
        return switch (job) {
            case FARMER -> FarmerBalance.carryItems(model.brain().farmerSkillLevel());
            case LUMBERJACK -> LumberjackBalance.carryLogs(model.brain().lumberjackSkillLevel());
            case MINER -> MINERS_LOAD;
            default -> 0;
        };
    }

    /** Not when he is on his way to storage himself, nor with an iron golem that carries for him. */
    private static boolean isAtWork(Activity.Context ctx) {
        return ctx.brain().currentActivity() instanceof WorkActivity work && !work.isBringingToStorage()
                && !GolemLogs.isHelped(ctx.model().npcId, ctx.level().getGameTime());
    }

    private static boolean isFar(Activity.Context ctx) {
        for (StorageBuilding room : MainStorage.rooms(ctx.mgr()))
            if (room.getDoorPos().distSqr(ctx.npc().blockPosition()) < CollectRules.FAR * CollectRules.FAR) return false;
        return true;
    }

    /** Whether the golem still has something to come for. */
    static boolean isWanted(Activity.Context ctx) {
        return isAtWork(ctx) && CollectRules.isFullEnough(spare(ctx), limit(ctx.model(), ctx.npc().getProfession()));
    }

    /** What it takes from him now: his largest pile, a stack at most; empty for no trip. */
    static ItemStack load(Activity.Context ctx) {
        List<ItemStack> piles = new ArrayList<>();
        for (ItemStack stack : DepositActivity.depositableStacks(ctx)) {
            if (isForHisWork(ctx, stack)) continue;
            // He makes torches of these down there.
            if (ctx.npc().getProfession() == Profession.MINER && (stack.is(ItemTags.COALS) || stack.is(Items.STICK))) continue;
            ItemStack same = null;
            for (ItemStack pile : piles) if (ItemStack.isSameItemSameComponents(pile, stack)) same = pile;
            if (same == null) piles.add(stack.copy());
            else same.grow(stack.getCount());
        }
        ItemStack best = ItemStack.EMPTY;
        for (ItemStack pile : piles) if (pile.getCount() > best.getCount() || best.isEmpty()) best = pile;
        return best.isEmpty() ? best : best.copyWithCount(CollectRules.goes(best.getCount(), best.getMaxStackSize()));
    }

    /** The nearest room to him that takes it, as for a trip of his own. */
    @Nullable
    static StorageBuilding roomFor(Activity.Context ctx, ItemStack load) {
        StorageBuilding best = null;
        for (StorageBuilding room : MainStorage.rooms(ctx.mgr())) {
            if (!MainStorage.isLoaded(ctx.level(), room) || !room.canAccept(ctx.level(), load)) continue;
            if (best == null || room.getDoorPos().distSqr(ctx.npc().blockPosition()) < best.getDoorPos().distSqr(ctx.npc().blockPosition())) best = room;
        }
        return best;
    }

    /** The golem has put away what came out of his pack. */
    static void banked(VillageManager village, ServerLevel level, UUID worker, Item item, int count) {
        VillagerModel model = village.getModel(worker);
        NpcEntity npc = model == null ? null : model.puppet();
        Activity.Context ctx = npc == null ? null : GolemErrands.contextOf(village, level, npc);
        if (ctx != null) DepositActivity.banked(ctx, item, count);
    }

    /** Out of his pack into its hands: only what he need not keep, as things are at this moment. How many it was. */
    static int handsOver(Activity.Context ctx, ItemStack load) {
        InventoryManager pack = ctx.npc().getInventory();
        int[] kept = DepositActivity.keptPerSlot(ctx);
        int got = 0;
        for (int slot = 0; slot < InventoryManager.SIZE && got < load.getCount(); slot++) {
            ItemStack stack = pack.getSlot(slot);
            if (!ItemStack.isSameItemSameComponents(stack, load)) continue;
            int more = Math.min(load.getCount() - got, stack.getCount() - kept[slot]);
            if (more > 0 && pack.reduceSlot(slot, more)) got += more;
        }
        return got;
    }
}
