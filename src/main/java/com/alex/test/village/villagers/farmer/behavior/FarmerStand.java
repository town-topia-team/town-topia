package com.alex.test.village.villagers.farmer.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.farawake.FarAwake;
import com.alex.test.village.villagers.farmer.FarmerManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Where a farmer stands for work on a block: in the middle of the tile beside it, turned square to it. His moves are made for
 * exactly that place (tools/farm), so none starts before {@link #ready} says so: not on top of a melon, not from its corner,
 * not from a block away.
 */
final class FarmerStand {

    /** The last step to the middle is walked from at most this far (squared, blocks). */
    private static final double STEP_MAX_SQ = 1.6 * 1.6;
    /** Put on the middle from at most this far (squared, blocks). */
    private static final double SNAP_MAX_SQ = 0.6 * 0.6;
    /** Near enough to start, and so far off that he has to step back first (squared, blocks). */
    private static final double READY_SQ = 0.15 * 0.15, OFF_SQ = 0.35 * 0.35;
    /** Farmland and paths lie a sixteenth lower than dirt and grass: one floor all the same. */
    private static final double SAME_FLOOR = 0.08;

    private FarmerStand() {}

    /** The tile beside the block this job is done from, or null when it is done from somewhere else (fruit, or on the tile itself). */
    @Nullable
    static BlockPos of(@Nullable FarmerManager.Job job) {
        if (job == null || job.type().isFetch() || job.interactionPos() == null) return null;
        switch (job.type()) {
            case PICK_GLOW_BERRIES, HARVEST_POD, PLANT_POD, HARVEST_CANE, PICK_BERRIES -> { return null; }
            default -> { }
        }
        BlockPos stand = job.interactionPos(), target = job.target();
        return stand.getY() == target.getY() && stand.distManhattan(target) == 1 ? stand : null;
    }

    static boolean ready(Activity.Context ctx, BlockPos stand) {
        return offSq(ctx.npc(), stand) <= READY_SQ && onFloor(ctx, stand);
    }

    /** Something moved him away in the middle of the work. */
    static boolean pushedOff(Activity.Context ctx, BlockPos stand) {
        return offSq(ctx.npc(), stand) > OFF_SQ || !onFloor(ctx, stand);
    }

    private static double offSq(NpcEntity npc, BlockPos stand) {
        double dx = stand.getX() + 0.5 - npc.getX(), dz = stand.getZ() + 0.5 - npc.getZ();
        return dx * dx + dz * dz;
    }

    private static boolean onFloor(Activity.Context ctx, BlockPos stand) {
        return Math.abs(ctx.npc().getY() - NavGraph.standY(ctx.level(), stand)) <= SAME_FLOOR;
    }

    /** The middle of the tile when he can walk straight there from here, else null. */
    @Nullable
    static Vec3 step(Activity.Context ctx, BlockPos stand) {
        NpcEntity npc = ctx.npc();
        NavGraph graph = ctx.mgr().getGraph();
        double far = offSq(npc, stand);
        if (graph == null || !npc.onGround() || far > STEP_MAX_SQ) return null;
        Vec3 from = npc.position(), to = middle(ctx, stand);
        int samples = Math.max(1, (int) Math.ceil(Math.sqrt(far) / 0.25));
        for (int i = 1; i <= samples; i++) if (!fits(ctx, graph, from.lerp(to, i / (double) samples), stand)) return null;
        return to;
    }

    /** From close by: exactly on the middle, and square to the block. */
    static void settle(Activity.Context ctx, BlockPos stand, BlockPos target) {
        NpcEntity npc = ctx.npc();
        NavGraph graph = ctx.mgr().getGraph();
        double far = offSq(npc, stand);
        if (graph == null || far > SNAP_MAX_SQ) return;
        Vec3 middle = middle(ctx, stand);
        if ((far > 1.0E-6 || Math.abs(npc.getY() - middle.y) > 1.0E-3) && Math.abs(npc.getY() - middle.y) <= SAME_FLOOR
                && fits(ctx, graph, middle, stand) && FarAwake.readyFor(ctx.level(), middle.x, middle.z)) {
            ctx.model().stopMoving();
            npc.setPos(middle.x, middle.y, middle.z);
            npc.setDeltaMovement(0, npc.getDeltaMovement().y, 0);
        }
        npc.getNavigation().stop();
        CraftingStation.face(npc, target);
    }

    private static Vec3 middle(Activity.Context ctx, BlockPos stand) {
        return new Vec3(stand.getX() + 0.5, NavGraph.standY(ctx.level(), stand), stand.getZ() + 0.5);
    }

    /** He has room at {@code point}, on a tile he may walk on at about the stand's height, away from water and anything that hurts. */
    private static boolean fits(Activity.Context ctx, NavGraph graph, Vec3 point, BlockPos stand) {
        ServerLevel level = ctx.level();
        BlockPos feet = new BlockPos(Mth.floor(point.x), stand.getY(), Mth.floor(point.z));
        NavNode node = graph.nodeAt(feet.getX(), feet.getY(), feet.getZ());
        if (node == null || !node.isRoutable()) return false;
        double floor = NavGraph.standY(level, feet);
        if (Math.abs(floor - NavGraph.standY(level, stand)) > SAME_FLOOR) return false;
        NpcEntity npc = ctx.npc();
        // his feet lifted over the little edge between farmland and grass, which he walks up anyway
        AABB body = npc.getBoundingBox().move(point.x - npc.getX(), floor - npc.getY(), point.z - npc.getZ()).deflate(1.0E-3);
        AABB box = new AABB(body.minX, body.minY + SAME_FLOOR, body.minZ, body.maxX, body.maxY, body.maxZ);
        if (!level.noCollision(npc, box) || level.containsAnyLiquid(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ))) {
            if (NavGraph.isHazard(level.getBlockState(pos))) return false;
        }
        return true;
    }
}
