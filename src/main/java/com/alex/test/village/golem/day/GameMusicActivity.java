package com.alex.test.village.golem.day;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.villagers.bard.behavior.BardActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** A Bard beside a game: one track after another, its own ones, as at any of its stops. The one that plays when the game ends is played to its end. */
final class GameMusicActivity extends Activity implements GolemGameActivity {

    private final GolemGame game;
    private final BlockPos at;
    private final BardActivity music = new BardActivity();
    @Nullable private Activity walk;
    private boolean played;

    GameMusicActivity(GolemGame game, BlockPos at) {
        this.game = game;
        this.at = at;
    }

    @Override
    public String name() { return "golem_music"; }

    @Override
    public GolemGame game() { return game; }

    @Override
    protected void start(Context ctx) {
        if (ctx.npc().isChairSeated()) ctx.npc().standUpFromChair();
        ctx.npc().setActivityLabel("music for golem game");
        walk = new MoveActivity(at, VillagerModel.WALK_SPEED, true, true);
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (walk != null) {
            if (game.isOver()) return Status.DONE;
            Status status = walk.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            walk.stop(ctx);
            walk = null;
            ctx.model().stopMoving();
            if (status == Status.FAILED) return Status.FAILED;
        }
        if (game.isOver()) {
            if (!game.isHeld() || !played) return Status.FAILED;
            game.thank(npc, DiaryMoments.What.GOLEM_MUSIC);
            if (!music.isMidTrack()) return Status.DONE;
        }
        npc.holdStillForAnimation();
        Vec3 to = game.lookAt();
        float yaw = Mth.approachDegrees(npc.getYRot(), (float) (Mth.atan2(to.z - npc.getZ(), to.x - npc.getX()) * Mth.RAD_TO_DEG) - 90, 12);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        // Also while they gather: it calls people over.
        if (!music.playOnTheSpot(ctx)) return Status.FAILED;
        played = true;
        return Status.RUNNING;
    }

    @Override
    public void stop(Context ctx) {
        if (walk != null) {
            walk.stop(ctx);
            walk = null;
        }
        music.stopOnTheSpot(ctx);
        game.leaves(ctx.npc());
        game.withoutMusic();
        ctx.model().stopMoving();
    }
}
