package com.alex.test.village.villagers.cartographer;

import com.alex.test.village.NavGraph;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.MapRoomBuilding;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.UUID;

/** Finding a cartography table a Cartographer can work at: one works per table. */
public final class MapRooms {

    private MapRooms() {}

    /** A table, its room and the tile to stand on beside it. */
    public record Desk(MapRoomBuilding room, BlockPos table, BlockPos stand) {}

    /** What stands in the way of a desk. */
    public enum Trouble { NONE, NO_ROOM, ALL_TAKEN, NO_WAY }

    /** The answer of a look round: a desk, or why there is none. */
    public record Search(@Nullable Desk desk, Trouble trouble) {}

    /** Whether the village has a working Map Room at all. */
    public static boolean any(Activity.Context ctx) {
        for (Building building : ctx.mgr().getBuildings()) {
            if (building instanceof MapRoomBuilding room && room.isValid()) return true;
        }
        return false;
    }

    /**
     * The nearest table nobody else holds, with a free tile beside it. {@code skip}: a table he could
     * not walk to a moment ago (null for none). Claims nothing.
     */
    public static Search search(Activity.Context ctx, @Nullable BlockPos skip) {
        UUID self = ctx.model().npcId;
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos feet = ctx.npc().blockPosition();
        boolean room = false;
        boolean blocked = false;
        Desk best = null;
        double bestDist = Double.MAX_VALUE;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof MapRoomBuilding mapRoom) || !mapRoom.isValid()) continue;
            room = true;
            for (BlockPos table : mapRoom.getTables()) {
                if (ctx.mgr().getClaims().isClaimedByOther(table, self)) continue;
                BlockPos stand = table.equals(skip) ? null : mapRoom.getWalkTargetBeside(table, graph, feet);
                if (stand == null) {
                    blocked = true;
                    continue;
                }
                double dist = table.distSqr(feet);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = new Desk(mapRoom, table, stand);
                }
            }
        }
        if (best != null) return new Search(best, Trouble.NONE);
        return new Search(null, !room ? Trouble.NO_ROOM : blocked ? Trouble.NO_WAY : Trouble.ALL_TAKEN);
    }
}
