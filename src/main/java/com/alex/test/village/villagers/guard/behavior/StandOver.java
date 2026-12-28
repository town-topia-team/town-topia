package com.alex.test.village.villagers.guard.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.villagers.cleric.behavior.ClericActivity;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.cleric.rescue.RescueRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * A guard's place over somebody who was knocked down: a few blocks out, on the
 * side the monsters come from, until the cleric has got him up. It goes there
 * and back into place; the fighting itself stays with {@link GuardActivity},
 * which swings at whatever comes near and runs after nothing. Who stands there
 * is up to {@link KnockedDown}.
 */
final class StandOver {

    /** In its place within this; moved off again only past the second one, so it does not shuffle. */
    private static final double THERE = 0.7, OFF = 1.6;
    /** The last steps go straight, farther off it runs a route. */
    private static final double STEP_DIST = 2.5;
    private static final float RUN = 0.72f, STEP = 0.55f;
    private static final int LOOK_TICKS = 10;

    /** A monster after it that is this near to him is led off, until the guard itself is this far out: it follows, and the way to him is free. */
    private static final double LEAD_FROM = 3.0, LEAD_TO = 5.0;
    /** It gives up after so many ticks (the monster did not follow), and does not try again for so long. */
    private static final int LEAD_TICKS = 25, LEAD_REST = 80;
    /** No way to his place on foot: he stays where he is and looks again after so long. */
    private static final int NO_WAY_REST = 60;

    @Nullable private MoveActivity move;
    @Nullable private BlockPos goal;
    @Nullable private Vec3 place, led;
    private int look, leading;
    private long nextLeadAt, noWayUntil;
    private boolean there, exact;

    /**
     * One tick on the way to its place.
     *
     * @return true while it is still going there; false once it stands there, or when there is no such place
     */
    boolean walk(Activity.Context ctx, KnockedDown over, @Nullable LivingEntity monster) {
        NpcEntity guard = ctx.npc();
        if (place == null || --look <= 0) {
            look = LOOK_TICKS;
            Vec3 at = placeAt(ctx, over, (monster == null ? guard : monster).position(), RescueRules.STAND_OUT, false);
            // The nearest one changes all the time: a new place only when it is really another side.
            if (place == null || at != null && at.distanceToSqr(place) > OFF * OFF) place = at;
        }
        if (place == null) {
            stopMove(ctx);
            return false;
        }
        double off = Math.hypot(place.x - guard.getX(), place.z - guard.getZ());
        if (there && off < OFF && Math.abs(place.y - guard.getY()) < 1.2) return false;
        there = off < THERE;
        if (there) {
            stopMove(ctx);
            guard.getNavigation().stop();
            return false;
        }
        long now = ctx.level().getGameTime();
        // Straight only over ground: there may be a trench or lava in between, and then it goes round, to the very tile.
        boolean near = off < STEP_DIST && Math.abs(place.y - guard.getY()) < 1.2, straight = near && ClericActivity.hasFloor(ctx.level(), guard, place);
        if (!straight && now < noWayUntil) return false;
        if (straight) {
            stopMove(ctx);
            guard.getMoveControl().setWantedPosition(place.x, place.y, place.z, STEP);
            return true;
        }
        BlockPos to = BlockPos.containing(place.x, place.y + 0.1, place.z);
        if (move == null || goal == null || goal.distSqr(to) > 2 || near && !exact) {
            if (move != null) move.stop(ctx);
            goal = to;
            exact = near;
            move = near ? new MoveActivity(to, RUN, true, true) : new MoveActivity(to, RUN);
        }
        guard.setRunning(true);
        Activity.Status status = move.tickOuter(ctx);
        if (status != Activity.Status.RUNNING) {
            stopMove(ctx);
            look = 0;
            // As near as the way goes, and that is not there.
            if (exact) noWayUntil = now + NO_WAY_REST;
        }
        return true;
    }

    /**
     * A fight on top of him keeps the cleric away. The guard steps back first, away from him, and strikes out there.
     * Only for the one standing over him: when every guard did it, they stepped back instead of striking (measured 12-26).
     *
     * @return true while it steps back; false when there is no need, or no room
     */
    boolean leadAway(Activity.Context ctx, KnockedDown over, @Nullable LivingEntity monster) {
        NpcEntity guard = ctx.npc();
        if (!(monster instanceof Mob mob) || mob.getTarget() != guard || monster.position().distanceTo(over.position()) > LEAD_FROM
                || guard.position().distanceTo(over.position()) > LEAD_TO - THERE || ctx.level().getGameTime() < nextLeadAt) {
            // Out there and it is not coming: he goes back in to it, and stays.
            if (leading > 0 && ctx.level().getGameTime() >= nextLeadAt) nextLeadAt = ctx.level().getGameTime() + LEAD_REST;
            leading = 0;
            led = null;
            return false;
        }
        if (led == null) led = placeAt(ctx, over, guard.position(), LEAD_TO, true);
        // Backwards into a trench or into lava is no way to lead anything (found 12-27).
        if (led == null || !ClericActivity.hasFloor(ctx.level(), guard, led)) {
            led = null;
            nextLeadAt = ctx.level().getGameTime() + LEAD_REST;
            leading = 0;
            return false;
        }
        if (++leading > LEAD_TICKS) {
            nextLeadAt = ctx.level().getGameTime() + LEAD_REST;
            leading = 0;
            led = null;
            return false;
        }
        stopMove(ctx);
        guard.setRunning(true);
        guard.getMoveControl().setWantedPosition(led.x, led.y, led.z, RUN);
        there = false;
        return true;
    }

    /**
     * So far from him towards {@code side}, or as near to that side as there is room; null for no room.
     *
     * @param straight only where the guard can go in a straight line, with ground under it all the way
     */
    @Nullable
    private static Vec3 placeAt(Activity.Context ctx, KnockedDown over, Vec3 side, double out, boolean straight) {
        Vec3 him = over.position();
        Vec3 to = side.subtract(him).multiply(1, 0, 1);
        to = to.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : to.normalize();
        for (int i = 0; i < 8; i++) {
            float turn = (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * 45f;
            Vec3 at = him.add(to.yRot((float) Math.toRadians(turn)).scale(out));
            if (KnockedDown.canStandAt(ctx.level(), ctx.npc(), at, him) && (!straight || ClericActivity.hasFloor(ctx.level(), ctx.npc(), at))) return at;
        }
        return null;
    }

    private void stopMove(Activity.Context ctx) {
        if (move != null) {
            move.stop(ctx);
            ctx.npc().setRunning(false);
        }
        move = null;
        goal = null;
    }

    void stop(Activity.Context ctx) {
        stopMove(ctx);
        place = null;
        led = null;
        there = false;
        noWayUntil = 0;
        look = 0;
    }
}
