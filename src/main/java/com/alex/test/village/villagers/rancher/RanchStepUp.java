package com.alex.test.village.villagers.rancher;

import com.alex.test.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * One rancher at one animal: the last little step to a spot beside it, the
 * turn to face it, and staying turned to it while the job runs. The animal,
 * held still meanwhile, keeps its side to him, or turns it to him where he
 * could not get beside it; for feeding it turns its nose. The butcher puts its
 * lead on the same way, as for feeding ({@code ButcherMoves.LeadOn}).
 *
 * <p>A walk ends anywhere within reach of the animal, on any side of it and
 * facing anywhere, while the work clips are made for an animal standing across
 * in front of him, or nose to nose, this close (tools/rancher/CONTRACT.md). As
 * {@code CraftingStation.settle}: the move control only, no path, and a time
 * limit after which he works from where he got to.
 */
public final class RanchStepUp {

    /** {@code CraftingStation.settle}'s pace. */
    private static final double STEP_SPEED = 0.4;
    /**
     * The step takes no longer than this, at that pace 0.09 blocks a tick:
     * about three blocks before its face, and 3.5 to its side, which from as
     * far off as a walk may end is the longest way.
     */
    private static final int MAX_STEP_TICKS_FEEDING = 36;
    private static final int MAX_STEP_TICKS_SIDE = 44;
    /** And with the turn, half round at most, no longer than so much more. */
    private static final int MAX_TURN_TICKS = 9;
    /** This near the spot from the start, no step is taken. */
    private static final double NEAR_ENOUGH_SQ = 0.2 * 0.2;
    private static final double ARRIVED_SQ = 0.1 * 0.1;

    /** Degrees a tick he turns to the animal. */
    private static final float TURN = 25f;
    /** Turned to it within this, the work begins. */
    private static final float FACING = 15f;
    /** He brakes to this much of his pace each tick once he is there, and stands still under this many blocks a tick. */
    private static final double BRAKE = 0.3;
    private static final double STILL_SQ = 0.02 * 0.02;
    /** Facing it, he only turns after it once it is this far off: a jostled animal must not make him tremble. */
    private static final float TURN_AFTER = 5f;

    /** The animal went this far, or turned this much, since the spot was picked: pick again. */
    private static final double MOVED_SQ = 0.25 * 0.25;
    private static final float TURNED = 15f;

    /** Between two looks at the floor on the way to a spot; a fence post is as thick. */
    private static final double LOOK_EVERY = 0.25;
    /** Up or down in one step without a jump. */
    private static final double HALF_STEP = 0.51;
    /** What reaches higher than this over the floor he does not work through: a fence, a wall, a whole block. */
    private static final double WAIST = 0.9;

    /** Degrees a tick a held animal turns, its nose to the food or its side to him. */
    private static final float ANIMAL_TURN = 12f;
    /**
     * And so long after that turn he waits: on the players' screens a standing
     * animal's body only follows its head about 10 ticks later.
     */
    private static final long BODY_FOLLOWS_TICKS = 8L;
    /** A held animal's way round is kept over gaps this short: a sad villager skips one work tick in four. */
    private static final long KEEP_HELD_TICKS = 3L;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final Animal animal;
    private final boolean feeding;

    private int ticks;
    private boolean there;
    /** Where he steps to; null with none picked yet, or when he works from where he is. */
    @Nullable private RanchStand.Spot spot;
    /** He could not get to its side: the animal turns that to him instead. Never for feeding. */
    private boolean turnsSide;
    /** The animal's place and body yaw when the spot was picked. */
    @Nullable private Vec3 pickedAt;
    private float pickedYaw;

    private boolean aimed;
    private float aim;

    /** The held animal's way round, and when it was last held and last still had to turn (game time). */
    private float heldYaw;
    /** Which way one that turns to him turns. */
    private float heldAim;
    private long heldAt = NEVER;
    private long turnedAt = NEVER;

    /** @param feeding stands before the animal's face, not at its side */
    public RanchStepUp(Animal animal, boolean feeding) {
        this.animal = animal;
        this.feeding = feeding;
    }

    /**
     * From his middle to the animal's, in blocks: what the clips are made for.
     * The last number is the cow's (a mooshroom is one), and the sheep's when fed.
     */
    static double away(Animal animal, boolean feeding) {
        if (feeding) return animal instanceof Chicken ? 0.8 : animal instanceof Pig ? 1.2 : 1.35;
        return animal instanceof Chicken ? 10.0 / 16.0 : animal instanceof Pig ? 14.0 / 16.0
                : animal instanceof Sheep ? 15.5 / 16.0 : 1.0;
    }

    /** Whether something waist-high stands straight between them: he is on the wrong side of the pen's fence. */
    public static boolean isFencedOff(NpcEntity npc, Entity animal) {
        double y = Math.max(npc.getY(), animal.getY()) + WAIST;
        return npc.level().clip(new ClipContext(new Vec3(npc.getX(), y, npc.getZ()), new Vec3(animal.getX(), y, animal.getZ()),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, npc)).getType() != HitResult.Type.MISS;
    }

    /**
     * Whether he stands squeezed against a fence, wall or gate, his feet in its own block. No tile of the walking map is
     * there: his next walk is planned from the nearest one, maybe on the other side, and he pushes against the fence for good.
     */
    public static boolean isInFence(NpcEntity npc) {
        return heightAt(npc.level(), npc.getX(), npc.getY(), npc.getZ()) > 1.0;
    }

    /** Out of there, onto the nearest open tile he can step to. False with none: he stays. */
    public static boolean stepOffFence(NpcEntity npc) {
        BlockPos cell = npc.blockPosition();
        Vec3 best = null;
        for (BlockPos beside : BlockPos.betweenClosed(cell.offset(-1, 0, -1), cell.offset(1, 0, 1))) {
            Vec3 middle = new Vec3(beside.getX() + 0.5, npc.getY(), beside.getZ() + 0.5);
            if (best != null && middle.distanceToSqr(npc.position()) >= best.distanceToSqr(npc.position())) continue;
            if (canStepTo(npc, new RanchStand.Spot(middle.x, middle.z, false))) best = middle;
        }
        if (best == null) return false;
        npc.getMoveControl().setWantedPosition(best.x, best.y, best.z, STEP_SPEED);
        return true;
    }

    /** How far over {@code y} the block at x, y, z reaches where bodies bump into it; a fence's reaches 1.5. */
    private static double heightAt(Level level, double x, double y, double z) {
        BlockPos cell = BlockPos.containing(x, y + 0.01, z);
        VoxelShape shape = level.getBlockState(cell).getCollisionShape(level, cell);
        return shape.isEmpty() ? 0.0 : cell.getY() + shape.max(Direction.Axis.Y) - y;
    }

    /**
     * For an animal still out of reach: whether he can step to a spot that is
     * in reach of it, so no more walking is needed.
     *
     * @param held  whether the animal can be held, if he steps up ({@link #hold})
     * @param reach how far from the animal he can work, in blocks
     */
    public boolean canStepInto(NpcEntity npc, boolean held, double reach) {
        if (pickedAt == null || hasShifted(held && (feeding || turnsSide))) pickSpot(npc, held);
        if (spot == null) return false;
        double dx = spot.x() - animal.getX();
        double dz = spot.z() - animal.getZ();
        double dy = npc.getY() - animal.getY();
        double most = reach - Math.sqrt(ARRIVED_SQ);
        return dx * dx + dy * dy + dz * dz <= most * most;
    }

    /**
     * One tick of stepping up, after {@link #hold} if the animal can be held.
     * True once he stands still and faces right, and a held animal has turned to him
     * as it has to, or he has tried long enough: the work may begin.
     */
    public boolean step(NpcEntity npc) {
        ticks++;
        long gameTime = npc.level().getGameTime();
        boolean held = heldAt == gameTime;
        int most = feeding ? MAX_STEP_TICKS_FEEDING : MAX_STEP_TICKS_SIDE;
        if (ticks > most) there = true;
        else if (pickedAt == null || hasShifted(held && (feeding || turnsSide))) pickSpot(npc, held);
        else if (!there) there = awayFromSpotSqr(npc) <= ARRIVED_SQ;
        // Not only where the sides were blocked: he may have been held up on the way.
        if (held && !feeding && (turnsSide || there)
                && Math.abs(RanchStand.off(heldYaw, toHim(npc, heldYaw))) > FACING) {
            turnsSide = true;
            turnedAt = gameTime;
        }
        if (!there) {
            npc.getMoveControl().setWantedPosition(spot.x(), npc.getY(), spot.z(), STEP_SPEED);
            return false;
        }
        npc.getNavigation().stop();
        // He may come at a walk, and near enough at once: begun like that, the clip slid along with him.
        Vec3 pace = npc.getDeltaMovement();
        boolean still = pace.x * pace.x + pace.z * pace.z < STILL_SQ;
        npc.setDeltaMovement(pace.x * BRAKE, pace.y, pace.z * BRAKE);
        boolean turns = held && (feeding || turnsSide);
        boolean ready = face(npc) && still && (!turns || gameTime - turnedAt > BODY_FOLLOWS_TICKS);
        return ready || ticks >= most + MAX_TURN_TICKS;
    }

    /**
     * Turns him, body and head, toward the animal's middle, which from his spot
     * is square to its side; every tick of the job too, so he stays turned to
     * it. True once he faces it.
     */
    public boolean face(NpcEntity npc) {
        double dx = animal.getX() - npc.getX();
        double dz = animal.getZ() - npc.getZ();
        float wanted = dx * dx + dz * dz < 1.0E-3 ? npc.yBodyRot
                : RanchStand.yawTo(npc.getX(), npc.getZ(), animal.getX(), animal.getZ());
        if (!aimed || Math.abs(RanchStand.off(aim, wanted)) > TURN_AFTER) aim = wanted;
        aimed = true;
        // From the body, not the yaw: standing still the body is what is drawn, and it may have followed the head.
        float yaw = RanchStand.turn(npc.yBodyRot, aim, TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.getLookControl().setLookAt(animal, 30f, 30f);
        return Math.abs(RanchStand.off(yaw, aim)) <= FACING;
    }

    /**
     * Every tick the animal is held still. Its side stays where it was when he
     * came; where he could not get beside it, it turns the nearer side to him,
     * smoothly, and one that is fed its nose, and keeps it before his hands.
     * The head goes with the body: a standing animal's body
     * follows its head, on every player's screen too, so one that looked round
     * would turn away from his hands. After a break (the animal was let go, or
     * he was paused for a player's screen) it starts again from how the animal
     * stands then.
     */
    public void hold(NpcEntity npc) {
        if (animal.isVehicle()) return; // whoever rides it steers
        long gameTime = npc.level().getGameTime();
        boolean anew = gameTime - heldAt > KEEP_HELD_TICKS;
        if (anew) heldYaw = animal.yBodyRot;
        heldAt = gameTime;
        if (feeding || turnsSide) {
            float toHim = toHim(npc, heldYaw);
            // Once he stands, only after him when he is well off: a jostled pair must not make it tremble either.
            if (anew || !there || Math.abs(RanchStand.off(heldAim, toHim)) > TURN_AFTER) heldAim = toHim;
            heldYaw = RanchStand.turn(heldYaw, heldAim, ANIMAL_TURN);
            if (Math.abs(RanchStand.off(heldYaw, heldAim)) > FACING) turnedAt = gameTime;
        }
        animal.setYRot(heldYaw);
        animal.setYBodyRot(heldYaw);
        animal.setYHeadRot(heldYaw);
        animal.setXRot(0f); // his hands are placed for a head held level
    }

    /** The way the animal, now facing {@code yaw}, has to face for him: its nose to him, or the nearer side. */
    private float toHim(NpcEntity npc, float yaw) {
        float toHim = RanchStand.yawTo(animal.getX(), animal.getZ(), npc.getX(), npc.getZ());
        return feeding ? toHim : RanchStand.sideOn(yaw, toHim);
    }

    /** Whether the animal has gone or, unless it is turning to him, turned from where it was when the spot was picked. */
    private boolean hasShifted(boolean turnsToHim) {
        double dx = animal.getX() - pickedAt.x;
        double dz = animal.getZ() - pickedAt.z;
        return dx * dx + dz * dz > MOVED_SQ
                || !turnsToHim && Math.abs(RanchStand.off(pickedYaw, animal.yBodyRot)) > TURNED;
    }

    /** The first spot he can step to; with none he is where he will work. */
    private void pickSpot(NpcEntity npc, boolean held) {
        pickedAt = animal.position();
        pickedYaw = animal.yBodyRot;
        spot = null;
        double girth = (animal.getBbWidth() + npc.getBbWidth()) / 2.0;
        List<RanchStand.Spot> spots = RanchStand.spots(animal.getX(), animal.getZ(), animal.yBodyRot,
                npc.getX(), npc.getZ(), away(animal, feeding), girth, feeding);
        // Its nose comes round to him wherever he stands, so straight on, the last spot, is best.
        if (feeding && held) spots.addFirst(spots.getLast());
        for (RanchStand.Spot at : spots) {
            if (canStepTo(npc, at)) {
                spot = at;
                break;
            }
        }
        turnsSide = !feeding && (spot == null || !spot.atSide());
        there = spot == null || awayFromSpotSqr(npc) <= NEAR_ENOUGH_SQ;
    }

    private double awayFromSpotSqr(NpcEntity npc) {
        double dx = spot.x() - npc.getX();
        double dz = spot.z() - npc.getZ();
        return dx * dx + dz * dz;
    }

    /**
     * Whether he can walk straight to the spot and stand there: floor all the
     * way, never more than half a block up or down at once, nothing solid
     * (a fence, a wall) on the way, not into water or lava, and nobody but
     * animals, which move over, on the spot. Nor is the spot in a fence's own
     * block, beside its rails ({@link #isInFence}).
     */
    private static boolean canStepTo(NpcEntity npc, RanchStand.Spot spot) {
        Level level = npc.level();
        double dx = spot.x() - npc.getX();
        double dz = spot.z() - npc.getZ();
        int looks = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / LOOK_EVERY));
        double floor = npc.getY();
        AABB body = npc.getBoundingBox();
        for (int i = 1; i <= looks; i++) {
            double x = npc.getX() + dx * i / looks;
            double z = npc.getZ() + dz * i / looks;
            floor = floorNear(npc, x, floor, z);
            if (Double.isNaN(floor)) return false;
            body = npc.getDimensions(Pose.STANDING).makeBoundingBox(x, floor, z).deflate(0.01);
            // What is lower than half a step he walks up on.
            if (!level.noCollision(npc, body.setMinY(floor + HALF_STEP))) return false;
            FluidState fluid = level.getFluidState(BlockPos.containing(x, floor + 0.1, z));
            if (fluid.is(FluidTags.LAVA) || !fluid.isEmpty() && !npc.isInWater()) return false;
        }
        if (heightAt(level, spot.x(), floor, spot.z()) > HALF_STEP) return false;
        return level.getEntitiesOfClass(LivingEntity.class, body, other -> other != npc
                && !(other instanceof Animal) && other.isAlive() && !other.isSpectator()).isEmpty();
    }

    /** The floor's height under x, z, no more than half a step from {@code y}; NaN when there is none, or a wall. */
    private static double floorNear(NpcEntity npc, double x, double y, double z) {
        AABB look = new AABB(x - 0.1, y - HALF_STEP, z - 0.1, x + 0.1, y + HALF_STEP, z + 0.1);
        double floor = Double.NaN;
        for (VoxelShape shape : npc.level().getBlockCollisions(npc, look)) {
            for (AABB part : shape.toAabbs()) {
                if (!part.intersects(look)) continue;
                if (part.maxY > look.maxY) return Double.NaN;
                if (Double.isNaN(floor) || part.maxY > floor) floor = part.maxY;
            }
        }
        return floor;
    }
}
