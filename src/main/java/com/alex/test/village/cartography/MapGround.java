package com.alex.test.village.cartography;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.building.Building;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Turns a place on the flat map into a tile to stand on. The map shows the village from above, so the highest tile
 * that can be walked to is the one meant: the walkway on a wall, not the cellar under it. Rooms and ranches are left
 * out. Made for one look: the ways may be others a moment later.
 */
public final class MapGround {

    /** How far beside the drawn place he may stand when it is a roof, a tree or a pond. */
    private static final int BESIDE = 6;
    private static final int ANY_HEIGHT = 512;

    @Nullable private final NavGraph graph;
    @Nullable private final Predicate<NavNode> reached;
    private final Predicate<NavNode> open;
    private final List<Building> rooms;

    /** What can be walked to from {@code from}. */
    public MapGround(VillageManager village, BlockPos from) {
        graph = village.getGraph();
        reached = NavReachability.reachableFrom(graph, from);
        open = OpenGround.openTest(village);
        rooms = new ArrayList<>(village.getBuildings());
    }

    /** The tile for a drawn place, or null when nobody gets near it. */
    @Nullable
    public BlockPos stand(int x, int z) {
        if (graph == null || reached == null) return null;
        NavNode[] best = {null};
        int[] bestAway = {Integer.MAX_VALUE};
        graph.forEachNodeInBox(new BlockPos(x, 0, z), BESIDE, ANY_HEIGHT, node -> {
            BlockPos pos = node.feetPos();
            // Right there and one block beside it count the same: the higher one wins.
            int away = Math.max(1, Math.max(Math.abs(pos.getX() - x), Math.abs(pos.getZ() - z)));
            if (away > bestAway[0] || away == bestAway[0] && best[0] != null && pos.getY() <= best[0].feetPos().getY()) return;
            if (!isOutside(node) || !open.test(node)) return;
            best[0] = node;
            bestAway[0] = away;
        });
        return best[0] == null ? null : best[0].feetPos();
    }

    /** Whether he can walk to this tile and it is in no room. */
    public boolean isOutside(NavNode node) {
        if (reached == null || !node.isRoutable() || node.portal || !reached.test(node)) return false;
        for (Building room : rooms) if (room.isNearRoom(node.feetPos())) return false;
        return true;
    }
}
