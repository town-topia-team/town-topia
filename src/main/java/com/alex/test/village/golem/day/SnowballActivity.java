package com.alex.test.village.golem.day;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.MoveActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** One child in a snowball contest: to the line, throws in its turn, runs across, throws and ducks there, all by the clock of the {@link SnowballContest}. */
final class SnowballActivity extends Activity implements GolemGameActivity {

    private static final double GLIDE = 0.06;
    private static final float TURN = 18, RUN = VillagerModel.WALK_SPEED * 1.25F;

    private final SnowballContest game;
    private final SnowballContest.Kid kid;
    @Nullable private Activity walk;
    @Nullable private BlockPos at;
    @Nullable private SnowContest.Part playing;

    SnowballActivity(SnowballContest game, SnowballContest.Kid kid) {
        this.game = game;
        this.kid = kid;
    }

    @Override
    public String name() { return "golem_snowballs"; }

    @Override
    public GolemGame game() { return game; }

    @Override
    protected void start(Context ctx) {
        if (ctx.npc().isChairSeated()) ctx.npc().standUpFromChair();
        ctx.npc().setActivityLabel("golem game");
    }

    @Override
    protected Status tick(Context ctx) {
        if (game.isOver() || kid.gone) return game.isHeld() ? Status.DONE : Status.FAILED;
        NpcEntity npc = ctx.npc();
        kid.seen = ctx.level().getGameTime();
        BlockPos to = game.tileOf(kid);
        if (!to.equals(at)) {
            at = to;
            playing = null;
            if (walk != null) walk.stop(ctx);
            walk = new MoveActivity(to, kid.there ? RUN : VillagerModel.WALK_SPEED, true, true);
        }
        if (walk != null) {
            Status status = walk.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            walk.stop(ctx);
            walk = null;
            ctx.model().stopMoving();
            if (status == Status.FAILED) return Status.FAILED;
        }
        npc.holdStillForAnimation();
        glide(npc, Vec3.atBottomCenterOf(to));
        Vec3 there = game.looksAt();
        float want = (float) (Mth.atan2(there.z - npc.getZ(), there.x - npc.getX()) * Mth.RAD_TO_DEG) - 90, yaw = Mth.approachDegrees(npc.getYRot(), want, TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        kid.there |= Math.abs(Mth.wrapDegrees(want - yaw)) < 2;
        SnowContest.Part now = game.partOf(kid);
        if (now == null) {
            if (playing != null) npc.setAnimation(VillagerAnimationState.IDLE);
        } else if (!now.equals(playing)) npc.startWorkAnimation(SnowballContest.shows(now.move()), 1);
        playing = now;
        return Status.RUNNING;
    }

    /** The last bit to the middle of the tile: a walk ends anywhere on it. */
    private static void glide(NpcEntity npc, Vec3 spot) {
        double far = Math.hypot(spot.x - npc.getX(), spot.z - npc.getZ());
        if (far < 0.02 || far > 1.5 || !npc.onGround()) return;
        double share = Math.min(1, GLIDE / far);
        npc.move(MoverType.SELF, new Vec3((spot.x - npc.getX()) * share, 0, (spot.z - npc.getZ()) * share));
    }

    @Override
    public void stop(Context ctx) {
        if (walk != null) {
            walk.stop(ctx);
            walk = null;
        }
        game.leave(kid);
        ctx.model().stopMoving();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
