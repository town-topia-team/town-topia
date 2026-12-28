package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.VillagerPause;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.BedEdge;
import com.alex.test.village.brain.BedRoom;
import com.alex.test.village.brain.SickBedActivity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerRegistry;
import com.alex.test.village.villagers.cleric.rescue.SickBedRules;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The beds of a village's Infirmary: who goes to one ({@link #wants}), and who has which. What he does there is
 * {@link SickBedActivity}; what the cleric does beside it, {@link BedCare}. In memory only: after a reload
 * whoever lay there gets up, finds he is still hurt, and lies down again.
 */
public final class SickBeds {

    /** @param low a block right above the bed: he can only lie flat in it, and nobody can work beside him */
    public record Spot(BlockPos bed, BlockPos tile, boolean low) {}

    private record Claim(UUID patient, long at) {}

    private static final int CLAIM_TICKS = 40, LOOK_TICKS = 20;

    private static final Map<ServerLevel, Map<BlockPos, Claim>> CLAIMS = new WeakHashMap<>();
    /** Until when somebody does not try again. */
    private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>();

    private SickBeds() {}

    /** Asked every tick, looked at once a second: he is hurt, all is quiet, and there is a free bed he can get to. */
    public static boolean wants(Activity.Context ctx) {
        return Math.floorMod(ctx.level().getGameTime() + ctx.model().npcId.hashCode(), LOOK_TICKS) == 0 && wantsNow(ctx);
    }

    /** The same without waiting for his second: right before he goes to bed at home. Beside his own bed he is in it on the next tick. */
    public static boolean wantsNow(Activity.Context ctx) {
        ServerLevel level = ctx.level();
        NpcEntity npc = ctx.npc();
        long now = level.getGameTime();
        boolean fell = KnockedDown.fellToday(npc);
        if (!SickBedRules.goes(npc.getHealth(), npc.getMaxHealth(), fell)) return false;
        // The cleric has its bottles, and nobody would be up to look after it.
        if (npc.getProfession() == Profession.CLERIC || npc.knockedDown() != null || !npc.onGround() || npc.isInWaterOrBubble()) return false;
        Long until = NOT_BEFORE.get(npc.getUUID());
        if (until != null && now < until) return false;
        if (!isQuiet(ctx)) return false;
        if (ctx.brain().careHoldActive() || !fell && ClericCare.hasClericNear(npc, level, SickBedRules.CLERIC_NEAR)) return false;
        // One saved today too: with half the watch in bed already he waits his turn.
        if (npc.getProfession().isDefender() && VillagerRegistry.shouldWorkNow(npc.getProfession(), ctx) && !mayLeaveWatch(ctx)) return false;
        return find(ctx) != null;
    }

    /** No bell, no raid, nobody after him, and no monster near. */
    public static boolean isQuiet(Activity.Context ctx) {
        NpcEntity npc = ctx.npc();
        if (GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level()) || ctx.mgr().raids().inProgress()) return false;
        if (npc.getProfession().isDefender()
                && (GuardAlertSystem.isOnAlert(npc) || npc.isCombatReady() || npc.getTarget() != null || GuardAlertSystem.hasEmergencyForGuard(ctx))) return false;
        return ClericCallOut.nearestMonster(ctx.level(), npc, SickBedRules.MONSTER_NEAR) == null;
    }

    private static boolean mayLeaveWatch(Activity.Context ctx) {
        int onDuty = 0, inBed = 0;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity other = model.puppet();
            if (other == null || !other.isAlive() || !other.getProfession().isDefender()) continue;
            if (!VillagerRegistry.shouldWorkNow(other.getProfession(), new Activity.Context(model.brain(), model, ctx.mgr(), ctx.level(), other))) continue;
            onDuty++;
            if (other != ctx.npc() && SickBedActivity.of(other) != null) inBed++;
        }
        return inBed < SickBedRules.guardsInBed(onDuty);
    }

    /** The nearest free bed with a free tile beside it, one with room above it before any other; null for none. */
    @Nullable
    public static Spot find(Activity.Context ctx) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return null;
        ServerLevel level = ctx.level();
        NpcEntity npc = ctx.npc();
        BlockPos from = npc.blockPosition();
        Spot best = null;
        double least = Double.MAX_VALUE;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!building.isValid() || !(building instanceof InfirmaryBuilding infirmary)) continue;
            for (BlockPos bed : infirmary.getPatientBeds()) {
                Direction pillow = pillowSide(level, bed);
                if (pillow == null || !isFreeFor(level, bed, npc)) continue;
                boolean low = !BedRoom.hasHeadroom(level, bed);
                if (low && best != null && !best.low()) continue;
                BlockPos tile = infirmary.getWalkTargetBesideBed(level, bed, graph, from, at -> isWayIn(ctx, graph, bed, pillow, low, at));
                if (tile == null || ctx.model().hasRecentMoveFailure(tile)) continue;
                double way = tile.distSqr(from);
                if (best == null || best.low() && !low || way < least) {
                    best = new Spot(bed.immutable(), tile.immutable(), low);
                    least = way;
                }
            }
        }
        return best;
    }

    /** One can sit down on the bed from there, and nobody stands there. */
    private static boolean isWayIn(Activity.Context ctx, NavGraph graph, BlockPos bed, Direction pillow, boolean low, BlockPos tile) {
        NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
        if (node == null || !node.isRoutable() || node.climb || tile.getY() != bed.getY()) return false;
        BedEdge edge = BedEdge.at(bed.getX(), bed.getZ(), pillow.getStepX(), pillow.getStepZ(), tile.getX(), tile.getZ());
        return edge != null && (!low || edge.low()) && StandClaims.isFreeFor(ctx.level(), tile, ctx.npc().getUUID());
    }

    /** The way from the bed's foot to its pillow; null where no bed's head stands (any more). */
    @Nullable
    public static Direction pillowSide(ServerLevel level, BlockPos bed) {
        if (!level.isLoaded(bed)) return null;
        BlockState state = level.getBlockState(bed);
        return state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD ? state.getValue(BedBlock.FACING) : null;
    }

    /** Takes the bed, or keeps it: called every tick he is on his way or in it. False: it is somebody else's, or gone. */
    public static boolean keep(ServerLevel level, BlockPos bed, NpcEntity patient) {
        if (pillowSide(level, bed) == null || !isFreeFor(level, bed, patient)) return false;
        CLAIMS.computeIfAbsent(level, l -> new HashMap<>()).put(bed, new Claim(patient.getUUID(), level.getGameTime()));
        return true;
    }

    public static void release(ServerLevel level, BlockPos bed, NpcEntity patient) {
        Map<BlockPos, Claim> claims = CLAIMS.get(level);
        Claim claim = claims == null ? null : claims.get(bed);
        if (claim != null && claim.patient().equals(patient.getUUID())) claims.remove(bed);
    }

    /** Nobody else has it, and nobody lies in it (a player may). */
    /** Free for him, or for anybody ({@code patient} null). */
    static boolean isFreeFor(ServerLevel level, BlockPos bed, @Nullable NpcEntity patient) {
        Map<BlockPos, Claim> claims = CLAIMS.get(level);
        Claim claim = claims == null ? null : claims.get(bed);
        if (claim != null && (patient == null || !claim.patient().equals(patient.getUUID()))
                && !VillagerPause.stale(claim.patient(), claim.at(), CLAIM_TICKS, level.getGameTime())) return false;
        BlockState state = level.getBlockState(bed);
        return state.getBlock() instanceof BedBlock && !state.getValue(BedBlock.OCCUPIED)
                || patient != null && patient.getSleepingPos().filter(bed::equals).isPresent();
    }

    /** He does not try again for {@code ticks}. */
    public static void notFor(NpcEntity patient, int ticks) {
        long now = patient.level().getGameTime();
        NOT_BEFORE.put(patient.getUUID(), now + ticks);
        if (NOT_BEFORE.size() > 256) NOT_BEFORE.values().removeIf(until -> until < now);
    }

    /**
     * Whether the cleric leaves him to his bed: on his way there and still some way off, just getting in or out,
     * or in one it cannot work beside (a child, a block right above it). One nearly dead it never leaves.
     */
    static boolean isLeftToBed(NpcEntity npc) {
        SickBedActivity bed = SickBedActivity.of(npc);
        return bed != null && !(ClericCare.needsBottleNow(npc) && !npc.isSleeping()) && !bed.isWorthComing();
    }

    /** The world was left: nothing of it stays for the next one. */
    public static void clearAll() {
        CLAIMS.clear();
        NOT_BEFORE.clear();
        SickBedActivity.clearAll();
    }
}
