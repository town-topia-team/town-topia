package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.UUID;

/** The Toller kneels and no player has rung the village's bell: this villager runs there and does it. Sent by {@link TollerRaid}. */
public final class RingOutActivity extends Activity {

    public static final String NAME = "ring_out";

    private static final int MOST = 20 * 20;
    private static final double REACH = 3.0, END_REACH = 4.5, FARTHEST = 64;
    private static final float RUN = 0.75F;

    private final BlockPos bell;
    @Nullable private MoveActivity move;
    private int ticks, rangFor;

    private RingOutActivity(BlockPos bell) {
        this.bell = bell;
    }

    /** Whether somebody is on the way already. */
    public static boolean isSomebodyGoing(VillageManager village) {
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain() != null && model.brain().currentActivity() instanceof RingOutActivity) return true;
        }
        return false;
    }

    /** Sends the nearest who can, and who is not among {@code tried}; null: nobody left. */
    @Nullable
    public static NpcEntity send(ServerLevel level, VillageManager village, BlockPos bell, Set<UUID> tried) {
        Vec3 to = Vec3.atCenterOf(bell);
        VillagerModel best = null;
        double least = FARTHEST * FARTHEST;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || model.brain() == null || model.isBrainSuspended() || npc.level() != level || !isAble(npc) || tried.contains(npc.getUUID())) continue;
            double far = npc.position().distanceToSqr(to);
            if (far >= least) continue;
            least = far;
            best = model;
        }
        if (best == null) return null;
        best.brain().forceActivity(new RingOutActivity(bell));
        return best.puppet();
    }

    private static boolean isAble(NpcEntity npc) {
        return npc.isAlive() && npc.getProfession() != Profession.CHILD && !npc.isSleeping() && !npc.isCursed() && npc.called() == NpcEntity.NOT_CALLED
                && npc.knockedDown() == null && !npc.isOnTrip() && !npc.isInWater() && !npc.isPassenger() && !npc.isLeashed();
    }

    @Override
    public String name() {
        return NAME;
    }

    /** There is no time for a window. */
    @Override
    public boolean carriesOnWithScreenOpen() {
        return true;
    }

    @Override
    protected void start(Context ctx) {
        ctx.npc().standUpFromChair();
        ctx.model().stopMoving();
        NavNode node = ctx.mgr().getGraph() == null ? null : ctx.mgr().getGraph().nearestRoutable(bell, 6, 4);
        move = new MoveActivity(node == null ? bell : node.feetPos(), RUN, true, true);
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (rangFor > 0) return ++rangFor < 16 ? Status.RUNNING : Status.DONE;
        Toller toller = TollerRaid.tollerOf(ctx.mgr());
        if (++ticks > MOST || toller == null || !toller.clip().isKnelt() || !isAble(npc)) return Status.DONE;
        double far = npc.getEyePosition().distanceTo(Vec3.atCenterOf(bell));
        if (far > REACH) {
            if (move.tickOuter(ctx) == Status.RUNNING) return Status.RUNNING;
            if (far > END_REACH) return Status.FAILED;
        }
        move.stop(ctx);
        npc.getNavigation().stop();
        npc.getLookControl().setLookAt(bell.getX() + 0.5, bell.getY() + 0.5, bell.getZ() + 0.5, 60, 60);
        npc.swing(InteractionHand.MAIN_HAND);
        if (!(ctx.level().getBlockState(bell).getBlock() instanceof BellBlock block)) return Status.FAILED;
        block.attemptToRing(npc, ctx.level(), bell, null);
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " RANG the village bell and broke the Toller's");
        rangFor = 1;
        return Status.RUNNING;
    }

    @Override
    public void stop(Context ctx) {
        if (move != null && ctx.npc() != null) move.stop(ctx);
    }
}
