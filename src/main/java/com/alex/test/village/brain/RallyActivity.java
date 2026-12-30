package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.raid.toller.TollerGuards;
import com.alex.test.village.raid.toller.HandBellItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/** A player rang the village's hand bell ({@link HandBellItem}): this defender runs to that player and stays a moment. A monster near it comes first, as always. */
public final class RallyActivity extends Activity {

    public static final String NAME = "rally";

    private static final int MOST = 30 * 20, STAYS = 8 * 20;
    private static final double NEAR = 3.5, FOLLOWS = 5;
    private static final float RUN = 0.75F;

    private final UUID caller;
    @Nullable private MoveActivity move;
    private BlockPos to = BlockPos.ZERO;
    private int ticks, stood;
    private static final int STRUCK_LATELY = 60;

    private RallyActivity(UUID caller) {
        this.caller = caller;
    }

    /** Sends every defender who can come; how many that were. */
    public static int call(VillageManager village, ServerPlayer player) {
        int sent = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || model.brain() == null || model.isBrainSuspended() || npc.level() != player.level() || !npc.getProfession().isDefender() || !isAble(npc)) continue;
            Activity now = model.brain().currentActivity();
            // Who holds a called one, or is at him already, stays there.
            if (hasOwnFight(npc)) continue;
            if (now instanceof TollerGuardActivity || now instanceof WakeCalledActivity || now instanceof RingOutActivity) continue;
            model.brain().forceActivity(new RallyActivity(player.getUUID()));
            sent++;
        }
        return sent;
    }

    /** A monster beside it, or somebody has just struck it. An alarm somewhere in the village is no reason to stay away: it is what the bell is for. */
    private static boolean hasOwnFight(NpcEntity npc) {
        return TollerGuards.hasOtherMonster(npc) || npc.getLastHurtByMob() != null && npc.getLastHurtByMob().isAlive() && npc.tickCount - npc.getLastHurtByMobTimestamp() < STRUCK_LATELY;
    }

    private static boolean isAble(NpcEntity npc) {
        return npc.isAlive() && !npc.isCursed() && npc.called() == NpcEntity.NOT_CALLED && npc.knockedDown() == null && !npc.isOnTrip() && !npc.isPassenger() && !npc.isLeashed();
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    protected void start(Context ctx) {
        if (ctx.npc().isSleeping()) ctx.npc().stopSleeping();
        ctx.npc().standUpFromChair();
        ctx.model().stopMoving();
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!(ctx.level().getPlayerByUUID(caller) instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator() || ++ticks > MOST || !isAble(npc)) return Status.DONE;
        // A monster near it comes first: nothing else takes it off this ({@link VillagerBrain}).
        if (hasOwnFight(npc)) return Status.DONE;
        double far = npc.distanceTo(player);
        if (far <= NEAR || stood > 0 && far <= FOLLOWS) {
            if (move != null) move.stop(ctx);
            move = null;
            npc.getNavigation().stop();
            npc.getLookControl().setLookAt(player, 30, 30);
            return ++stood < STAYS ? Status.RUNNING : Status.DONE;
        }
        if (move == null || to.distSqr(player.blockPosition()) > FOLLOWS * FOLLOWS) {
            if (move != null) move.stop(ctx);
            to = player.blockPosition();
            NavNode node = ctx.mgr().getGraph() == null ? null : ctx.mgr().getGraph().nearestRoutable(to, 6, 4);
            move = new MoveActivity(node == null ? to : node.feetPos(), RUN, true, true);
        }
        Status way = move.tickOuter(ctx);
        // As near as the way goes.
        return way == Status.RUNNING ? Status.RUNNING : npc.distanceTo(player) < 8 ? (++stood < STAYS ? Status.RUNNING : Status.DONE) : Status.FAILED;
    }

    @Override
    public void stop(Context ctx) {
        if (move != null && ctx.npc() != null) move.stop(ctx);
    }
}
