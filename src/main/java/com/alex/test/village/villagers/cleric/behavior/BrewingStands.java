package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerPause;
import com.alex.test.village.building.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BrewingStandBlock;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The brewing stands in a village's buildings, and which cleric works at which.
 * A stand counts when it can be worked from a tile of the room right beside it:
 * standing on the floor, or one block up on a table or a shelf ({@link Spot#high}).
 *
 * <p>In memory only. A village's stands are looked for at most every
 * {@link #RESCAN_TICKS}; whether the block is still there is asked anew each time.
 * What a player put into a stand is never read or touched.
 */
final class BrewingStands {

    /** One stand, the tile it is worked from, and whether it stands one block above that tile. */
    record Spot(BlockPos stand, BlockPos tile, boolean high) {}

    private record Scan(List<BlockPos> stands, long at) {}

    private record Claim(UUID cleric, long at) {}

    private static final int RESCAN_TICKS = 600;
    private static final int CLAIM_TICKS = 40;

    private static final Map<VillageManager, Scan> SCANS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<BlockPos, Claim>> CLAIMS = new WeakHashMap<>();

    private BrewingStands() {}

    /** The nearest stand nobody else works at, with a free tile beside it: an Infirmary's before any other. Null for none. */
    @Nullable
    static Spot nearest(Activity.Context ctx) {
        NavGraph graph = ctx.mgr().graph();
        if (graph == null) return null;
        ServerLevel level = ctx.level();
        UUID me = ctx.npc().getUUID();
        BlockPos from = ctx.npc().blockPosition();
        Spot best = null;
        double least = Double.MAX_VALUE;
        boolean bestIsHome = false;
        Set<BlockPos> infirmary = infirmaryStands(ctx.mgr());
        for (BlockPos stand : stands(ctx.mgr(), level)) {
            if (!isStand(level, stand) || !isFreeFor(level, stand, me)) continue;
            boolean home = infirmary.contains(stand);
            if (bestIsHome && !home) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int down = 0; down <= 1; down++) {
                    BlockPos tile = stand.relative(side).below(down);
                    double way = tile.distSqr(from);
                    if ((way < least || home && !bestIsHome) && isRoomTile(ctx.mgr(), tile) && isUsable(level, graph, tile, ctx.npc().getNpcId())) {
                        best = new Spot(stand, tile, down == 1);
                        least = way;
                        bestIsHome = home;
                    }
                }
            }
        }
        return best;
    }

    private static Set<BlockPos> infirmaryStands(VillageManager mgr) {
        Set<BlockPos> found = new java.util.HashSet<>();
        for (Building building : mgr.getBuildings()) {
            if (building.isValid() && building instanceof com.alex.test.village.building.InfirmaryBuilding infirmary) found.addAll(infirmary.getStands());
        }
        return found;
    }

    /** Takes the stand, or keeps it: call it every tick it is wanted. */
    static boolean keep(ServerLevel level, BlockPos stand, UUID cleric) {
        if (!isStand(level, stand) || !isFreeFor(level, stand, cleric)) return false;
        CLAIMS.computeIfAbsent(level, l -> new HashMap<>()).put(stand, new Claim(cleric, level.getGameTime()));
        return true;
    }

    static void release(ServerLevel level, BlockPos stand, UUID cleric) {
        Map<BlockPos, Claim> claims = CLAIMS.get(level);
        Claim claim = claims == null ? null : claims.get(stand);
        if (claim != null && claim.cleric().equals(cleric)) claims.remove(stand);
    }

    /** The stand this cleric works at now, or null. */
    @Nullable
    static BlockPos of(ServerLevel level, UUID cleric) {
        Map<BlockPos, Claim> claims = CLAIMS.get(level);
        if (claims == null) return null;
        for (Map.Entry<BlockPos, Claim> claim : claims.entrySet()) {
            if (claim.getValue().cleric().equals(cleric) && level.getGameTime() - claim.getValue().at() <= CLAIM_TICKS) return claim.getKey();
        }
        return null;
    }

    private static boolean isFreeFor(ServerLevel level, BlockPos stand, UUID cleric) {
        Map<BlockPos, Claim> claims = CLAIMS.get(level);
        Claim claim = claims == null ? null : claims.get(stand);
        return claim == null || claim.cleric().equals(cleric)
                || VillagerPause.stale(claim.cleric(), claim.at(), CLAIM_TICKS, level.getGameTime());
    }

    private static boolean isStand(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof BrewingStandBlock;
    }

    private static boolean isRoomTile(VillageManager mgr, BlockPos tile) {
        for (Building building : mgr.getBuildings()) if (building.isValid() && building.getNavMeshBlocks().contains(tile)) return true;
        return false;
    }

    static boolean isUsable(ServerLevel level, NavGraph graph, BlockPos tile, @Nullable UUID me) {
        NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        return node != null && node.isRoutable() && (me == null || StandClaims.isFreeFor(level, tile, me));
    }

    /** Every stand beside a floor tile of a valid building, at foot height or one up. */
    private static List<BlockPos> stands(VillageManager mgr, ServerLevel level) {
        long now = level.getGameTime();
        Scan scan = SCANS.get(mgr);
        if (scan != null && now >= scan.at() && now - scan.at() < RESCAN_TICKS) return scan.stands();
        Set<BlockPos> found = new LinkedHashSet<>();
        for (Building building : mgr.getBuildings()) {
            if (!building.isValid()) continue;
            for (BlockPos tile : building.getNavMeshBlocks()) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos beside = tile.relative(side);
                    if (isStand(level, beside)) found.add(beside.immutable());
                    if (isStand(level, beside.above())) found.add(beside.above().immutable());
                }
            }
        }
        scan = new Scan(new ArrayList<>(found), now);
        SCANS.put(mgr, scan);
        return scan.stands();
    }
}
