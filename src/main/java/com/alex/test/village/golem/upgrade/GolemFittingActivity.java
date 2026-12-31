package com.alex.test.village.golem.upgrade;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.golem.GolemHelpActivity;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * One villager's part in a {@link GolemFitting}: the Sculptor fetches the goods and waits for the golem, everybody walks to
 * their side of it, they work together and, on the last day, step back and clap.
 */
public final class GolemFittingActivity extends Activity {

    private enum Step { PREPARE, FETCH, WAIT_FOR_GOLEM, WALK, STEP_IN, WAIT, WORK, CLAP }

    private static final int STEP_IN_TICKS = 40;
    private static final double NEAR = 0.05, SHUFFLE = 0.06;
    private static final float TURN = 14f;

    private final GolemFitting fitting;
    private final GolemFitting.Role role;
    @Nullable private final BlockPos waitsAt;
    private Step step = Step.PREPARE;
    @Nullable private Activity sub;
    private int ticks;

    /** @param waitsAt where the Sculptor waits for the golem; null for the others */
    GolemFittingActivity(GolemFitting fitting, GolemFitting.Role role, @Nullable BlockPos waitsAt) {
        this.fitting = fitting;
        this.role = role;
        this.waitsAt = waitsAt;
    }

    @Override
    public String name() { return "golem_fitting"; }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.isChairSeated()) npc.standUpFromChair();
        npc.setActivityLabel("work on golem");
        fitting.diary(ctx, (role.leads ? "today's work on a golem's " : "asked over to work on a golem's ") + fitting.project().upgrade());
    }

    @Override
    protected Status tick(Context ctx) {
        fitting.tick();
        if (fitting.stage() == GolemFitting.Stage.OVER) {
            fitting.diary(ctx, (fitting.isDone() ? "" : "called off: ") + fitting.endReason());
            if (fitting.isDone() && !role.leads && role.there) DiaryMoments.did(ctx.npc(), DiaryMoments.What.GOLEM_HELP, null);
            return fitting.isDone() ? Status.DONE : Status.FAILED;
        }
        NpcEntity npc = ctx.npc();
        switch (step) {
            case PREPARE -> prepare(ctx);
            case FETCH, WALK -> {
                Status status = sub.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                sub.stop(ctx);
                sub = null;
                ctx.model().stopMoving();
                if (status == Status.FAILED) return giveUp(ctx, step == Step.FETCH ? "could not fetch the goods" : "no way to the golem");
                next(step == Step.FETCH ? Step.PREPARE : Step.STEP_IN);
            }
            case WAIT_FOR_GOLEM -> {
                if (sub != null && sub.tickOuter(ctx) != Status.RUNNING) {
                    sub.stop(ctx);
                    sub = null;
                    ctx.model().stopMoving();
                }
                if (sub == null) npc.getLookControl().setLookAt(fitting.golem(), 20, 20);
                if (fitting.stage() != GolemFitting.Stage.GATHER) return Status.RUNNING;
                if (sub != null) sub.stop(ctx);
                walkOver();
            }
            case STEP_IN -> {
                Vec3 spot = fitting.spotOf(role);
                double off = off(npc, spot);
                if (off > 0.35 && ++ticks <= STEP_IN_TICKS) npc.getMoveControl().setWantedPosition(spot.x, npc.getY(), spot.z, 0.45);
                else if (off > 0.7) return giveUp(ctx, "could not get to the spot");
                else {
                    npc.getNavigation().stop();
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    next(Step.WAIT);
                }
            }
            case WAIT -> {
                hold(npc);
                // Without room for the last bit he works from where he got to.
                if (!role.there && (off(npc, fitting.spotOf(role)) <= NEAR || ++ticks > STEP_IN_TICKS)) role.there = true;
                if (fitting.isRolling()) {
                    npc.startWorkAnimation(moves(), 1f);
                    next(Step.WORK);
                }
            }
            case WORK -> {
                hold(npc);
                if (fitting.stage() == GolemFitting.Stage.FINISH && !fitting.keepsAtIt(role)) {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    next(Step.CLAP);
                } else if (npc.getAnimation() != moves()) npc.startWorkAnimation(moves(), 1f);
                else if (fitting.clock() >= 0 && !fitting.project().isCeremony()) UpgradeShow.work(fitting.level(), npc.getAnimation(), role.job, fitting.ironAt(role), fitting.clock());
            }
            case CLAP -> {
                hold(npc);
                ticks++;
                if (fitting.project().isCeremony()) {
                    // One after the other, not all in the same tick; then some clap on.
                    if (ticks == 4 + role.at * 3) npc.startWorkAnimation(role.at % 2 == 0 ? VillagerAnimationState.TALK_CHEER : VillagerAnimationState.TAVERN_CLAP, 1f);
                } else if (ticks == fitting.stepBack() + 6 + role.at) npc.startWorkAnimation(VillagerAnimationState.TAVERN_CLAP, 1f);
            }
        }
        return Status.RUNNING;
    }

    private VillagerAnimationState moves() {
        if (!fitting.project().isCeremony()) return UpgradeWork.moves(role.job);
        return role.job == Profession.DRUID && role.magic ? VillagerAnimationState.DRUID_WAKING : role.magic ? VillagerAnimationState.MAGE_WAKING : VillagerAnimationState.GOLEM_RING;
    }

    /** The Sculptor: the next of the goods, or it is all there. The others go straight over. */
    private void prepare(Context ctx) {
        if (!role.leads) {
            walkOver();
            return;
        }
        for (UpgradeWork.Cost cost : fitting.costs()) {
            if (GolemFitting.carriedFor(cost, ctx.npc()) != null) continue;
            Item with = UpgradeWork.payWith(cost, ctx.mgr(), ctx.level(), ctx.npc());
            if (with == null) {
                fitting.end("storage has not enough " + cost.sample(), 1200);
                return;
            }
            sub = FetchFromStorageActivity.forItem(new ItemStack(with), cost.need(with) - SculptorSupplies.carried(ctx.npc(), with), "fetch_for_upgrade");
            next(Step.FETCH);
            return;
        }
        fitting.goodsReady();
        if (waitsAt != null) sub = new MoveActivity(waitsAt, VillagerModel.WALK_SPEED, true, true);
        next(Step.WAIT_FOR_GOLEM);
    }

    private void walkOver() {
        sub = new MoveActivity(fitting.tileOf(role), VillagerModel.WALK_SPEED, true, true);
        next(Step.WALK);
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
    }

    private Status giveUp(Context ctx, String why) {
        if (fitting.managesWithout(role, why)) {
            fitting.diary(ctx, "could not come: " + why);
            return Status.FAILED;
        }
        fitting.end((role.leads ? "the Sculptor: " : role.job.displayName() + ": ") + why, 1200);
        fitting.diary(ctx, "called off: " + why);
        return Status.FAILED;
    }

    private static double off(NpcEntity npc, Vec3 spot) {
        return Math.hypot(spot.x - npc.getX(), spot.z - npc.getZ());
    }

    /** On the spot and square to the golem; it creeps the last bit, for the golem's own box is in the way of walking there. */
    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        float yaw = Mth.approachDegrees(npc.getYRot(), fitting.yawOf(role), TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        Vec3 spot = fitting.spotOf(role);
        double off = off(npc, spot);
        if (off < 0.01 || !npc.onGround()) return;
        double share = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3((spot.x - npc.getX()) * share, 0, (spot.z - npc.getZ()) * share));
    }

    @Override
    public void stop(Context ctx) {
        if (sub != null) {
            sub.stop(ctx);
            sub = null;
        }
        fitting.calledAway(role);
        if (step == Step.WORK || step == Step.CLAP) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }
}
