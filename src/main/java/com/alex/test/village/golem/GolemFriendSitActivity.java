package com.alex.test.village.golem;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.PairDanceActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.golem.waking.GolemWaking;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;

import javax.annotation.Nullable;

/**
 * A golem's best friend sits down beside it for a while when it is being mended ({@link GolemMendGoal}). A short break
 * from whatever it was doing: food, danger and the night come first as always, and it is over when the golem gets up.
 */
public final class GolemFriendSitActivity extends Activity {

    private enum Step { WALK, SIT, UP }

    private static final double COMES_FROM = 48;
    private static final int SITS_AT_LEAST = 900, SITS_LONGER = 600, UP_TICKS = 45, HEART_EVERY = 240;
    private static final float TURN = 14f;

    private final IronGolem golem;
    private final MendPlace place;
    private final BlockPos spot;
    private Step step = Step.WALK;
    @Nullable private MoveActivity move;
    private int ticks, stays;

    private GolemFriendSitActivity(IronGolem golem, MendPlace place, BlockPos spot) {
        this.golem = golem;
        this.place = place;
        this.spot = spot;
    }

    /** Asks the friend of this sitting golem over, if there is one with a moment to spare. True when it comes. */
    static boolean ask(ServerLevel level, IronGolem golem, MendPlace place) {
        VillageGolem own = VillageGolem.of(golem);
        VillageManager village = own.village();
        if (village == null || own.friend() == null || GuardAlertSystem.isVillageAlarmed(village, level)
                || !(level.getEntity(own.friend()) instanceof NpcEntity friend) || !friend.isAlive()
                || friend.distanceToSqr(golem) > COMES_FROM * COMES_FROM || GolemWaking.of(friend) != null) return false;
        VillagerModel model = village.getModel(friend.getNpcId());
        // The Sculptor is the one who mends it.
        if (model == null || model.brain().profession() == Profession.SCULPTOR || model.brain().currentActivity() instanceof PairDanceActivity
                || !model.brain().isFreeToChat() || !model.brain().canAcceptMayorConversation()) return false;
        BlockPos spot = spotBeside(level, village.getGraph(), place, friend);
        if (spot == null) return false;
        StandClaims.claim(level, spot, friend.getUUID());
        model.brain().forceActivity(new GolemFriendSitActivity(golem, place, spot));
        return true;
    }

    /** Two steps to either side of it, a golem is broad; never where the Sculptor stands. */
    @Nullable
    private static BlockPos spotBeside(ServerLevel level, NavGraph graph, MendPlace place, NpcEntity friend) {
        Direction side = place.front().getClockWise();
        BlockPos right = place.seat().relative(side, 2), left = place.seat().relative(side, -2);
        for (BlockPos spot : new BlockPos[]{right, left, right.relative(place.front()), left.relative(place.front())}) {
            if (StandClaims.isFreeFor(level, spot, friend.getUUID())
                    && BuildingAccess.isUsableNode(graph.nodeAt(spot.getX(), spot.getY(), spot.getZ()))) return spot;
        }
        return null;
    }

    @Override
    public String name() { return "sit_with_golem"; }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.isChairSeated()) npc.standUpFromChair();
        npc.setActivityLabel("sit with golem");
        stays = SITS_AT_LEAST + npc.getRandom().nextInt(SITS_LONGER);
        move = new MoveActivity(spot, VillagerModel.WALK_SPEED, true, true);
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " GOLEM off to sit with the hurt golem at " + place.seat().toShortString());
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        StandClaims.claim(ctx.level(), spot, npc.getUUID());
        ticks++;
        switch (step) {
            case WALK -> {
                if (!isStillSitting()) return Status.DONE;
                Status status = move.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                move.stop(ctx);
                move = null;
                if (status == Status.FAILED) return Status.FAILED;
                ctx.model().stopMoving();
                npc.setAnimation(VillagerAnimationState.SITDOWN);
                DiaryMoments.did(npc, DiaryMoments.What.GOLEM, golem.getCustomName() == null ? null : golem.getCustomName().getString());
                next(Step.SIT);
            }
            case SIT -> {
                hold(npc);
                if (ticks % HEART_EVERY == 60) ctx.level().sendParticles(ParticleTypes.HEART,
                        npc.getX(), npc.getY() + 1.6, npc.getZ(), 1, 0.2, 0.1, 0.2, 0);
                if (ticks < stays && isStillSitting()) return Status.RUNNING;
                npc.setAnimation(VillagerAnimationState.SITUP);
                next(Step.UP);
            }
            case UP -> {
                hold(npc);
                if (ticks < UP_TICKS) return Status.RUNNING;
                npc.setAnimation(VillagerAnimationState.IDLE);
                return Status.DONE;
            }
        }
        return Status.RUNNING;
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
    }

    private boolean isStillSitting() {
        return golem.isAlive() && !golem.isRemoved() && place.equals(VillageGolem.of(golem).mendPlace());
    }

    /** Side by side: it looks the way the golem does. */
    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        float yaw = Mth.approachDegrees(npc.getYRot(), place.front().toYRot(), TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
    }

    @Override
    public void stop(Context ctx) {
        if (move != null) {
            move.stop(ctx);
            move = null;
        }
        StandClaims.release(ctx.level(), spot, ctx.npc().getUUID());
        if (step != Step.WALK) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }
}
