package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrderRules;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tools.GetToolActivity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The one brew a cleric makes for a player's order ({@link PotionOrders}): fetching what goes in, brewing it, carrying
 * three bottles to the Infirmary's shelf. Kept as a note in its satchel and saved with it, like {@link ClericGoods}:
 * bottles in the pack would be banked with the village's things. What it brews for the next fight ({@link FightPotions}) goes the same way, but for the shelf. A brew once fetched for is finished, also when the
 * order is gone meanwhile: the bottles are the player's.
 */
final class OrderWork {

    /** How far it is; the order is saved, add new ones at the end. */
    enum Stage { FETCHING, GOODS, BREWING, BOTTLES }

    record Job(UUID order, PotionKind kind, String forWhom, Stage stage, long since) {}

    private static final String TAG = "ClericOrder";
    /** A trip to storage takes this long at most: an older one was broken off. */
    private static final int TRIP_TICKS = 2400;
    /** Nothing to do for the orders, or no way to it: looked at again after this long. */
    private static final int LOOK_TICKS = 100;
    static final int REST_TICKS = 1200;

    /** When each cleric looks at the orders again. In memory only. */
    private static final Map<UUID, Long> REST = new HashMap<>();
    /** Orders nobody could fetch the goods for, and until when: the others would wait behind them for good. In memory only. */
    private static final Map<UUID, Long> PASSED_OVER = new HashMap<>();
    private static final int PASS_OVER_TICKS = REST_TICKS * 4;

    private OrderWork() {}

    // =========================================================================
    // The note
    // =========================================================================

    @Nullable
    static Job of(NpcEntity cleric) {
        CompoundTag data = cleric.getBrainData();
        if (!data.contains(TAG)) return null;
        CompoundTag note = data.getCompound(TAG);
        PotionKind kind = PotionKind.byId(note.getString("kind"));
        int stage = note.getInt("stage");
        if (kind == null || !note.hasUUID("order") || stage < 0 || stage >= Stage.values().length) return null;
        return new Job(note.getUUID("order"), kind, note.getString("for"), Stage.values()[stage], note.getLong("since"));
    }

    static boolean isAt(NpcEntity cleric, Stage stage) {
        Job job = of(cleric);
        return job != null && job.stage() == stage;
    }

    static void note(NpcEntity cleric, UUID order, PotionKind kind, String forWhom, Stage stage) {
        CompoundTag note = new CompoundTag();
        note.putUUID("order", order);
        note.putString("kind", kind.potion);
        note.putString("for", forWhom);
        note.putInt("stage", stage.ordinal());
        note.putLong("since", cleric.level().getGameTime());
        cleric.getBrainData().put(TAG, note);
    }

    static void advance(NpcEntity cleric, Stage stage) {
        Job job = of(cleric);
        if (job != null) note(cleric, job.order(), job.kind(), job.forWhom(), stage);
    }

    static void clear(NpcEntity cleric) {
        cleric.getBrainData().remove(TAG);
    }

    /** What came from storage into the satchel; false, and the job is off, when it is not a whole pair. What is left in the pack is banked again. */
    static boolean packAway(NpcEntity cleric) {
        Job job = of(cleric);
        if (job == null || job.stage() != Stage.FETCHING) return false;
        var pack = cleric.getInventory();
        var beside = PotionOrders.ingredient(job.kind());
        if (ClericGoods.count(pack, Items.NETHER_WART) < 1 || ClericGoods.count(pack, beside) < 1) {
            clear(cleric);
            return false;
        }
        ClericGoods.remove(pack, Items.NETHER_WART, 1);
        ClericGoods.remove(pack, beside, 1);
        advance(cleric, Stage.GOODS);
        return true;
    }

    // =========================================================================
    // Which order next
    // =========================================================================

    /** Bottles of the order in the clerics' hands: fetched for, brewing, or on the way to the shelf. */
    static int inWork(VillageManager village, UUID order, long now) {
        int bottles = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.getProfession() != Profession.CLERIC) continue;
            Job job = of(npc);
            if (job == null || !job.order().equals(order)) continue;
            if (isLeftLying(npc, job, now)) continue;
            bottles += PotionOrderRules.BATCH;
        }
        return bottles;
    }

    /** A trip to storage that was broken off without a word (the world closed, say). */
    static boolean isStale(Job job, long now) {
        return job.stage() == Stage.FETCHING && (now < job.since() || now - job.since() > TRIP_TICKS);
    }

    /**
     * Nothing comes of this one: a stale trip, or the player told the cleric to work or brew no more and it was called
     * away before it was done. Another may take the order. A brew it stands at it still finishes, and finished bottles
     * it still puts on the shelf while it works.
     */
    static boolean isLeftLying(NpcEntity cleric, Job job, long now) {
        if (isStale(job, now)) return true;
        if (now - job.since() <= TRIP_TICKS || InfirmaryReport.mayBrew(cleric)) return false;
        return job.stage() != Stage.BOTTLES || !ClericCare.settings(cleric).getBool(ClericSettingsSchema.WORK_ENABLED);
    }

    /** Its own satchel comes first. */
    static boolean isBusyWithOwn(NpcEntity cleric, int level) {
        return PotionOrderRules.ownBeltFirst(ClericBottles.left(cleric, level), ClericBalance.bottles(level));
    }

    /** Whether there is anything it can do for the orders now: bottles to put away, goods to brew, or an order to begin. */
    static boolean isWanted(Activity.Context ctx, int level) {
        if (isResting(ctx)) return false;
        giveUpShelf(ctx);
        boolean wanted = bottlesFor(ctx) != null || !isBusyWithOwn(ctx.npc(), level) && (isAt(ctx.npc(), Stage.GOODS) || next(ctx, level) != null
                || hasNoJob(ctx.npc()) && (FightPotions.wantsStrength(ctx, level) || FightPotions.wantsWeakness(ctx, level)));
        if (!wanted) rest(ctx, LOOK_TICKS);
        return wanted;
    }

    /** Finished bottles and a shelf with room for them. */
    static boolean wantsShelf(Activity.Context ctx) {
        if (!isAt(ctx.npc(), Stage.BOTTLES) || isResting(ctx)) return false;
        giveUpShelf(ctx);
        boolean wanted = bottlesFor(ctx) != null;
        if (!wanted) rest(ctx, LOOK_TICKS);
        return wanted;
    }

    /** The Infirmary is gone: it sets the finished bottles down where it stands, for the player to pick up, and is free for other work. */
    private static void giveUpShelf(Activity.Context ctx) {
        NpcEntity cleric = ctx.npc();
        Job job = of(cleric);
        if (job == null || job.stage() != Stage.BOTTLES || Math.abs(ctx.level().getGameTime() - job.since()) < TRIP_TICKS) return;
        for (var building : ctx.mgr().getBuildings()) if (building instanceof InfirmaryBuilding) return;
        // Just not put back yet after a world load, or its land is not loaded: it is still there.
        if (ctx.mgr().isInfirmaryOutOfSight()) return;
        clear(cleric);
        for (var bottle : PotionOrders.bottles(job.order(), job.kind(), job.forWhom())) {
            // Its pack takes only what is the village's own. They wait there until somebody comes.
            ItemEntity down = new ItemEntity(ctx.level(), cleric.getX(), cleric.getY() + 0.5, cleric.getZ(), bottle);
            down.setUnlimitedLifetime();
            ctx.level().addFreshEntity(down);
        }
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC has no Infirmary left; sets down 3x " + job.kind().potion);
    }

    /** A trip to storage that came to nothing leaves its note behind; anything further is a job. */
    static boolean hasNoJob(NpcEntity cleric) {
        Job job = of(cleric);
        return job == null || job.stage() == Stage.FETCHING;
    }

    /** The shelf its finished bottles go to, or null: none are finished, or no shelf has room. */
    @Nullable
    static OrderShelf bottlesFor(Activity.Context ctx) {
        return isAt(ctx.npc(), Stage.BOTTLES) ? OrderShelf.nearest(ctx) : null;
    }

    /** The oldest order it can brew for now, or null. */
    @Nullable
    static PotionOrders.Order next(Activity.Context ctx, int level) {
        Job job = of(ctx.npc());
        if (job != null && job.stage() != Stage.FETCHING) return null;
        VillageManager village = ctx.mgr();
        long now = ctx.level().getGameTime();
        var orders = PotionOrders.get(ctx.level().getServer()).orders(village.getVillageId());
        if (orders.isEmpty() || !OrderShelf.anyRoom(village, ctx.level())) return null;
        for (PotionOrders.Order order : orders) {
            if (order.kind.level > level || order.brews(0) <= 0 || isPassedOver(order.id, now)) continue;
            // Its own trip that came to nothing is no brew in work.
            int inWork = inWork(village, order.id, now) - (job != null && job.order().equals(order.id) && !isStale(job, now) ? PotionOrderRules.BATCH : 0);
            if (order.brews(Math.max(0, inWork)) <= 0) continue;
            if (GetToolActivity.canAcquire(ctx, GetBrewingGoodsActivity.forOrder(order.kind))) return order;
        }
        return null;
    }

    static void passOver(Activity.Context ctx, UUID order) {
        long now = ctx.level().getGameTime();
        PASSED_OVER.values().removeIf(until -> until <= now);
        PASSED_OVER.put(order, now + PASS_OVER_TICKS);
    }

    private static boolean isPassedOver(UUID order, long now) {
        Long until = PASSED_OVER.get(order);
        return until != null && until > now && until - now <= PASS_OVER_TICKS;
    }

    static void rest(Activity.Context ctx, int ticks) {
        REST.put(ctx.npc().getUUID(), ctx.level().getGameTime() + ticks);
    }

    static boolean isResting(Activity.Context ctx) {
        Long until = REST.get(ctx.npc().getUUID());
        long now = ctx.level().getGameTime();
        return until != null && until > now && until - now <= REST_TICKS;
    }
}
