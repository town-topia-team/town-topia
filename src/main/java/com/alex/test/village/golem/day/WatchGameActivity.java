package com.alex.test.village.golem.day;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.MoveActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** One who looks on at a game: beside the strip, turned to it, cheering when there is something to cheer at. */
final class WatchGameActivity extends Activity implements GolemGameActivity {

    private static final VillagerAnimationState[] CHEERS = {VillagerAnimationState.TALK_CHEER, VillagerAnimationState.TAVERN_CLAP, VillagerAnimationState.WAVE};
    private static final int CHEER_TICKS = 52, QUIET_LEAST = 100, QUIET_MORE = 240;

    private final GolemGame game;
    private final BlockPos at;
    @Nullable private Activity walk;
    private boolean there;
    private int cheered, cheerIn = -1, cheerFor, quiet;

    WatchGameActivity(GolemGame game, BlockPos at) {
        this.game = game;
        this.at = at;
    }

    @Override
    public String name() { return "golem_watch"; }

    @Override
    public GolemGame game() { return game; }

    @Override
    protected void start(Context ctx) {
        if (ctx.npc().isChairSeated()) ctx.npc().standUpFromChair();
        ctx.npc().setActivityLabel("watch golem game");
        walk = new MoveActivity(at, VillagerModel.WALK_SPEED, true, true);
        cheered = game.cheers();
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (game.isOver()) {
            if (there && game.isHeld()) game.thank(npc, DiaryMoments.What.GOLEM_WATCHED);
            return game.isHeld() ? Status.DONE : Status.FAILED;
        }
        if (walk != null) {
            Status status = walk.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            walk.stop(ctx);
            walk = null;
            ctx.model().stopMoving();
            if (status == Status.FAILED) return Status.FAILED;
            there = true;
            quiet = QUIET_LEAST + npc.getRandom().nextInt(QUIET_MORE);
        }
        npc.holdStillForAnimation();
        Vec3 to = game.lookAt();
        float yaw = Mth.approachDegrees(npc.getYRot(), (float) (Mth.atan2(to.z - npc.getZ(), to.x - npc.getX()) * Mth.RAD_TO_DEG) - 90, 12);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        if (!game.isOn()) return Status.RUNNING;
        if (cheerFor > 0 && --cheerFor == 0) npc.setAnimation(VillagerAnimationState.IDLE);
        // All at once when something happens; in between now one, now another.
        if (game.cheers() != cheered) {
            cheered = game.cheers();
            cheerIn = 2 + npc.getRandom().nextInt(12);
        } else if (cheerIn < 0 && --quiet <= 0) cheerIn = 0;
        if (cheerIn >= 0 && cheerIn-- == 0 && cheerFor <= 0) {
            npc.startWorkAnimation(CHEERS[npc.getRandom().nextInt(CHEERS.length)], 1);
            cheerFor = CHEER_TICKS;
            quiet = QUIET_LEAST + npc.getRandom().nextInt(QUIET_MORE);
            if (npc.getRandom().nextInt(3) == 0)
                ctx.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.4F, (npc.isBaby() ? 1.4F : 0.9F) + npc.getRandom().nextFloat() * 0.2F);
        }
        return Status.RUNNING;
    }

    @Override
    public void stop(Context ctx) {
        if (walk != null) {
            walk.stop(ctx);
            walk = null;
        }
        game.leaves(ctx.npc());
        ctx.model().stopMoving();
        if (there) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }
}
