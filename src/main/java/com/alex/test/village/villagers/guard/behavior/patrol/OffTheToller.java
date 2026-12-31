package com.alex.test.village.villagers.guard.behavior.patrol;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.raid.TollerRaid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A defender with nothing to do about the Toller walks away from him at once, past every pause and post of its patrol: after they had all
 * rushed him, four stood round him and looked on for up to eight seconds (12-31). One per defender, asked every tick before the patrol.
 */
public final class OffTheToller {

    /** On a wall or a tower above him it is not in the way, and it has its post there. */
    private static final double SAME_HEIGHT = 3;
    private static final float WALK = 0.72F;
    /** No way out found: the ordinary patrol goes on for so long (ticks). */
    private static final int NOT_AGAIN = 60;
    private static final int LOOKS_AT = 6;

    @Nullable private MoveActivity move;
    private int restsUntil;

    /** Beside him with nothing to do about him (asked only by whoever has no target, and is not at him). */
    public boolean isNeeded(Activity.Context ctx) {
        var toller = TollerRaid.tollerOf(ctx.mgr());
        boolean isNeeded = toller != null && ctx.npc().tickCount >= restsUntil && GuardPatrolPlanner.isBesideToller(ctx) && Math.abs(toller.getY() - ctx.npc().getY()) <= SAME_HEIGHT;
        if (!isNeeded) stop(ctx);
        return isNeeded;
    }

    public boolean isWalking() {
        return move != null;
    }

    /** One step on its way from him. False: it found none, the patrol has its turn. */
    public boolean tick(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        var toller = TollerRaid.tollerOf(ctx.mgr());
        if (toller == null) return false;
        if (move == null) {
            BlockPos to = away(ctx, toller.position());
            if (to != null) move = new MoveActivity(to, Math.max(WALK, VillagerModel.WALK_SPEED));
        }
        if (move != null && move.tickOuter(ctx) == Activity.Status.RUNNING) return true;
        stop(ctx);
        restsUntil = npc.tickCount + NOT_AGAIN;
        return false;
    }

    public void stop(Activity.Context ctx) {
        if (move == null) return;
        move.stop(ctx);
        move = null;
    }

    /** Of a few stops of the patrol the one that leads away from him the most. */
    @Nullable
    private static BlockPos away(Activity.Context ctx, Vec3 him) {
        Vec3 out = ctx.npc().position().subtract(him).multiply(1, 0, 1).normalize();
        BlockPos best = null;
        double bestWay = -2;
        for (int i = 0; i < LOOKS_AT; i++) {
            BlockPos to = GuardPatrolPlanner.villagePatrolPoint(ctx);
            if (to == null) continue;
            double way = Vec3.atBottomCenterOf(to).subtract(ctx.npc().position()).multiply(1, 0, 1).normalize().dot(out);
            if (way > bestWay) {
                bestWay = way;
                best = to;
            }
        }
        return best;
    }
}
