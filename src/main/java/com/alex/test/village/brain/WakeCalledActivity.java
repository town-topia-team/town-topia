package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.villagers.cleric.behavior.ClericCallOut;
import com.alex.test.village.villagers.guard.behavior.combat.GuardCombatRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;

import javax.annotation.Nullable;
import java.util.UUID;

/** A cleric goes to the nearest villager the Toller has called and wakes it with a touch, as a player does. Whoever lies on the ground comes first. */
public final class WakeCalledActivity extends Activity {

    public static final String NAME = "wake_called";

    private static final double FAR = 40, REACHES = 1.7;
    /** The touch takes a second. */
    private static final int TOUCH = 20, LOOKS_EVERY = 10, MOST = 20 * 30;
    private static final float RUN = 0.7F;

    private final UUID whom;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos goal;
    private int touched, ticks, asksAgain;

    private WakeCalledActivity(NpcEntity whom) {
        this.whom = whom.getUUID();
    }

    /** For a cleric: off to the nearest of them, or null. */
    @Nullable
    static WakeCalledActivity take(Context ctx, boolean hiding) {
        NpcEntity npc = ctx.npc();
        Toller toller = TollerRaid.tollerOf(ctx.mgr());
        if (toller == null || toller.level() != ctx.level() || Math.floorMod(ctx.level().getGameTime() + npc.getId(), LOOKS_EVERY) != 0
                || npc.isSleeping() || !ClericCallOut.fieldMedic(npc) || !ClericCallOut.healthy(npc, hiding)) return null;
        NpcEntity best = null;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity one = model.puppet();
            if (one == null || one == npc || !one.isAlive()) continue;
            // Somebody to tend comes first; one of the Cursed is nobody's patient.
            if (one.knockedDown() != null) {
                if (one.isCursed()) continue;
                return null;
            }
            if (isAsleepToTheWorld(model, toller) && !isSomebodyGoing(ctx, one) && one.distanceToSqr(npc) < (best == null ? FAR * FAR : best.distanceToSqr(npc))) best = one;
        }
        return best == null ? null : new WakeCalledActivity(best);
    }

    private static boolean isAsleepToTheWorld(@Nullable VillagerModel model, Toller toller) {
        CalledActivity called = model == null || model.brain() == null ? null : model.brain().called();
        return called != null && called.isCalledBy(toller) && called.isAsleep();
    }

    private static boolean isSomebodyGoing(Context ctx, NpcEntity one) {
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            if (model.brain() != null && model.brain().currentActivity() instanceof WakeCalledActivity going && going.whom.equals(one.getUUID())) return true;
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
        Toller toller = TollerRaid.tollerOf(ctx.mgr());
        if (toller == null || ++ticks > MOST || !ClericCallOut.healthy(npc, false) || !(ctx.level().getEntity(whom) instanceof NpcEntity one)) return Status.DONE;
        VillagerModel model = ctx.mgr().getModel(one.getNpcId());
        if (!isAsleepToTheWorld(model, toller)) return Status.DONE;
        if (one.position().subtract(npc.position()).horizontalDistance() > REACHES || Math.abs(one.getY() - npc.getY()) > 1.5) {
            touched = 0;
            // A way counts as walked two blocks before its end: the last steps go straight to it.
            if (TollerGuardActivity.goesStraight(ctx, one.position(), RUN)) {
                stopMove(ctx);
                npc.setRunning(true);
                return Status.RUNNING;
            }
            if (move == null && ticks < asksAgain) return Status.RUNNING;
            if (move == null || goal == null || goal.distSqr(one.blockPosition()) > 2) {
                if (move != null) move.stop(ctx);
                goal = one.blockPosition();
                move = new MoveActivity(goal, RUN, true, true);
            }
            npc.setRunning(true);
            if (move.tickOuter(ctx) != Status.RUNNING) {
                stopMove(ctx);
                asksAgain = ticks + LOOKS_EVERY;
            }
            return Status.RUNNING;
        }
        stopMove(ctx);
        npc.setRunning(false);
        npc.getNavigation().stop();
        GuardCombatRules.face(npc, one.getEyePosition());
        if (touched++ % 7 == 0) npc.swing(InteractionHand.MAIN_HAND);
        if (touched < TOUCH) return Status.RUNNING;
        model.brain().called().wake();
        return Status.DONE;
    }

    private void stopMove(Context ctx) {
        if (move == null) return;
        move.stop(ctx);
        ctx.npc().setRunning(false);
        move = null;
        goal = null;
    }

    @Override
    public void stop(Context ctx) {
        if (ctx.npc() == null) return;
        stopMove(ctx);
        ctx.npc().setRunning(false);
    }
}
