package com.alex.test.village.villagers.cartographer;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.building.Building;
import com.alex.test.village.cartography.SurveyGrid;
import com.alex.test.village.cartography.VillageMap;
import com.alex.test.village.cartography.VillageMaps;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Where a Cartographer goes to look next: the part of the village nobody looked at for the longest. */
public final class SurveyPlan {

    /** Further out than this from a part's middle he does not look for ground to stand on before he settles for less. */
    private static final int NEAR = 48;
    private static final int FAR = 160;
    /** Up or down from the Town Hall: hills and valleys, not the bottom of a mine. */
    private static final int HEIGHT = 48;

    private SurveyPlan() {}

    /** A part of the land and the tile he looks at it from. */
    public record Stop(SurveyGrid.Part part, BlockPos stand) {}

    /** The next stop of today's round, or null when he has seen everything today. Claims nothing. */
    @Nullable
    public static Stop next(Activity.Context ctx, VillageMap map) {
        int[] land = ctx.mgr().landChunks();
        if (land == null) return null;
        UUID self = ctx.model().npcId;
        long today = VillageMaps.today(ctx.level());
        BlockPos feet = ctx.npc().blockPosition();
        SurveyGrid.Part best = null;
        long bestDay = Long.MAX_VALUE;
        double bestDist = Double.MAX_VALUE;
        for (SurveyGrid.Part part : SurveyGrid.parts(land, CartographerBalance.partSize(ctx.brain().cartographerSkillLevel()))) {
            long day = lastLooked(map, part);
            if (day >= today || ctx.mgr().getClaims().isClaimedByOther(claim(part), self)) continue;
            double dx = part.middleX() - feet.getX(), dz = part.middleZ() - feet.getZ();
            double dist = dx * dx + dz * dz;
            if (day < bestDay || day == bestDay && dist < bestDist) {
                best = part;
                bestDay = day;
                bestDist = dist;
            }
        }
        return best == null ? null : new Stop(best, stand(ctx, best));
    }

    /** The day of the part's chunk that was looked at longest ago. */
    private static long lastLooked(VillageMap map, SurveyGrid.Part part) {
        long oldest = Long.MAX_VALUE;
        for (int x = part.minX(); x <= part.maxX(); x++) {
            for (int z = part.minZ(); z <= part.maxZ(); z++) oldest = Math.min(oldest, map.lookedDay(x, z));
        }
        return oldest;
    }

    /** What he holds while he is on his way to a part, so two Cartographers never walk to the same one. */
    public static BlockPos claim(SurveyGrid.Part part) {
        return new BlockPos(part.middleX(), -2032, part.middleZ());
    }

    /**
     * The open ground he can walk to nearest the part's middle: no rooms, no ranches. A part he can't get into (a lake,
     * a cliff) is looked at from the nearest place he can reach, at the worst from where he is.
     */
    private static BlockPos stand(Activity.Context ctx, SurveyGrid.Part part) {
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos feet = ctx.npc().blockPosition();
        if (graph == null) return feet;
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, feet);
        if (reached == null) return feet;
        BlockPos hall = ctx.mgr().getBellPos();
        BlockPos middle = new BlockPos(part.middleX(), hall == null ? feet.getY() : hall.getY(), part.middleZ());
        Predicate<NavNode> open = OpenGround.openTest(ctx.mgr());
        List<Building> rooms = new ArrayList<>(ctx.mgr().getBuildings());
        BlockPos near = nearest(graph, reached, middle, NEAR, open, rooms);
        if (near != null) return near;
        BlockPos far = nearest(graph, reached, middle, FAR, open, rooms);
        return far != null ? far : feet;
    }

    @Nullable
    private static BlockPos nearest(NavGraph graph, Predicate<NavNode> reached, BlockPos middle, int radius,
                                    Predicate<NavNode> open, List<Building> rooms) {
        NavNode[] best = {null};
        double[] bestDist = {Double.MAX_VALUE};
        graph.forEachNodeInBox(middle, radius, HEIGHT, node -> {
            BlockPos pos = node.feetPos();
            double dx = pos.getX() - middle.getX(), dz = pos.getZ() - middle.getZ();
            // Ground a little higher up is worth a few steps: he sees more, and it is seldom a cellar.
            double dist = dx * dx + dz * dz - (pos.getY() - middle.getY()) * 4.0;
            if (dist >= bestDist[0] || !node.isRoutable() || !reached.test(node) || !open.test(node)) return;
            for (Building room : rooms) if (room.isNearRoom(pos)) return;
            best[0] = node;
            bestDist[0] = dist;
        });
        return best[0] == null ? null : best[0].feetPos();
    }
}
