package com.alex.test.village.golem.day;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.MoveActivity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** One villager on the rope: walks to the strip, steps up to the rope, then does what the shared clock of {@link TugOfWar} says. Called away, it lets go. */
final class TugActivity extends Activity implements GolemGameActivity {

    private enum Step { WALK, STEP_IN, PULL }

    private static final int STEP_IN_TICKS = 40;
    private static final double NEAR = 0.12, SHUFFLE = 0.07;
    private static final float TURN = 14;

    private final TugOfWar game;
    private final TugOfWar.Place place;
    private Step step = Step.WALK;
    @Nullable private Activity walk;
    @Nullable private TugOfWar.Turn playing;
    private int ticks;

    TugActivity(TugOfWar game, TugOfWar.Place place) {
        this.game = game;
        this.place = place;
    }

    @Override
    public String name() { return "golem_tug"; }

    @Override
    public GolemGame game() { return game; }

    @Override
    protected void start(Context ctx) {
        if (ctx.npc().isChairSeated()) ctx.npc().standUpFromChair();
        ctx.npc().setActivityLabel("golem game");
        walk = new MoveActivity(game.tileOf(place), VillagerModel.WALK_SPEED, true, true);
    }

    @Override
    protected Status tick(Context ctx) {
        if (game.isOver() || place.gone) return game.isHeld() ? Status.DONE : Status.FAILED;
        NpcEntity npc = ctx.npc();
        place.seen = ctx.level().getGameTime();
        switch (step) {
            case WALK -> {
                Status status = walk.tickOuter(ctx);
                if (status == Status.RUNNING) return Status.RUNNING;
                walk.stop(ctx);
                walk = null;
                ctx.model().stopMoving();
                if (status == Status.FAILED) return Status.FAILED;
                step = Step.STEP_IN;
            }
            case STEP_IN -> {
                Vec3 spot = game.spotOf(place);
                double off = off(npc, spot);
                if (off > NEAR && ++ticks <= STEP_IN_TICKS) npc.getMoveControl().setWantedPosition(spot.x, npc.getY(), spot.z, 0.45);
                else if (off > 0.7) return Status.FAILED;
                else {
                    npc.setAnimation(VillagerAnimationState.IDLE);
                    place.there = true;
                    step = Step.PULL;
                }
            }
            case PULL -> {
                hold(npc);
                TugOfWar.Turn now = game.turnOf(place);
                if (now == null) {
                    if (playing != null) npc.setAnimation(VillagerAnimationState.IDLE);
                } else if (!now.equals(playing) || npc.getAnimation() != now.move() && game.isRoundStart(now)) npc.startWorkAnimation(now.move(), 1);
                playing = now;
            }
        }
        return Status.RUNNING;
    }

    private static double off(NpcEntity npc, Vec3 spot) { return Math.hypot(spot.x - npc.getX(), spot.z - npc.getZ()); }

    /** On its spot, which goes with the rope, and square to it. */
    private void hold(NpcEntity npc) {
        npc.holdStillForAnimation();
        float yaw = Mth.approachDegrees(npc.getYRot(), game.yawOf(place), TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        Vec3 spot = game.spotOf(place);
        double off = off(npc, spot);
        if (off < 0.005 || !npc.onGround()) return;
        double share = Math.min(1, SHUFFLE / off);
        npc.move(MoverType.SELF, new Vec3((spot.x - npc.getX()) * share, 0, (spot.z - npc.getZ()) * share));
    }

    @Override
    public void stop(Context ctx) {
        if (walk != null) {
            walk.stop(ctx);
            walk = null;
        }
        game.leave(place);
        ctx.model().stopMoving();
        if (step == Step.PULL) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
