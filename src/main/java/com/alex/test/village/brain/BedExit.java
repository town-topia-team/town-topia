package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * The tile a villager gets out of bed onto when it sits up, swings its legs over the edge and stands up
 * ({@link BedEdge}). Asked twice a morning, as it wakes and as it gets out.
 */
public final class BedExit {

    /** A tile in the middle of fewer tiles than this has no way out of the room: a gap behind the bed. */
    private static final int WAY_OUT = 8;
    /** A carpet's height; anything higher on the tile and the feet would not be where the clip puts them. */
    private static final double FLAT = 0.07;

    private BedExit() {}

    /** The tile and how high its floor is. */
    public record Exit(BedEdge edge, BlockPos tile, double floor) {
        Vec3 place() {
            return new Vec3(tile.getX() + 0.5, floor, tile.getZ() + 0.5);
        }
    }

    /** The best free tile beside the bed; null: none, it gets out the old way, with a hop. {@code low}: a block right above the bed, over a long side only. */
    @Nullable
    static Exit find(NpcEntity npc, @Nullable NavGraph graph, BlockPos head, Direction toPillow, @Nullable BedEdge came, boolean low) {
        for (BedEdge.Spot spot : BedEdge.exits(head.getX(), head.getZ(), toPillow.getStepX(), toPillow.getStepZ(), came)) {
            if (low && !spot.edge().low()) continue;
            BlockPos tile = new BlockPos(spot.x(), head.getY(), spot.z());
            double floor = floor(npc, tile);
            if (!Double.isNaN(floor) && leadsAway(graph, tile)) return new Exit(spot.edge(), tile, floor);
        }
        return null;
    }

    /** How high the feet stand there; NaN: no flat floor at the bed's own height, something in the way, or somebody. */
    private static double floor(NpcEntity npc, BlockPos tile) {
        Level level = npc.level();
        if (!level.isLoaded(tile)) return Double.NaN;
        BlockState in = level.getBlockState(tile), under = level.getBlockState(tile.below());
        if (!in.getFluidState().isEmpty() || !under.isFaceSturdy(level, tile.below(), Direction.UP)) return Double.NaN;
        var shape = in.getCollisionShape(level, tile);
        double high = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
        if (high > FLAT) return Double.NaN;
        double y = tile.getY() + high;
        AABB body = npc.getDimensions(Pose.STANDING).makeBoundingBox(tile.getX() + 0.5, y, tile.getZ() + 0.5).deflate(1.0E-3);
        if (!level.noCollision(npc, body)) return Double.NaN;
        return level.getEntitiesOfClass(LivingEntity.class, body,
                other -> other != npc && other.isAlive() && !other.isSleeping() && !other.isSpectator()).isEmpty() ? y : Double.NaN;
    }

    /** The village's map has the tile and a way on from it. No map (it is being drawn): every tile will do. */
    private static boolean leadsAway(@Nullable NavGraph graph, BlockPos tile) {
        if (graph == null) return true;
        NavNode first = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        if (first == null || !first.isRoutable() || first.climb) return false;
        Set<NavNode> seen = new HashSet<>();
        ArrayDeque<NavNode> next = new ArrayDeque<>();
        seen.add(first);
        next.add(first);
        while (!next.isEmpty() && seen.size() < WAY_OUT) {
            for (NavNode beside : next.poll().neighbours()) {
                if (beside != null && beside.isRoutable() && seen.add(beside)) next.add(beside);
            }
        }
        return seen.size() >= WAY_OUT;
    }
}
