package com.alex.test.village.golem;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * One acted walk through a door, from a spot on one side to a spot on the other. The move itself holds the whole walk,
 * step by step ({@link GolemDoorWalk}): the golem is moved along the line by the same table, so it can neither get stuck
 * nor push itself into a wall, and its feet stand still on the ground. Its hitbox is small only while it is in the
 * doorway. However it is broken off, it stands at full size on the side it is nearer to.
 */
final class GolemDoorCrossing {

    enum State { WAITING, STEPPING_UP, WALKING, STEPPING_ON, DONE, FAILED }

    private static final float HURRY = 1.6F;
    private static final int WAITS_FOR_PEOPLE = 160;
    /** On its way out it waits this long for a villager who stands in the doorway (they do not move for anybody), then passes them as villagers pass each other. */
    private static final int VILLAGERS_HURRY = 20, VILLAGERS = 100;
    private static final float BUMPS_ITS_HEAD = 0.2F;
    /** Blocks a tick to and from the spot where the move begins, and the longest that may take. */
    private static final double SHUFFLE = 0.07;
    private static final int SHUFFLES_AT_MOST = 80;
    private static final int SHUTS_AFTER = 6;

    private final IronGolem golem;
    private final VillageGolem own;
    private final GolemDoorWay way;
    private final boolean goingIn;
    private final Direction ahead;
    private final Vec3 from, to, start, end;
    private final double pace;
    private State state = State.WAITING;
    private final boolean bumps;
    private boolean opened;
    private int ticks;
    private double gone;
    /** Where it was put last; found far from there, somebody took it away. */
    private Vec3 last;
    private static final double TAKEN_AWAY_SQ = 2 * 2;

    GolemDoorCrossing(IronGolem golem, VillageGolem own, GolemDoorWay way, boolean goingIn, boolean hurry) {
        this.golem = golem;
        this.own = own;
        this.way = way;
        this.goingIn = goingIn;
        ahead = goingIn ? way.into() : way.into().getOpposite();
        from = goingIn ? way.outside() : way.inside();
        to = goingIn ? way.inside() : way.outside();
        start = along(way.middle(), -GolemDoorWalk.REACH);
        end = along(way.middle(), GolemDoorWalk.REACH);
        pace = hurry ? HURRY : 1;
        bumps = !way.wide() && !hurry && golem.getRandom().nextFloat() < BUMPS_ITS_HEAD;
    }

    private Vec3 along(Vec3 spot, double blocks) {
        return spot.add(ahead.getStepX() * blocks, 0, ahead.getStepZ() * blocks);
    }

    State state() {
        return state;
    }

    /** Whether it is between the two spots right now. */
    boolean underWay() {
        return state == State.STEPPING_UP || state == State.WALKING || state == State.STEPPING_ON;
    }

    State tick() {
        ServerLevel level = (ServerLevel) golem.level();
        ticks++;
        golem.getNavigation().stop();
        if (last != null && golem.position().distanceToSqr(last) > TAKEN_AWAY_SQ) {
            letGo(level);
            return state;
        }
        if ((state == State.STEPPING_UP || state == State.WALKING) && !way.isOpen(level)) {
            breakOff();
            return state;
        }
        switch (state) {
            case WAITING -> {
                boolean there = shuffle(from);
                if (ticks >= 6 && there && way.clear(level, golem, pace > 1 ? golem.getTarget() : null, !goingIn && ticks > (pace > 1 ? VILLAGERS_HURRY : VILLAGERS)) && way.isOpen(level)) {
                    own.beginCrossing(way);
                    if (!GolemDoorWay.fits(level, start)) own.setSmall(true);          // something stands beside the door: only on the way out
                    next(State.STEPPING_UP);
                } else if (ticks > WAITS_FOR_PEOPLE || !way.isOpen(level)) {
                    state = State.FAILED;
                }
            }
            case STEPPING_UP -> {
                if (shuffle(start) || ticks > SHUFFLES_AT_MOST) {
                    next(State.WALKING);
                    put(start, ahead.toYRot(), 360);
                    own.playDoor(move(level), start, ahead.toYRot(), (float) pace);
                }
            }
            case WALKING -> walk(level);
            case STEPPING_ON -> {
                boolean there = shuffle(to);
                if (ticks == SHUTS_AFTER) way.shut(level, golem);
                if (ticks > SHUTS_AFTER && there || ticks > SHUFFLES_AT_MOST) {
                    own.setSmall(false);
                    own.endCrossing(goingIn ? way : null);
                    state = State.DONE;
                }
            }
            default -> { }
        }
        return state;
    }

    private void walk(ServerLevel level) {
        double before = (ticks - 1) / 20.0 * pace, now = ticks / 20.0 * pace;
        if (now >= GolemDoorWalk.opensAt(way.wide())) {
            if (!opened) golem.playSound(SoundEvents.IRON_GOLEM_STEP, 0.9F, 0.7F);
            opened = true;
            way.open(level, golem);                                   // also when somebody shut it: it goes on through
        }
        double low = GolemDoorWalk.lowFrom(way.wide());
        if (before < low && now >= low) {
            if (!GolemDoorWay.fits(level, to)) {                      // something was put there meanwhile
                breakOff();
                return;
            }
            own.setSmall(true);
        }
        if (now >= GolemDoorWalk.lowTo(way.wide()) && GolemDoorWay.fits(level, end)) own.setSmall(false);
        for (double step : GolemDoorWalk.steps(way.wide()))
            if (before < step && now >= step) golem.playSound(SoundEvents.IRON_GOLEM_STEP, 0.8F, 0.9F + golem.getRandom().nextFloat() * 0.15F);
        if (!way.wide()) {
            if (before < GolemDoorWalk.STICKS && now >= GolemDoorWalk.STICKS) golem.playSound(SoundEvents.GRINDSTONE_USE, 0.25F, 0.55F);
            if (bumps && before < GolemDoorWalk.BUMPS && now >= GolemDoorWalk.BUMPS) golem.playSound(SoundEvents.IRON_GOLEM_HURT, 0.6F, 0.75F);
        }
        gone = GolemDoorWalk.ahead(way.wide(), now) / 16;
        put(along(start, gone), ahead.toYRot(), 360);
        if (now < GolemDoorWalk.length(way.wide())) return;
        if (!GolemDoorWay.fits(level, to)) {
            gone = 0;                                                 // back to where it came from
            breakOff();
            return;
        }
        own.stop();
        next(State.STEPPING_ON);
    }

    /** The shut door is hung on the side it faces away from: nearer when walked at that way, a door's depth further otherwise. */
    private GolemMove move(ServerLevel level) {
        BlockState door = level.getBlockState(way.door());
        boolean far = door.getBlock() instanceof DoorBlock && door.getValue(DoorBlock.FACING) != ahead;
        if (way.wide()) return far ? GolemMove.DOOR_DOUBLE_FAR : GolemMove.DOOR_DOUBLE;
        if (bumps) return far ? GolemMove.DOOR_BUMP_FAR : GolemMove.DOOR_BUMP;
        return far ? GolemMove.DOOR_SINGLE_FAR : GolemMove.DOOR_SINGLE;
    }

    private void next(State now) {
        state = now;
        ticks = 0;
    }

    /** Broken off wherever it is: it stands on the side it is nearer to, upright, at full size. */
    void breakOff() {
        if (!underWay()) return;
        if (golem.position().distanceToSqr(last) > TAKEN_AWAY_SQ && golem.level() instanceof ServerLevel level) {
            letGo(level);
            return;
        }
        boolean across = state == State.STEPPING_ON || gone > GolemDoorWalk.REACH;
        put(across ? to : from, ahead.toYRot(), 360);
        own.setSmall(false);
        own.endCrossing(across == goingIn ? way : null);
        own.stop();
        if (golem.level() instanceof ServerLevel level) way.shut(level, golem);
        state = across ? State.DONE : State.FAILED;
    }

    /** Taken away in the middle of it (a teleport): it stays where it is now. */
    private void letGo(ServerLevel level) {
        if (underWay()) {
            own.setSmall(false);
            own.endCrossing(null);
            own.stop();
            way.shut(level, golem);
        }
        state = State.FAILED;
    }

    /** A few steps to a spot close by, turned the way it goes when it is more than one; there it turns to the door. */
    private boolean shuffle(Vec3 spot) {
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ(), far = Math.sqrt(dx * dx + dz * dz);
        if (far > 0.01) {
            double step = Math.min(far, SHUFFLE);
            float yaw = far > 0.3 ? (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90 : ahead.toYRot();
            put(new Vec3(golem.getX() + dx / far * step, spot.y, golem.getZ() + dz / far * step), yaw, 10);
            return false;
        }
        put(spot, ahead.toYRot(), 10);
        return Math.abs(Mth.wrapDegrees(golem.getYRot() - ahead.toYRot())) < 2;
    }

    private void put(Vec3 at, float yaw, float turnsAtMost) {
        golem.setPos(at.x, at.y, at.z);
        last = golem.position();
        golem.setDeltaMovement(Vec3.ZERO);
        golem.fallDistance = 0;
        golem.setOnGround(true);
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), yaw, turnsAtMost));
        golem.yBodyRot = golem.getYRot();
        golem.yHeadRot = golem.getYRot();
    }
}
