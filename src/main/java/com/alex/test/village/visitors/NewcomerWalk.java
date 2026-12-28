package com.alex.test.village.visitors;

import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * A newcomer's walks (village/letters/NewcomerVisit): the nomads' own walk to any spot of the village. Somebody who gets
 * no nearer for a minute is put down there, so a visit never ends at a closed gate.
 */
public final class NewcomerWalk {

    private static final TravelerApproach APPROACH = new TravelerApproach("Newcomer");
    private static final float SPEED = 0.4F;
    private static final double THERE_SQR = 0.5;
    private static final double LAST_STEP_SQR = 2.25;

    private NewcomerWalk() {}

    /** One tick of the walk; true once they stand on {@code goal}. */
    public static boolean tick(NomadEntity who, ServerLevel level, VillageManager village, BlockPos goal) {
        Vec3 there = Vec3.atBottomCenterOf(goal);
        double dx = who.getX() - there.x;
        double dz = who.getZ() - there.z;
        double flat = dx * dx + dz * dz;
        if (flat <= THERE_SQR && Math.abs(who.getY() - there.y) < 1.5) {
            stop(who);
            return true;
        }
        long stuck = who.walkStuckTicks(level.getGameTime(), there);
        if (stuck >= NomadEntity.STUCK_HOP_TICKS) {
            stop(who);
            who.teleportTo(there.x, there.y, there.z);
            return true;
        }
        TravelerApproach.Result result = APPROACH.tick(who, village, goal, SPEED);
        switch (result) {
            case WALKING -> { }
            case FINISHED -> {
                if (flat <= LAST_STEP_SQR) who.getMoveControl().setWantedPosition(there.x, there.y, there.z, SPEED);
                else if (stuck > 60) return true; // as near as the map gets
            }
            case USE_VANILLA -> {
                if (who.getNavigation().isDone()) who.getNavigation().moveTo(there.x, there.y, there.z, SPEED);
            }
            case NO_ROUTE -> who.getNavigation().stop();
        }
        return false;
    }

    public static void stop(NomadEntity who) {
        APPROACH.clear(who);
        who.getNavigation().stop();
    }
}
