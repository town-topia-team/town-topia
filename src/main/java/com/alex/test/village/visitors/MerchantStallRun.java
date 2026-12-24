package com.alex.test.village.visitors;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.merchant.StallVisit;
import com.alex.test.entity.merchant.stall.StallFit;
import com.alex.test.entity.merchant.stall.StallPlan;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.VanillaNavCount;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.building.StallSpaceReader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.WeakHashMap;

/**
 * The real merchant runs his stall (project 2 R4, docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md):
 * once he has walked in ({@link MerchantLogic}'s approach) his visit starts ({@link StallVisit}: sign, stand, unpack,
 * trade, strolls) at the village's stall, or on a square by the Town Hall when it has none. Every walk of it goes on
 * the village walker; the routine's own time limit ends any walk by putting him there. He packs up before the evening
 * or his leaving ({@code VisitorEntity.closeStall}). A visit is not saved: after a reload he walks back and unpacks.
 */
public final class MerchantStallRun {

    private MerchantStallRun() {}

    private static final float WALK_SPEED = 0.5f;
    /** Steps inside his stall and the last stretch of a walk: steered straight at the spot. */
    private static final float STEP_SPEED = 0.45f;
    private static final double LAST_STEP = 1.5;
    /** Starts his visit from this close to his stand (blocks); farther, he walks back in first. */
    private static final double START_RANGE = 12.0;

    private static final WeakHashMap<VisitorEntity, State> STATES = new WeakHashMap<>();
    private static final TravelerGraphWalk WALK = new TravelerGraphWalk("MerchantStall");

    private static final class State {
        /** No stall today: he trades where he stands (no floor to set up on, or he could not get back). */
        boolean noStall;
        int walkBacks;
        int stepTicks;
        long day = -1;
    }

    /**
     * Starts his visit once he is in (his approach done). True when it started, or when he was sent to walk back in
     * first (the caller's approach takes him); false: he trades where he stands as before.
     */
    public static boolean tryStart(VisitorEntity v, ServerLevel level, VillageManager village,
                                   @Nullable MerchantStallBuilding stall, @Nullable BlockPos standPos) {
        State s = STATES.computeIfAbsent(v, k -> new State());
        long day = level.getOverworldClockTime() / 24_000L;
        if (s.day != day) {                                        // a new day: try his stall again
            s.day = day;
            s.noStall = false;
            s.walkBacks = 0;
        }
        if (s.noStall || TravelerNight.takesOver(v, level)) return false;   // never set up as the evening starts
        if (stall == null && standPos == null) return false;               // his spot by the Town Hall: next tick
        StallSpaceReader.Read read = readSpace(level, village, stall, standPos);
        StallPlan plan = read == null ? null : StallFit.fit(read.space(), v.kind());
        if (plan == null) {
            s.noStall = true;
            DynamicVillages.LOGGER.info("[Merchant {}] No floor to set up his stall on; trading where he stands.",
                    TravelerApproach.shortId(v));
            return false;
        }
        var stand = plan.frame().stand();
        double dx = stand.x() + 0.5 - v.getX(), dz = stand.z() + 0.5 - v.getZ();
        if (dx * dx + dz * dz > START_RANGE * START_RANGE || Math.abs(read.floorY() - v.getY()) > 4) {
            if (s.walkBacks++ == 0) {                              // from his camp, or a reload: walk in again
                v.setArrivedForTrading(false);
                v.resetApproachTicks();
                return true;
            }
            s.noStall = true;                                      // he walked and still could not get there
            return false;
        }
        v.stallVisit().start(read.space(), plan, read.sign(), read.floorY(), read.doorY());
        s.walkBacks = 0;
        return true;
    }

    /** The village's stall as read from the world, or a 5 x 5 square at his spot by the Town Hall facing the bell. */
    @Nullable
    private static StallSpaceReader.Read readSpace(ServerLevel level, VillageManager village,
                                                   @Nullable MerchantStallBuilding stall, @Nullable BlockPos standPos) {
        BlockPos bell = village.getBellPos();
        if (stall != null) return StallSpaceReader.read(level, stall, bell);
        if (standPos == null) return null;
        int dx = bell.getX() - standPos.getX(), dz = bell.getZ() - standPos.getZ();
        Direction toBell = dx == 0 && dz == 0 ? Direction.NORTH : Direction.getApproximateNearest(dx, 0, dz);
        return StallSpaceReader.openSquare(level, standPos, StallSpaceReader.dir(toBell));
    }

    /** One tick of his walking while his visit runs: the routine itself ticks in {@code VisitorEntity.tick}. */
    public static void drive(VisitorEntity v, ServerLevel level, @Nullable VillageManager village) {
        StallVisit visit = v.stallVisit();
        State s = STATES.computeIfAbsent(v, k -> new State());
        Vec3 peek = visit.peekAt();
        if (peek != null) v.getLookControl().setLookAt(peek.x, peek.y, peek.z);
        Vec3 step = visit.stepTarget();
        if (step != null) {
            WALK.clear(v);
            if (++s.stepTicks > StallRoutine.WALK_LIMIT_TICKS) {
                visit.dropStroll();
                s.stepTicks = 0;
                return;
            }
            v.getMoveControl().setWantedPosition(step.x, v.getY(), step.z, STEP_SPEED);
            return;
        }
        s.stepTicks = 0;
        Vec3 to = visit.walkTarget();
        if (to == null) {
            WALK.clear(v);
            return;
        }
        double dx = to.x - v.getX(), dz = to.z - v.getZ();
        if (dx * dx + dz * dz < LAST_STEP * LAST_STEP || village == null) {
            straightAt(v, to);
            return;
        }
        switch (WALK.tick(v, village, BlockPos.containing(to), WALK_SPEED)) {
            case WALKING -> { }
            // the map's nearest tile, or no way: straight on; the routine's time limit puts him there
            case ARRIVED, FAILED -> straightAt(v, to);
            case OUTSIDE -> {
                if (v.getNavigation().isDone() || v.tickCount % 20 == 0) {
                    VanillaNavCount.note(VanillaNavCount.Site.MERCHANT_OFF_MAP, v);
                    v.getNavigation().moveTo(to.x, to.y, to.z, WALK_SPEED);
                }
            }
        }
    }

    private static void straightAt(VisitorEntity v, Vec3 to) {
        WALK.clear(v);
        if (!v.getNavigation().isDone()) v.getNavigation().stop();
        v.getMoveControl().setWantedPosition(to.x, v.getY(), to.z, STEP_SPEED);
    }

    /** Lets go of his walk (his visit ended or was cut short). */
    public static void stopWalking(VisitorEntity v) {
        WALK.clear(v);
    }
}
