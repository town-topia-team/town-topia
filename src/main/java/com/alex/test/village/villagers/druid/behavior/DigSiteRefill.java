package com.alex.test.village.villagers.druid.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.DigSites;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.RefillOrder;
import com.alex.test.village.villagers.relichunter.SoilMix;
import com.alex.test.village.villagers.relichunter.behavior.RelicHunterActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The druid's side of a Dig Site: which cells of the pit to grow earth back
 * into, and the growing, one block at a time.
 *
 * <p>Lowest open cell first ({@link RefillOrder}), up to the dig line (the pit
 * floor as it was when the site was registered), never above it: a pit left
 * half-filled is still a pit and nobody is ever buried. The soil is the land's
 * own ({@link SoilMix}): sand in a desert, mud and clay in a swamp, mostly dirt
 * elsewhere; the five lowest layers get stone back where a Relic Hunter cuts it.
 * Rungs of the ladder below the dig line are grown over; the druid
 * takes each back to storage as a ladder.
 *
 * <p>A dug-out site (nothing left to brush) is filled whenever no one is in
 * the pit. One still being worked is filled only while no Relic Hunter has
 * held it for a minute, so the two jobs do not take turns a block at a time.
 */
final class DigSiteRefill {

    /** Added to a tile's squared distance from the gate: more than any ring is wide (512 tiles). */
    private static final double ON_THE_LADDER = 1.0e6;
    private static final double FAR_FROM_PIT = 1.0e7;

    private DigSiteRefill() {}

    /** The cells a druid would fill right now, in the order it fills them. */
    static List<BlockPos> scan(ServerLevel level, DigSiteBuilding site) {
        List<BlockPos> cells = new ArrayList<>();
        for (int[] cell : RefillOrder.order(new DigWorld(level), site.pitCells(), site.digLineY(), site.digLimitY())) {
            cells.add(new BlockPos(cell[0], cell[1], cell[2]));
        }
        return cells;
    }

    /** Whether a druid may start on this site now. */
    static boolean wanted(Activity.Context ctx, DigSiteBuilding site, boolean dugOutOnly) {
        long now = ctx.level().getGameTime();
        if (!site.isValid() || DigSites.yielded(site, now) || DigSites.wantedBack(site, now)) return false;
        boolean dugOut = RelicHunterActivity.dugOut(ctx.level(), ctx.mgr(), site);
        if (dugOutOnly && !dugOut) return false;
        if (!dugOut && DigSites.huntersAt(site, now) > 0) return false;
        return true;
    }

    /** Still open, so still something to grow back. */
    static boolean canFill(ServerLevel level, BlockPos pos) {
        return new DigWorld(level).open(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * Grows one block back: the land's soil for its depth, or its stone deep down
     * ({@link DigWorld#refillBlock}). What stood there drops at the druid's feet.
     *
     * @return 1 when a ladder rung was grown over (the druid takes it back to
     *         storage, as mine torches), else 0
     */
    static int fill(Activity.Context ctx, DigSiteBuilding site, BlockPos pos) {
        ServerLevel level = ctx.level();
        BlockState grown = DigWorld.refillBlock(level, site, pos,
                DigSites.stoneIsCut(ctx.mgr(), site, level.getGameTime()),
                new DigWorld(level).open(pos.getX(), pos.getY() - 1, pos.getZ()));
        BlockState old = level.getBlockState(pos);
        int rung = old.getBlock() instanceof net.minecraft.world.level.block.LadderBlock ? 1 : 0;
        // A torch, sign or rail somebody left in there: laid at the druid's feet, still, as one that rolled back into
        // the pit would be buried by the next block.
        List<ItemStack> left = rung > 0 || old.isAir() || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)
                ? List.of() : Block.getDrops(old, level, pos, level.getBlockEntity(pos));
        level.setBlock(pos, grown, 3);
        for (ItemStack drop : left) {
            if (drop.isEmpty()) continue;
            level.addFreshEntity(new ItemEntity(level, ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(), drop, 0, 0, 0));
        }
        ctx.mgr().noteBlockChanged(pos);
        DruidEffects.mineBlockGrown(level, pos, grown);
        return rung;
    }

    /**
     * A player or another villager anywhere in the pit, from the dig limit up
     * to head height over the rim: filling waits for them to leave.
     */
    static boolean someoneInside(Activity.Context ctx, DigSiteBuilding site) {
        AABB box = pitBox(site);
        if (box == null) return false;
        return !ctx.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != ctx.npc() && e.isAlive() && !e.isSpectator()
                        && (e instanceof Player || e instanceof NpcEntity)
                        && site.isPitCell(e.getBlockX(), e.getBlockZ())).isEmpty();
    }

    /**
     * Where the druid stands: at the edge of the pit, so what it scoops up falls
     * in. Of those rim tiles the one nearest the gate it can reach, the top of the
     * ladder only when there is no other; a rim tile further back is the fallback.
     */
    @Nullable
    static BlockPos standSpot(Activity.Context ctx, DigSiteBuilding site) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        BlockPos gate = site.getDoorPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos ladderTop = site.ladderTop();
        for (BlockPos tile : site.rimTiles()) {
            double dist = tile.distSqr(gate);
            if (!atEdge(site, tile)) dist += FAR_FROM_PIT;
            else if (tile.equals(ladderTop)) dist += ON_THE_LADDER;
            if (dist >= bestDist) continue;
            NavNode node = graph.nearestRoutable(tile, 0, 1);
            if (node == null) continue;
            best = node.feetPos();
            bestDist = dist;
        }
        if (best != null) return best;
        NavNode front = graph.nearestRoutable(gate, 1, 1);
        return front == null ? null : front.feetPos();
    }

    /** Whether the ground drops into the pit right beside this rim tile. */
    private static boolean atEdge(DigSiteBuilding site, BlockPos tile) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (site.isPitCell(tile.getX() + side.getStepX(), tile.getZ() + side.getStepZ())) return true;
        }
        return false;
    }

    /** The middle of the pit at its dig line, where the druid looks and its magic goes. */
    static Vec3 lookTarget(DigSiteBuilding site) {
        long sumX = 0, sumZ = 0;
        int n = 0;
        for (long cell : site.pitCells()) {
            sumX += Columns.x(cell);
            sumZ += Columns.z(cell);
            n++;
        }
        if (n == 0) return Vec3.atCenterOf(site.getDoorPos());
        return new Vec3(sumX / (double) n + 0.5, site.digLineY() + 1.0, sumZ / (double) n + 0.5);
    }

    @Nullable
    private static AABB pitBox(DigSiteBuilding site) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long cell : site.pitCells()) {
            minX = Math.min(minX, Columns.x(cell));
            maxX = Math.max(maxX, Columns.x(cell));
            minZ = Math.min(minZ, Columns.z(cell));
            maxZ = Math.max(maxZ, Columns.z(cell));
        }
        if (minX > maxX) return null;
        return new AABB(minX, site.digLimitY(), minZ, maxX + 1, site.rimY() + 2, maxZ + 1);
    }
}
