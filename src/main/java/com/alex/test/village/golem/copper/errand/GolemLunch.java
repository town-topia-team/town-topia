package com.alex.test.village.golem.copper.errand;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ChestActivity;
import com.alex.test.village.brain.GoHomeActivity;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.supplies.ProfessionSupplyRules;
import com.alex.test.village.villagers.supplies.StorageSupplyRestocker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lunch for somebody far from storage (release G, 12-30): who gets some and what. Nobody stands and waits for it: he works on. One kind a trip, never more than he would
 * have taken himself ({@link StorageSupplyRestocker#lunches}). The trip itself is {@link CopperErrandGoal}'s.
 */
public final class GolemLunch {

    /** Blocks to the nearest storage door from which it is worth a golem's way. */
    private static final int FAR = 24;
    /** Ticks: until somebody is brought more, until somebody nothing was found for is looked at again, and after a trip that failed. */
    private static final int AGAIN = 2400, LOOKS_ABOUT = 1200, LET_BE = 2400;
    /** He works on with empty pockets while one is on its way, but not for longer than this. */
    private static final int WORKS_ON = 1200;
    /** Fewer are no trip, unless he has nothing at all. */
    private static final int FEWEST = 2;

    private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>(), FAILED = new HashMap<>();

    private GolemLunch() {}

    static void forgetAll() {
        NOT_BEFORE.clear();
        FAILED.clear();
    }

    static void failed(NpcEntity npc) { FAILED.put(npc.getNpcId(), npc.level().getGameTime() + LET_BE); }

    private static boolean hasFailed(NpcEntity npc) { return npc.level().getGameTime() < FAILED.getOrDefault(npc.getNpcId(), 0L); }

    @Nullable
    private static Map.Entry<CopperGolemEntity, Errand> bringing(NpcEntity npc) {
        for (Map.Entry<CopperGolemEntity, Errand> one : GolemErrands.all())
            if (one.getValue().kind == Errand.Kind.MEAL && !one.getValue().off && one.getValue().who == npc) return one;
        return null;
    }

    /** Somebody else need not bring him any. */
    public static boolean isOnItsWay(NpcEntity npc) { return bringing(npc) != null; }

    // ---- those who ask ----------------------------------------------------------------------------------------------

    /** With empty pockets and about to go for food: true when a golem brings some, and as long as it is on its way; he works on meanwhile. */
    public static boolean isComing(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!WalkFeel.golemLunch || npc == null || ctx.mgr() == null || !ctx.level().isDay()) return false;
        Map.Entry<CopperGolemEntity, Errand> on = bringing(npc);
        if (on != null) {
            boolean comes = GolemErrands.canCome(on.getKey()) && ctx.level().getGameTime() - on.getValue().since < WORKS_ON;
            // He goes by himself now.
            if (!comes) on.getValue().off = true;
            return comes;
        }
        if (hasFailed(npc) || !isFar(ctx) || GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level())) return false;
        CopperGolemEntity golem = GolemErrands.nearestFree(ctx);
        if (golem == null || !GolemErrands.canBeVisited(golem, npc)) return false;
        Errand errand = lunchFor(ctx, 1);
        if (errand == null) return false;
        double way = Math.sqrt(golem.blockPosition().distSqr(errand.chest)) + Math.sqrt(errand.chest.distSqr(npc.blockPosition()));
        if (HaulRules.takes(way, golem.errandPace(true)) > WORKS_ON) return false;
        GolemErrands.begin(golem, errand);
        return true;
    }

    // ---- a golem looks round ------------------------------------------------------------------------------------------

    /** For whoever has the least left; null when nobody needs any. */
    @Nullable
    static Errand next(CopperGolemEntity golem, VillageManager village, ServerLevel level) {
        if (!WalkFeel.golemLunch || !level.isDay()) return null;
        Activity.Context hungriest = null;
        int least = ProfessionSupplyRules.FOOD_RESERVE_LOW + 1;
        long now = level.getGameTime();
        for (UUID id : village.getVillagerIds()) {
            if (now < NOT_BEFORE.getOrDefault(id, 0L)) continue;
            VillagerModel model = village.getModel(id);
            NpcEntity npc = model == null ? null : model.puppet();
            if (npc == null || npc.level() != level || hasFailed(npc) || !GolemErrands.canBeVisited(golem, npc) || bringing(npc) != null) continue;
            Activity.Context ctx = GolemErrands.contextOf(village, level, npc);
            // On his way to a chest already, or home.
            if (ctx == null || model.brain().currentActivity() instanceof ChestActivity || model.brain().currentActivity() instanceof GoHomeActivity) continue;
            int carried = StorageSupplyRestocker.countCarriedFood(ctx);
            if (carried >= least || !isFar(ctx)) continue;
            least = carried;
            hungriest = ctx;
        }
        if (hungriest == null) return null;
        Errand errand = lunchFor(hungriest, least == 0 ? 1 : FEWEST);
        NOT_BEFORE.put(hungriest.npc().getNpcId(), now + (errand == null ? LOOKS_ABOUT : AGAIN));
        return errand;
    }

    private static boolean isFar(Activity.Context ctx) {
        for (StorageBuilding room : MainStorage.rooms(ctx.mgr())) if (room.getDoorPos().distSqr(ctx.npc().blockPosition()) < FAR * FAR) return false;
        return true;
    }

    /** Out of the nearest room that has something he may have. */
    @Nullable
    private static Errand lunchFor(Activity.Context ctx, int fewest) {
        List<StorageBuilding> rooms = new ArrayList<>(MainStorage.rooms(ctx.mgr()));
        rooms.removeIf(room -> !MainStorage.isLoaded(ctx.level(), room));
        rooms.sort(Comparator.comparingDouble(room -> room.getDoorPos().distSqr(ctx.npc().blockPosition())));
        for (StorageBuilding room : rooms) for (ItemStack wanted : StorageSupplyRestocker.lunches(ctx, room)) {
            Errand errand = from(ctx, room, wanted, fewest);
            if (errand != null) return errand;
        }
        return null;
    }

    @Nullable
    private static Errand from(Activity.Context ctx, StorageBuilding room, ItemStack wanted, int fewest) {
        ServerLevel level = ctx.level();
        NpcEntity npc = ctx.npc();
        for (BlockPos pos : room.getFunctionalBlocks()) {
            StorageInventory chest = StorageContainers.inventory(level, pos);
            // Locked or set to Nothing it is the player's own.
            if (chest == null || room.isEitherHalfLocked(level, pos)) continue;
            StorageBuilding.ChestRules rules = null;
            for (int slot = 0; slot < chest.size(); slot++) {
                ItemStack stack = chest.peek(slot);
                if (!stack.is(wanted.getItem()) || !room.mayUse(level, stack) || VillageItemOwnership.villagerFood(stack, npc) == null) continue;
                if (rules == null) rules = room.chestRules(level, pos);
                if (rules.belongs(stack) == HaulRules.Belongs.OWN) continue;
                int count = Math.min(Math.min(wanted.getCount(), stack.getMaxStackSize()), room.countInChest(level, pos, stack));
                count = Math.min(count, npc.getInventory().capacityFor(stack.copyWithCount(count)));
                if (count < Math.min(fewest, stack.getMaxStackSize())) continue;
                return new Errand(Errand.Kind.MEAL, room, room.primaryContainerPos(level, pos), stack.copyWithCount(count), npc, null, level.getGameTime());
            }
        }
        return null;
    }

    // ---- on the way -----------------------------------------------------------------------------------------------------

    /** Still low; he may have been to storage or found something meanwhile. */
    static boolean isWanted(Activity.Context ctx) { return StorageSupplyRestocker.countCarriedFood(ctx) <= ProfessionSupplyRules.FOOD_RESERVE_LOW; }

    /** Asked again with its hands over the chest: how many of it he may have now. */
    static int stillGoes(Errand errand, Activity.Context ctx) {
        if (!isWanted(ctx) || errand.from.isEitherHalfLocked(ctx.level(), errand.chest) || errand.from.belongs(ctx.level(), errand.chest, errand.what) == HaulRules.Belongs.OWN) return 0;
        for (ItemStack wanted : StorageSupplyRestocker.lunches(ctx, errand.from)) if (wanted.is(errand.what.getItem())) return Math.min(wanted.getCount(), errand.what.getCount());
        return 0;
    }
}
