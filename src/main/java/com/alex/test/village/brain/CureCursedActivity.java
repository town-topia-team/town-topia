package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.TollerCure;
import com.alex.test.village.villagers.cleric.behavior.ClericCallOut;
import com.alex.test.village.villagers.cleric.behavior.FightPotions;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Once the Toller is gone, a cleric with a bottle of weakness takes a golden apple out of storage and cures a cursed villager with
 * both, as a player does ({@link TollerCure}). Without the one or the other it leaves them to the players.
 */
public final class CureCursedActivity extends Activity {

    public static final String NAME = "cure_cursed";

    private static final int LOOKS_EVERY = 100, MOST = 20 * 90, WEAKENS_AT = 15, APPLE_AT = 45, DONE_AT = 65;
    private static final double REACHES = 1.7;
    private static final float WALK = 0.55F;
    private static final ItemStack APPLE = new ItemStack(Items.GOLDEN_APPLE);

    /** Cursed ones nobody finds a way to, and clerics who could not get an apple: left alone until then. */
    private static final java.util.Map<NpcEntity, Long> NOT_BEFORE = new java.util.WeakHashMap<>();
    private static final int LATER = 20 * 180;

    private final UUID whom;
    @Nullable private Activity fetch;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos goal;
    private int ticks, near, asksAgain, fails;

    private CureCursedActivity(NpcEntity whom) {
        this.whom = whom.getUUID();
    }

    /** For a cleric: off to the nearest cursed one, or null. */
    @Nullable
    static CureCursedActivity take(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (Math.floorMod(ctx.level().getGameTime() + npc.getId(), LOOKS_EVERY) != 0 || npc.isSleeping() || TollerRaid.isOn(ctx.mgr())
                || isPutOff(npc) || FightPotions.weakness(npc) <= 0 || !ClericCallOut.healthy(npc, false)) return null;
        NpcEntity best = null;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity one = model.puppet();
            if (one == null || one == npc || !isWaiting(one) || isPutOff(one) || one.level() != npc.level() || isSomebodyGoing(ctx, one)) continue;
            if (best == null || one.distanceToSqr(npc) < best.distanceToSqr(npc)) best = one;
        }
        return best != null && (hasApple(npc) || isInStorage(ctx)) ? new CureCursedActivity(best) : null;
    }

    /** Whether a bottle of weakness would cure somebody now: one of the Cursed waits, and there is an apple for them. */
    public static boolean isAskedFor(Context ctx) {
        if (TollerRaid.isOn(ctx.mgr())) return false;
        boolean waits = false;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity one = model.puppet();
            if (one != null && isWaiting(one) && !isPutOff(one)) waits = true;
        }
        return waits && (hasApple(ctx.npc()) || isInStorage(ctx));
    }

    private static boolean isPutOff(NpcEntity npc) {
        Long until = NOT_BEFORE.get(npc);
        return until != null && npc.level().getGameTime() < until;
    }

    private static Status putsOff(NpcEntity npc) {
        NOT_BEFORE.put(npc, npc.level().getGameTime() + LATER);
        return Status.DONE;
    }

    private static boolean isWaiting(NpcEntity one) {
        return one.isAlive() && one.isCursed() && !one.curse().isCuring() && one.knockedDown() == null && !one.isOnTrip();
    }

    private static boolean isSomebodyGoing(Context ctx, NpcEntity one) {
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            if (model.brain() != null && model.brain().currentActivity() instanceof CureCursedActivity going && going.whom.equals(one.getUUID())) return true;
        }
        return false;
    }

    private static boolean hasApple(NpcEntity npc) {
        return apple(npc) >= 0;
    }

    private static int apple(NpcEntity npc) {
        ItemStack[] slots = npc.getInventory().getSlots();
        for (int slot = 0; slot < slots.length; slot++) if (slots[slot] != null && slots[slot].is(Items.GOLDEN_APPLE) && npc.getInventory().mayUseAsMaterial(slots[slot])) return slot;
        return -1;
    }

    private static boolean isInStorage(Context ctx) {
        for (Building one : ctx.mgr().getBuildings()) {
            if (one instanceof StorageBuilding storage && storage.isValid() && !storage.findChestsWithItem(ctx.level(), APPLE).isEmpty()) return true;
        }
        return false;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    protected void start(Context ctx) {
        ctx.npc().standUpFromChair();
        ctx.model().stopMoving();
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        // On its way for so long and not there: somebody else first.
        if (++ticks > MOST) return near == 0 && ctx.level().getEntity(whom) instanceof NpcEntity far ? putsOff(far) : Status.DONE;
        if (TollerRaid.isOn(ctx.mgr()) || !ClericCallOut.healthy(npc, false)
                || !(ctx.level().getEntity(whom) instanceof NpcEntity one) || !one.isAlive() || !one.isCursed() || near == 0 && !isWaiting(one)) return Status.DONE;
        if (!hasApple(npc) && near < APPLE_AT) {
            if (fetch == null) fetch = FetchFromStorageActivity.forItem(APPLE, 1, "fetch_golden_apple");
            Status how = fetch.tickOuter(ctx);
            if (how == Status.RUNNING) return Status.RUNNING;
            fetch.stop(ctx);
            fetch = null;
            return hasApple(npc) ? Status.RUNNING : putsOff(npc);
        }
        if (near == 0 && !isBeside(npc, one)) return goes(ctx, one);
        stopMove(ctx);
        npc.getNavigation().stop();
        GuardCombatRules.face(npc, one.getEyePosition());
        near++;
        if (near == WEAKENS_AT) {
            if (!FightPotions.takeWeakness(npc, ctx.level().getGameTime())) return Status.DONE;
            npc.swing(InteractionHand.MAIN_HAND);
            one.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 20 * 90));
            ctx.level().playSound(null, one.getX(), one.getEyeY(), one.getZ(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.NEUTRAL, 0.8F, 1.0F);
            ctx.level().sendParticles(ParticleTypes.EFFECT, one.getX(), one.getY() + 1.4, one.getZ(), 16, 0.35, 0.4, 0.35, 0.05);
        } else if (near == APPLE_AT) {
            int slot = apple(npc);
            if (slot < 0 || !TollerCure.begin(one)) return Status.DONE;
            npc.getInventory().reduceSlot(slot, 1);
            npc.swing(InteractionHand.MAIN_HAND);
            ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " CLERIC gave " + one.getName().getString() + " a golden apple against the curse");
        }
        return near < DONE_AT ? Status.RUNNING : Status.DONE;
    }

    private static boolean isBeside(NpcEntity npc, NpcEntity one) {
        return one.position().subtract(npc.position()).horizontalDistance() <= REACHES && Math.abs(one.getY() - npc.getY()) <= 1.5;
    }

    private Status goes(Context ctx, NpcEntity one) {
        // A way counts as walked two blocks before its end: the last steps go straight to it.
        if (TollerGuardActivity.goesStraight(ctx, one.position(), WALK)) {
            stopMove(ctx);
            return Status.RUNNING;
        }
        if (move == null && ticks < asksAgain) return Status.RUNNING;
        if (move == null || goal == null || goal.distSqr(one.blockPosition()) > 2) {
            if (move != null) move.stop(ctx);
            goal = one.blockPosition();
            move = new MoveActivity(goal, WALK, true, true);
        }
        if (move.tickOuter(ctx) != Status.RUNNING) {
            stopMove(ctx);
            asksAgain = ticks + 20;
            // No way to it: somebody else, or a player, another time.
            if (++fails > 8) return putsOff(one);
        }
        return Status.RUNNING;
    }

    private void stopMove(Context ctx) {
        if (move == null) return;
        move.stop(ctx);
        move = null;
        goal = null;
    }

    @Override
    public void stop(Context ctx) {
        if (ctx.npc() == null) return;
        if (fetch != null) fetch.stop(ctx);
        fetch = null;
        stopMove(ctx);
    }
}
