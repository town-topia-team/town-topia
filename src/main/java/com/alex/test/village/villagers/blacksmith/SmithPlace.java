package com.alex.test.village.villagers.blacksmith;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.CraftingStation;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ForgeBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SmithingTableBlock;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * What one smith has to himself during a work session: a forge while there are enough of them, and in it the block he
 * works at and the tile he stands on. All three are claims in the village's {@link com.alex.test.village.ClaimsRegistry},
 * which also lets them go when he dies or is unloaded. Every smith used to go to the first forge's first anvil and
 * furnace, so two of them stood inside each other.
 *
 * <p>The tile is claimed apart from the block: in a small forge the tile before the furnace is also one beside the anvil.
 */
public final class SmithPlace {

    /** What he needs a place at. */
    public enum Use { ANVIL, SMITHING, FURNACE }

    /**
     * MINE: it is his (or, only asked, he could have it). BUSY: other smiths have it, or he could not get there a moment
     * ago. NONE: there is none he can stand at.
     */
    public enum Access { MINE, BUSY, NONE }

    /** Two minutes of waiting in all before he gives up, as at a crafting table ({@link CraftingStation}). */
    private static final int MAX_WAIT_TICKS = 20 * 120;
    /** He turns to the busy station only when it is this close. */
    private static final double WATCH_DIST_SQ = 8.0 * 8.0;

    private record Spot(Access access, @Nullable ForgeBuilding forge, @Nullable BlockPos station, @Nullable BlockPos stand) {}

    /** The claims he holds: the forge ({@link #seatOf}), the block, the tile. */
    @Nullable private BlockPos seat;
    @Nullable private BlockPos station;
    @Nullable private BlockPos stand;
    /** The forge {@link #station} is in: his own, but for a smithing table only the first forge has. */
    @Nullable private ForgeBuilding stationForge;

    /** The station he waits for and watches; null while he does not wait. */
    @Nullable private BlockPos watched;
    @Nullable private MoveActivity waitWalk;
    /** The last step onto the waiting tile's middle: a walk may end a tile short, on one where somebody works. */
    @Nullable private CraftingStation waitStep;
    private int waited;

    // =========================================================================
    // Which forge
    // =========================================================================

    /**
     * The forge {@code smith} works in: the one he holds, else the first nobody holds, else (more smiths than forges)
     * the first. A lone smith's is always the village's first. Only asks, claims nothing.
     */
    @Nullable
    public static ForgeBuilding forgeOf(VillageManager mgr, UUID smith) {
        ForgeBuilding first = null;
        ForgeBuilding free = null;
        for (Building building : mgr.getBuildings()) {
            if (!(building instanceof ForgeBuilding forge) || !forge.isValid()) continue;
            if (smith.equals(mgr.getClaims().holder(seatOf(forge)))) return forge;
            if (first == null) first = forge;
            if (free == null && isFree(mgr, smith, seatOf(forge))) free = forge;
        }
        return free != null ? free : first;
    }

    /**
     * Whose smithing table a smith of {@code forge} uses: his own forge's, else the first forge's, where every smith
     * went when there was no second one; null when neither has one.
     */
    @Nullable
    public static ForgeBuilding tableForge(VillageManager mgr, ForgeBuilding forge) {
        if (forge.getSmithingTablePos() != null) return forge;
        for (Building building : mgr.getBuildings()) {
            if (building instanceof ForgeBuilding first && first.isValid()) {
                return first.getSmithingTablePos() != null ? first : null;
            }
        }
        return null;
    }

    /** {@link #forgeOf} for this smith, now claimed for the session when it is free. */
    @Nullable
    public ForgeBuilding forge(Activity.Context ctx) {
        ForgeBuilding forge = forgeOf(ctx.mgr(), ctx.model().npcId);
        BlockPos wanted = forge == null ? null : seatOf(forge);
        if (seat != null && !seat.equals(wanted)) letGo(ctx, seat);
        seat = wanted != null && claim(ctx, wanted) ? wanted : null;
        return forge;
    }

    // =========================================================================
    // The block and the tile
    // =========================================================================

    /** The block he works at, while he has one. */
    @Nullable public BlockPos station() { return station; }

    /** The tile he works it from. */
    @Nullable public BlockPos stand() { return stand; }

    /** The forge the block is in. */
    @Nullable public ForgeBuilding stationForge() { return stationForge; }

    /** What {@link #take} would answer now; claims nothing. */
    public Access look(Activity.Context ctx, ForgeBuilding forge, Use use) {
        return find(ctx, forge, use).access();
    }

    /**
     * Claims a block for {@code use} and the tile to work it from, letting go of any other he had: the one he is at,
     * else the first in the forge's order that is free. Unless it answers MINE he holds neither afterwards.
     */
    public Access take(Activity.Context ctx, ForgeBuilding forge, Use use) {
        Spot spot = find(ctx, forge, use);
        if (spot.access() != Access.MINE) {
            leave(ctx);
            return spot.access();
        }
        endWait(ctx);
        if (station != null && !station.equals(spot.station())) letGo(ctx, station);
        if (stand != null && !stand.equals(spot.stand())) letGo(ctx, stand);
        station = spot.station();
        stand = spot.stand();
        stationForge = spot.forge();
        claim(ctx, station);
        claim(ctx, stand);
        waited = 0;
        return Access.MINE;
    }

    /** He walks off: the block and the tile are the next smith's. The forge stays his. */
    public void leave(Activity.Context ctx) {
        endWait(ctx);
        if (station != null) letGo(ctx, station);
        if (stand != null) letGo(ctx, stand);
        station = null;
        stand = null;
        stationForge = null;
    }

    /** The end of his work session, however it ends: everything goes. */
    public void release(Activity.Context ctx) {
        leave(ctx);
        if (seat != null) letGo(ctx, seat);
        seat = null;
        waited = 0;
    }

    private Spot find(Activity.Context ctx, ForgeBuilding own, Use use) {
        ForgeBuilding forge = use == Use.SMITHING ? tableForge(ctx.mgr(), own) : own;
        if (forge == null) return new Spot(Access.NONE, null, null, null);
        List<BlockPos> stations = stations(forge, use);
        // Between two jobs at the same kind of block he stays where he is.
        if (station != null && stations.contains(station)) {
            Spot here = spotAt(ctx, forge, station, use);
            if (here.access() == Access.MINE) return here;
        }
        Access access = Access.NONE;
        for (BlockPos pos : stations) {
            Spot spot = spotAt(ctx, forge, pos, use);
            if (spot.access() == Access.MINE) return spot;
            if (spot.access() == Access.BUSY) access = Access.BUSY;
        }
        return new Spot(access, forge, null, null);
    }

    private static Spot spotAt(Activity.Context ctx, ForgeBuilding forge, BlockPos pos, Use use) {
        UUID me = ctx.model().npcId;
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos from = ctx.npc().blockPosition();
        // The room's list is as old as its last scan: the block may be broken since.
        if (!isUse(ctx.level().getBlockState(pos).getBlock(), use)
                || forge.getStandBeside(ctx.level(), pos, graph, from) == null) {
            return new Spot(Access.NONE, forge, null, null);
        }
        // A tile he just failed to walk to is out for half a minute, and asking for it again starts that anew
        // (VillagerModel): he takes another furnace or another side of it, or waits as for a busy one.
        BlockPos feet = NavGraph.feetCell(ctx.npc());
        BlockPos stand = !isFree(ctx.mgr(), me, pos) ? null
                : forge.getStandBeside(ctx.level(), pos, graph, from, tile -> isFree(ctx.mgr(), me, tile)
                        && (tile.equals(feet) || !ctx.model().isGoalBlacklisted(tile)));
        return stand == null ? new Spot(Access.BUSY, forge, null, null) : new Spot(Access.MINE, forge, pos, stand);
    }

    private static List<BlockPos> stations(ForgeBuilding forge, Use use) {
        return switch (use) {
            case ANVIL -> forge.getAnvils();
            case SMITHING -> forge.getSmithingTables();
            case FURNACE -> forge.getFurnaces();
        };
    }

    private static boolean isUse(Block block, Use use) {
        return switch (use) {
            case ANVIL -> block instanceof AnvilBlock;
            case SMITHING -> block instanceof SmithingTableBlock;
            case FURNACE -> block instanceof AbstractFurnaceBlock;
        };
    }

    // =========================================================================
    // Waiting his turn
    // =========================================================================

    /**
     * A tick of waiting for a {@code use} that {@link #look} says is busy: hands empty, he goes to a tile of the forge
     * where nobody works, stands there and watches (in a forge too small for one he stays where he is).
     *
     * @return false once he has waited {@link #MAX_WAIT_TICKS}, all waits since he last had a place together
     */
    public boolean keepWaiting(Activity.Context ctx, ForgeBuilding own, Use use) {
        if (watched == null) startWaiting(ctx, own, use);
        if (waitWalk != null) {
            Activity.Status status = waitWalk.tickOuter(ctx);
            if (status != Activity.Status.RUNNING) {
                waitWalk.stop(ctx);
                waitWalk = null;
                if (status == Activity.Status.DONE) waitStep = new CraftingStation(watched);
            }
        } else if (waitStep != null) {
            if (waitStep.settle(ctx, stand)) waitStep = null;
        } else if (watched != null && ctx.npc().blockPosition().distSqr(watched) <= WATCH_DIST_SQ) {
            CraftingStation.face(ctx.npc(), watched);
        }
        if (++waited < MAX_WAIT_TICKS) return true;
        leave(ctx);
        waited = 0;
        return false;
    }

    /** Whether he is on his way to where he waits. */
    public boolean isWalkingToWait() {
        return waitWalk != null;
    }

    private void startWaiting(Activity.Context ctx, ForgeBuilding own, Use use) {
        leave(ctx);
        ctx.model().stopMoving();
        ctx.npc().setCookProp(ItemStack.EMPTY);
        ForgeBuilding forge = use == Use.SMITHING ? tableForge(ctx.mgr(), own) : own;
        List<BlockPos> stations = forge == null ? List.of() : stations(forge, use);
        if (stations.isEmpty()) return;
        watched = stations.get(0);
        BlockPos feet = NavGraph.feetCell(ctx.npc());
        BlockPos aside = forge.getWaitingTile(watched, ctx.mgr().getGraph(), feet,
                tile -> isFree(ctx.mgr(), ctx.model().npcId, tile));
        if (aside == null || !claim(ctx, aside)) return;
        stand = aside;
        if (feet.equals(aside)) waitStep = new CraftingStation(watched);
        else waitWalk = new MoveActivity(aside, VillagerModel.WALK_SPEED, true);
    }

    private void endWait(Activity.Context ctx) {
        watched = null;
        waitStep = null;
        if (waitWalk == null) return;
        waitWalk.stop(ctx);
        waitWalk = null;
        ctx.model().stopMoving();
    }

    // =========================================================================
    // Claims
    // =========================================================================

    /** The spot that stands for the whole forge in the claims: its item frame, which nobody claims for anything else. */
    private static BlockPos seatOf(ForgeBuilding forge) {
        return forge.getItemFramePos() != null ? forge.getItemFramePos() : forge.getDoorPos();
    }

    /** Claims {@code pos}, also from a smith that vanished without letting go; again and again is fine. */
    private static boolean claim(Activity.Context ctx, BlockPos pos) {
        return new CraftingStation(pos).tryClaim(ctx);
    }

    private static void letGo(Activity.Context ctx, BlockPos pos) {
        ctx.mgr().getClaims().release(pos, ctx.model().npcId);
    }

    /** Whether {@code smith} (or an enchanter) could have {@code pos}: nobody holds it, he does, or someone who is gone. */
    public static boolean isFree(VillageManager mgr, UUID smith, BlockPos pos) {
        UUID holder = mgr.getClaims().holder(pos);
        if (holder == null || holder.equals(smith)) return true;
        VillagerModel other = mgr.getModel(holder);
        NpcEntity body = other == null ? null : other.puppet();
        return body == null || !body.isAlive();
    }
}
