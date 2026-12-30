package com.alex.test.village.golem;

import com.alex.test.village.RouteDoorHandler;
import com.alex.test.village.building.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The way through one door for a golem: a spot outside and one inside where it has room at full size, and the middle of
 * the open doorway between them.
 *
 * @param into the way indoors
 * @param wide a double door: both leaves open, it only has to duck; through a single one it goes sideways
 */
record GolemDoorWay(BlockPos door, @Nullable BlockPos otherLeaf, Direction into, Vec3 outside, Vec3 middle, Vec3 inside, boolean wide) {

    private static final double HALF_WIDTH = 0.72, HEIGHT = 2.72;
    /** An open leaf is this thick and lies along its hinge side. */
    private static final double LEAF = 3 / 16.0;

    /** The way into a building, or null when a golem has no room before or behind its door. */
    @Nullable
    static GolemDoorWay into(ServerLevel level, Building building) {
        return through(level, building.getDoorPos(), building.getInteriorDirection(), true);
    }

    /** The way back out by the door it came in by. The door itself may be gone: then the hole will do. */
    @Nullable
    static GolemDoorWay again(ServerLevel level, BlockPos door, Direction into) {
        if (!isHole(level, door)) return through(level, door, into, false);
        Vec3 middle = Vec3.atBottomCenterOf(door);
        Vec3 out = room(level, middle, into.getOpposite(), false), in = room(level, middle, into, false);
        return out == null || in == null ? null : new GolemDoorWay(door.immutable(), null, into, out, middle, in, false);
    }

    private static boolean isHole(ServerLevel level, BlockPos door) {
        return level.getBlockState(door).getCollisionShape(level, door).isEmpty()
                && level.getBlockState(door.above()).getCollisionShape(level, door.above()).isEmpty()
                && !(level.getBlockState(door).getBlock() instanceof DoorBlock);
    }

    @Nullable
    private static GolemDoorWay through(ServerLevel level, BlockPos door, Direction into, boolean straight) {
        BlockState state = level.getBlockState(door);
        if (!(state.getBlock() instanceof DoorBlock) || !RouteDoorHandler.handOpens(state)) return null;
        // A door set across the way it leads (its frame runs along the walk) is no way for something this wide.
        if (state.getValue(DoorBlock.FACING).getAxis() != into.getAxis()) return null;
        BlockPos other = RouteDoorHandler.doubleDoorPartner(level, door);
        if (other != null && !RouteDoorHandler.handOpens(level.getBlockState(other))) return null;
        Vec3 middle = Vec3.atBottomCenterOf(door);
        if (other != null) {
            middle = middle.add(Vec3.atBottomCenterOf(other)).scale(0.5);
        } else {
            // The open leaf takes its bite out of one side: the free middle is half of that further over.
            Direction facing = state.getValue(DoorBlock.FACING);
            Direction hinge = state.getValue(DoorBlock.HINGE) == DoorHingeSide.LEFT ? facing.getCounterClockWise() : facing.getClockWise();
            middle = middle.add(hinge.getStepX() * -LEAF / 2, 0, hinge.getStepZ() * -LEAF / 2);
        }
        Vec3 out = room(level, middle, into.getOpposite(), straight), in = room(level, middle, into, straight);
        return out == null || in == null ? null : new GolemDoorWay(door.immutable(), other, into, out, middle, in, other != null);
    }

    /**
     * The nearest spot past the doorway where a golem fits upright, on the doorway's own floor. {@code straight}: only
     * where the walk itself ends or a hand's breadth beside it, for the walk goes straight on, through whatever stands there.
     */
    @Nullable
    private static Vec3 room(ServerLevel level, Vec3 middle, Direction way, boolean straight) {
        Direction across = way.getClockWise();
        for (double ahead = GolemDoorWalk.REACH; ahead <= 2.8; ahead += 0.25) for (double aside : new double[]{0, 0.3, -0.3, 0.55, -0.55}) {
            Vec3 spot = middle.add(way.getStepX() * ahead + across.getStepX() * aside, 0, way.getStepZ() * ahead + across.getStepZ() * aside);
            if (straight && (ahead > GolemDoorWalk.REACH || Math.abs(aside) > 0.3)) continue;
            if (fits(level, spot)) return spot;
        }
        return null;
    }

    static boolean fits(ServerLevel level, Vec3 spot) {
        return fits(level, spot, 1);
    }

    /** {@code scale}: how much bigger than an ordinary one it is. */
    static boolean fits(ServerLevel level, Vec3 spot, double scale) {
        double half = HALF_WIDTH * scale;
        AABB body = new AABB(spot.x - half, spot.y + 0.01, spot.z - half, spot.x + half, spot.y + HEIGHT * scale, spot.z + half);
        // Something to stand on under all of it, nothing in the way, nothing wet or burning.
        if (!level.noBlockCollision(null, body) || level.containsAnyLiquid(body)) return false;
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            AABB sole = AABB.ofSize(spot.add(x * 0.45, -0.1, z * 0.45), 0.2, 0.15, 0.2);
            if (level.noBlockCollision(null, sole)) return false;
        }
        return true;
    }

    /** Whether it can still go through: the door, both leaves of it, or the hole where one was. */
    boolean isOpen(ServerLevel level) {
        return isOpen(level, door) && (otherLeaf == null || isOpen(level, otherLeaf));
    }

    private static boolean isOpen(ServerLevel level, BlockPos leaf) {
        return level.getBlockState(leaf).getBlock() instanceof DoorBlock || isHole(level, leaf);
    }

    /** Another golem is just behind the door or in it: there is room for one, and it has to get out again. */
    boolean isTaken(ServerLevel level, IronGolem golem) {
        return !level.getEntitiesOfClass(IronGolem.class, new AABB(middle, inside).inflate(0.6, 0, 0.6).expandTowards(0, 1.9, 0), e -> e != golem && e.isAlive()).isEmpty();
    }

    /** Nobody in the doorway. {@code foe}: somebody it does not wait for, or null. {@code pastVillagers}: it has waited long enough for those. */
    boolean clear(ServerLevel level, IronGolem golem, @Nullable LivingEntity foe, boolean pastVillagers) {
        AABB way = new AABB(outside, inside).inflate(0.45, 0, 0.45).expandTowards(0, 1.9, 0);
        return level.getEntitiesOfClass(LivingEntity.class, way, e -> e != golem && e != foe && !(pastVillagers && e instanceof com.alex.test.entity.NpcEntity) && e.isAlive() && !e.isSpectator()).isEmpty();
    }

    void open(ServerLevel level, IronGolem golem) {
        RouteDoorHandler.openDoorAt(level, door, golem);
        if (otherLeaf != null) RouteDoorHandler.openDoorAt(level, otherLeaf, golem);
    }

    void shut(ServerLevel level, IronGolem golem) {
        RouteDoorHandler.shutDoorAt(level, door, golem);
        if (otherLeaf != null) RouteDoorHandler.shutDoorAt(level, otherLeaf, golem);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Door", NbtUtils.writeBlockPos(door));
        tag.putInt("Into", into.get2DDataValue());
        put(tag, "Out", outside);
        put(tag, "In", inside);
        return tag;
    }

    /** Only where it goes when something went wrong; the way itself is measured again from the blocks. */
    static Vec3 savedOutside(CompoundTag tag) {
        return new Vec3(tag.getDouble("OutX"), tag.getDouble("OutY"), tag.getDouble("OutZ"));
    }

    static Direction savedInto(CompoundTag tag) {
        return Direction.from2DDataValue(tag.getInt("Into"));
    }

    private static void put(CompoundTag tag, String name, Vec3 at) {
        tag.putDouble(name + "X", at.x);
        tag.putDouble(name + "Y", at.y);
        tag.putDouble(name + "Z", at.z);
    }
}
