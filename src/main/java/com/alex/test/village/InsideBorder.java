package com.alex.test.village;

import com.alex.test.village.farawake.FarAwake;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/** Nobody who belongs to a village stands outside its border: whoever does is put back on the nearest tile inside. Villagers and golems alike. */
public final class InsideBorder {

    private InsideBorder() {}

    /** The tile of the map nearest to that body with room for all of it; null: none. */
    @Nullable
    public static NavNode nearestInside(NavGraph graph, ServerLevel level, Entity body) {
        NavNode best = null;
        double least = Double.MAX_VALUE;
        BlockPos at = body.blockPosition();
        for (NavNode node : graph.allNodes()) {
            if (!node.isRoutable()) continue;
            double far = node.feetPos().distSqr(at);
            // The distance first: looking at the blocks costs far more.
            if (far >= least || !NavGraph.hasStandingRoom(level, node) || !hasRoom(body, node.x + 0.5, node.standY, node.z + 0.5)) continue;
            least = far;
            best = node;
        }
        return best;
    }

    public static boolean hasRoom(Entity body, double x, double y, double z) {
        AABB there = body.getBoundingBox().move(x - body.getX(), y - body.getY(), z - body.getZ()).deflate(0.05);
        return body.level().noCollision(body, there);
    }

    /** Whether that ground is loaded; if not it is asked for, and the body is put there a little later. */
    public static boolean isReady(Entity body, double x, double z, String who) {
        return FarAwake.mayPlace(body.level(), x, z, who + " border rescue");
    }
}
