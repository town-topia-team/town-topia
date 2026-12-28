package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.EveningActivity;
import com.alex.test.village.brain.PairDanceActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.building.BuildingAccess;
import com.alex.test.village.golem.waking.GolemWaking;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who comes to lend a hand with a statue. Up to three short visits while it is carved ({@link GolemHelpActivity}); one is
 * enough for the golem to take after its helper. A carved statue nobody helped with yet waits for one, as long as
 * somebody of that job lives here and finds a way to it.
 */
public final class GolemHelping {

    /** Broken off this often, the statue does without. */
    private static final int GIVES_UP_AFTER = 4;
    private static final int LOOKS_EVERY = 200, AGAIN_AFTER = 600, LAST_CALL = 10500;

    /** In memory only. */
    private static final Map<UUID, Integer> FAILED = new HashMap<>();
    private static final Map<UUID, Long> NEXT = new HashMap<>();
    /** The statues somebody is on the way to or at, and when that was last so. */
    private static final Map<UUID, Long> COMING = new HashMap<>();

    private GolemHelping() {}

    @Nullable
    public static Profession job(GolemHelper helper) {
        return switch (helper) {
            case NONE -> null;
            case BLACKSMITH -> Profession.BLACKSMITH;
            case ENCHANTER -> Profession.ENCHANTER;
            case CLERIC -> Profession.CLERIC;
            case BARD -> Profession.BARD;
        };
    }

    public static boolean livesHere(VillageManager village, GolemHelper helper) {
        Profession job = job(helper);
        if (job == null) return false;
        for (VillagerModel model : village.getVillagers()) if (model.brain().profession() == job) return true;
        return false;
    }

    /** Whether this statue should not be woken yet because its helper has still to come. */
    public static boolean waitsForHelper(VillageManager village, GolemStatue statue) {
        return isComing(village.getLevel(), statue.id())
                || statue.helps() == 0 && livesHere(village, statue.helper()) && FAILED.getOrDefault(statue.id(), 0) < GIVES_UP_AFTER;
    }

    private static boolean isComing(ServerLevel level, UUID statue) {
        return level != null && level.getGameTime() - COMING.getOrDefault(statue, Long.MIN_VALUE / 2) <= 40;
    }

    /** Called every tick of a visit: one that just vanished with its villager holds nothing up. */
    static void coming(ServerLevel level, UUID statue) {
        COMING.put(statue, level.getGameTime());
    }

    static void look(MinecraftServer server) {
        if (server.getTickCount() % LOOKS_EVERY != 0) return;
        GolemBook book = GolemBook.get(server);
        for (VillageManager village : VillageManagerRegistry.get(server).all()) {
            ServerLevel level = village.getLevel();
            // Not in the evening: that is the villagers' own.
            if (level == null || Math.floorMod(level.getDayTime(), 24000L) > LAST_CALL || GuardAlertSystem.isVillageAlarmed(village, level)) continue;
            for (GolemStatue statue : book.statues(village.getVillageId())) {
                if (statue.helper() == GolemHelper.NONE || !GolemHelpTimes.isTimeFor(statue.helps(), statue.shaped(), GolemCarving.WHOLE) || isComing(level, statue.id())
                        || !statue.dimension().equals(level.dimension()) || !statue.isLoaded(level) || GolemWaking.isOn(statue.id())
                        || level.getGameTime() < NEXT.getOrDefault(statue.id(), Long.MIN_VALUE)
                        || FAILED.getOrDefault(statue.id(), 0) >= GIVES_UP_AFTER) continue;
                ask(level, village, statue);
            }
        }
    }

    private static void ask(ServerLevel level, VillageManager village, GolemStatue statue) {
        VillagerModel best = null;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain().profession() != job(statue.helper())) continue;
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level || GolemWaking.of(npc) != null || com.alex.test.village.golem.upgrade.GolemFitting.of(npc) != null || !model.brain().isFreeToChat()
                    || model.brain().currentActivity() instanceof PairDanceActivity || model.brain().currentActivity() instanceof EveningActivity || model.brain().currentActivity() instanceof GolemHelpActivity
                    || model.brain().currentActivity() instanceof WorkActivity work && !work.allowsRoutineInterruption()) continue;
            if (best == null || npc.distanceToSqr(statue.base().getCenter()) < best.puppet().distanceToSqr(statue.base().getCenter())) best = model;
        }
        if (best == null) return;
        BlockPos spot = spot(level, village.getGraph(), statue, best.puppet());
        if (spot == null) {
            if (statue.finished()) ended(level, statue.id(), false, false);     // before that its arms may just not be there yet
            return;
        }
        coming(level, statue.id());
        StandClaims.claim(level, spot, best.puppet().getUUID());
        best.brain().forceActivity(new GolemHelpActivity(statue, spot));
    }

    /** Close before the statue or behind it, as far from the Sculptor as there is room. */
    @Nullable
    private static BlockPos spot(ServerLevel level, NavGraph graph, GolemStatue statue, NpcEntity helper) {
        Direction front = statue.front(), side = front.getClockWise();
        BlockPos ahead = statue.base().relative(front), behind = statue.base().relative(front, -1), best = null;
        double most = -1;
        for (BlockPos spot : new BlockPos[]{ahead.relative(side), ahead.relative(side, -1), ahead, behind, behind.relative(side), behind.relative(side, -1)}) {
            if (!StandClaims.isFreeFor(level, spot, helper.getUUID())
                    || !level.getBlockState(facing(statue, spot).above()).is(Blocks.IRON_BLOCK)
                    || !BuildingAccess.isUsableNode(graph.nodeAt(spot.getX(), spot.getY(), spot.getZ()))) continue;
            double room = 9;
            for (NpcEntity other : level.getEntitiesOfClass(NpcEntity.class, new net.minecraft.world.phys.AABB(statue.base()).inflate(3)))
                if (other != helper) room = Math.min(room, other.distanceToSqr(spot.getBottomCenter()));
            // The front is what players see: behind it only for want of room before it.
            if (spot.getX() * front.getStepX() + spot.getZ() * front.getStepZ() < statue.base().getX() * front.getStepX() + statue.base().getZ() * front.getStepZ()) room -= 2;
            else if (room >= 3) room += 9;
            if (room > most) {
                most = room;
                best = spot;
            }
        }
        return best;
    }

    /** The foot of the statue's block straight before somebody on {@code spot}; his hands are on the one above it. */
    static BlockPos facing(GolemStatue statue, BlockPos spot) {
        BlockPos base = statue.base(), before = base;
        Direction side = statue.front().getClockWise();
        double nearest = Double.MAX_VALUE;
        for (BlockPos pos : new BlockPos[]{base, base.relative(side), base.relative(side, -1)}) {
            double far = pos.distSqr(spot);
            if (far > 0 && far < nearest && (pos.getX() == spot.getX() || pos.getZ() == spot.getZ())) {
                nearest = far;
                before = pos;
            }
        }
        return before;
    }

    /** The visit is over, one way or the other. */
    static void ended(ServerLevel level, UUID statue, boolean helped, boolean unwanted) {
        COMING.remove(statue);
        if (unwanted) return;                                        // somebody else is asked by now: nobody's failure
        NEXT.put(statue, level.getGameTime() + AGAIN_AFTER);
        if (helped) FAILED.remove(statue);
        else FAILED.merge(statue, 1, Integer::sum);
    }

    /** Another job was asked for: what went wrong with the one before does not count. */
    public static void askedAnew(UUID statue) {
        FAILED.remove(statue);
        NEXT.remove(statue);
    }

    public static void forgetAll() {
        FAILED.clear();
        NEXT.clear();
        COMING.clear();
    }
}
