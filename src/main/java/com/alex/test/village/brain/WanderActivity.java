package com.alex.test.village.brain;

import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import net.minecraft.core.BlockPos;

/**
 * Low-priority filler: stroll to a random nav node within 40 blocks of the
 * town hall (falls back to near the NPC if no town hall is registered), pause
 * briefly, done. Villagers in this activity are open to conversations
 * (see {@link SocialCoordinator}).
 */
public final class WanderActivity extends Activity {

    private static final int WANDER_RADIUS  = 40;
    private static final int TIMEOUT_TICKS  = 400;

    private BlockPos goal;
    private int ticks      = 0;
    private int pauseTicks = -1;
    private final boolean keepsDry;

    public WanderActivity() { this(false); }

    private WanderActivity(boolean keepsDry) { this.keepsDry = keepsDry; }

    /** In the rain nobody strolls: under a roof it stays where it is for a while, else it goes and stands under the next one, or a tree. */
    static WanderActivity outOfTheRain() { return new WanderActivity(true); }

    private static final int DRY_RADIUS = 24;

    /** The nearest dry place about it, or one a few blocks further, so that they do not all stand under the same tree; null: none. */
    private static BlockPos dryPlace(Context ctx) {
        BlockPos at = ctx.npc().blockPosition();
        if (!ctx.level().isRainingAt(at.above(2))) return at;
        com.alex.test.village.NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        java.util.function.Predicate<BlockPos> downAMine = com.alex.test.village.brain.MineGround.test(ctx.mgr());
        BlockPos[] best = new BlockPos[1];
        double[] least = {Double.MAX_VALUE};
        graph.forEachNodeInBox(at, DRY_RADIUS, 4, n -> {
            if (!n.isRoutable()) return;
            BlockPos p = n.feetPos();
            double far = Math.sqrt(p.distSqr(at)) + ctx.npc().getRandom().nextFloat() * 8f;
            if (far >= least[0] || ctx.level().isRainingAt(p.above(2)) || downAMine.test(p)
                    || ctx.level().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return;
            least[0] = far;
            best[0] = p.immutable();
        });
        return best[0];
    }

    @Override
    protected void start(Context ctx) {
        if (keepsDry) {
            goal = dryPlace(ctx);
            if (goal != null && goal.equals(ctx.npc().blockPosition())) pauseTicks = dryPause(ctx);
            if (goal != null) return;
        }
        BlockPos center = townHallPos(ctx);
        if (center == null) center = ctx.npc().blockPosition();
        goal = randomStrollSpot(ctx, center, WANDER_RADIUS, 6,
                new java.util.Random());
    }

    private static BlockPos townHallPos(Context ctx) {
        for (Building b : ctx.mgr().getBuildings()) {
            if (b instanceof TownHallBuilding && b.isValid()) return b.getDoorPos();
        }
        return null;
    }

    @Override
    protected Status tick(Context ctx) {
        if (goal == null) return Status.FAILED;
        if (++ticks > TIMEOUT_TICKS) return Status.DONE;

        if (pauseTicks >= 0) {
            return --pauseTicks <= 0 ? Status.DONE : Status.RUNNING;
        }
        if (moveTo(ctx, goal, VillagerModel.WALK_SPEED)) {
            if (moveFailed(ctx, goal)) return Status.FAILED;
            pauseTicks = keepsDry ? dryPause(ctx) : 30 + ctx.npc().getRandom().nextInt(60);
        }
        return Status.RUNNING;
    }

    private static int dryPause(Context ctx) { return 160 + ctx.npc().getRandom().nextInt(160); }

    @Override
    public void stop(Context ctx) { ctx.model().stopMoving(); }

    @Override
    public String name() { return "wander"; }
}
