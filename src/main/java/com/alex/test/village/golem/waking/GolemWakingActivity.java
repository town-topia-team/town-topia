package com.alex.test.village.golem.waking;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.golem.GolemWaker;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * One villager's part in a {@link GolemWaking}: fetch what the magic costs (the caster), walk over, wait for the other
 * one, then play the scene from the shared tick on. Called away, it ends the waking for both.
 */
public final class GolemWakingActivity extends Activity {

    private enum Step { PREPARE, FETCH, WALK, STEP_IN, WAIT, SCENE }

    private static final int STEP_IN_TICKS = 30;
    private static final double NEAR = 0.12, SHUFFLE = 0.06;
    private static final float TURN = 14f;

    private final GolemWaking waking;
    private final boolean caster;
    private Step step = Step.PREPARE;
    @Nullable private Activity sub;
    private int ticks;

    GolemWakingActivity(GolemWaking waking, boolean caster) {
        this.waking = waking;
        this.caster = caster;
    }

    @Override
    public String name() { return "golem_waking"; }

    public GolemWaking waking() { return waking; }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.isChairSeated()) npc.standUpFromChair();
        npc.setActivityLabel("wake golem");
        waking.diary(ctx, caster ? "asked to wake a golem" : "off to have the golem woken");
    }

    @Override
    protected Status tick(Context ctx) {
        waking.tick();
        if (waking.stage() == GolemWaking.Stage.OVER) {
            waking.diary(ctx, waking.golem() != null ? "the golem is awake" : "called off: " + waking.endReason());
            if (caster && waking.golem() != null) DiaryMoments.did(ctx.npc(), DiaryMoments.What.GOLEM_WOKE, null);
            return waking.golem() != null ? Status.DONE : Status.FAILED;
        }
        NpcEntity npc = ctx.npc();
        switch (step) {
            case PREPARE -> prepare(ctx);
            case FETCH, WALK -> {
                Status status = sub.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                sub.stop(ctx);
                sub = null;
                if (status == Status.FAILED) return giveUp(ctx, step == Step.FETCH ? "nothing to pay with" : "no way to the statue");
                if (step == Step.FETCH) prepare(ctx);          // it can take a second kind, or a second chest
                else next(Step.STEP_IN);
                ctx.model().stopMoving();
            }
            case STEP_IN -> {
                Vec3 spot = Vec3.atBottomCenterOf(waking.spotOf(caster));
                double off = spot.distanceTo(new Vec3(npc.getX(), spot.y, npc.getZ()));
                if (off > NEAR && ++ticks <= STEP_IN_TICKS) {
                    npc.getMoveControl().setWantedPosition(spot.x, npc.getY(), spot.z, 0.45);
                } else if (off > 0.7) {
                    return giveUp(ctx, "could not get to the spot");
                } else {
                    next(Step.WAIT);
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    waking.arrive(npc);
                }
            }
            case WAIT -> {
                hold(npc);
                if (waking.isRolling()) {
                    npc.startWorkAnimation(caster ? WakingMoves.of(waking.waker()) : WakingMoves.sculptorOf(waking.statue().kind()), 1f);
                    next(Step.SCENE);
                }
            }
            case SCENE -> hold(npc);
        }
        return Status.RUNNING;
    }

    private void prepare(Context ctx) {
        boolean mage = waking.waker() == GolemWaker.MAGE;
        if (caster && !WakingCost.carries(ctx.npc(), mage, waking.statue().kind())) {
            WakingCost.Errand errand = WakingCost.errand(ctx.mgr(), ctx.level(), ctx.npc(), mage, waking.statue().kind());
            if (errand == null) {
                waking.end("the storage has nothing to pay the magic with");
                return;
            }
            sub = FetchFromStorageActivity.forItem(new ItemStack(errand.item()), errand.amount(), "fetch_for_waking");
            next(Step.FETCH);
            return;
        }
        BlockPos spot = waking.spotOf(caster);
        sub = new MoveActivity(spot, VillagerModel.WALK_SPEED, true, true);
        next(Step.WALK);
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
    }

    private Status giveUp(Context ctx, String why) {
        waking.end((caster ? "the caster: " : "the Sculptor: ") + why);
        waking.diary(ctx, "called off: " + why);
        return Status.FAILED;
    }

    /** On the spot; the caster turned to the statue, the Sculptor square to the arm before him. */
    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        Vec3 to = waking.middle(), spot = Vec3.atBottomCenterOf(waking.spotOf(caster));
        float wanted = caster ? (float) Math.toDegrees(Math.atan2(npc.getX() - to.x, to.z - npc.getZ())) : waking.statue().front().getOpposite().toYRot();
        float yaw = Mth.approachDegrees(npc.getYRot(), wanted, TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        double dx = spot.x - npc.getX(), dz = spot.z - npc.getZ(), off = Math.sqrt(dx * dx + dz * dz);
        if (off < 0.02 || !npc.onGround()) return;
        double share = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3(dx * share, 0, dz * share));
    }

    @Override
    public void stop(Context ctx) {
        if (sub != null) {
            sub.stop(ctx);
            sub = null;
        }
        waking.calledAway(caster);
        if (step == Step.SCENE) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }
}
