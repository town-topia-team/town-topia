package com.alex.test.village.villagers.builder.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.project.BuildProjects;
import com.alex.test.village.villagers.builder.project.BuildSite;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.PutOff;
import com.alex.test.village.villagers.builder.project.SiteTally;
import com.alex.test.village.villagers.builder.project.TakeDown;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What can be in the Builder's way in a cell of his site (round 5 of the 12-28 plan): a chest with something in it,
 * the room of another building, somebody standing there. He looks before he swings, and what he can't help he leaves
 * for last.
 */
final class InTheWay {
    private InTheWay() {}

    // =========================================================================
    // Things he does not dig away
    // =========================================================================

    /** Why he must not dig here, or null when he may. */
    @Nullable
    static PutOff dig(VillageManager village, BuildProjects.Project project, ServerLevel level, BlockPos pos) {
        if (room(village, project, pos) != null) return PutOff.ROOM;
        if (BuildSite.holdsAnything(level, pos)) return PutOff.HOLDS_SOMETHING;
        return level.getBlockState(pos).getDestroySpeed(level, pos) < 0 ? PutOff.TOO_HARD : null;
    }

    /**
     * Taking down: what goes with his block here, or why it stays. No room of the village's is touched, this building's own
     * neither: its token was hung again.
     */
    static TakeDown.Load takeDown(VillageManager village, BuildProjects.Project project, Blueprint blueprint, ServerLevel level,
                                  BlockPos pos) {
        TakeDown.Load load = TakeDown.load(level, project, blueprint, pos);
        for (BlockPos at : load.cells()) {
            if (!village.isProtectedRoomBlock(at)) continue;
            for (Building building : village.getBuildings()) if (building.isNearRoom(at)) return TakeDown.Load.stays(PutOff.ROOM);
        }
        return load;
    }

    /** The building whose room (with its walls, floor and roof) this cell belongs to; not the order's own. */
    @Nullable
    private static Building room(VillageManager village, BuildProjects.Project project, BlockPos pos) {
        if (!village.isProtectedRoomBlock(pos)) return null;
        for (Building building : village.getBuildings()) {
            if (building.isNearRoom(pos) && !own(project, building)) return building;
        }
        return null;
    }

    /**
     * The room he is building himself, its token hung before he was done: it lies inside the site, and was not there
     * when the site was ordered. (No order is taken for a spot that touches a room there is.)
     */
    private static boolean own(BuildProjects.Project project, Building building) {
        if (!building.hasShell() || project.older.contains(building.getItemFrameId())) return false;
        // The shell is one block round the room and three over it.
        BlockPos low = building.shellMin().offset(1, 1, 1), high = building.shellMax().offset(-1, -3, -1);
        BlockPos min = project.origin, max = project.max();
        return low.getX() >= min.getX() && low.getY() >= min.getY() && low.getZ() >= min.getZ()
                && high.getX() <= max.getX() && high.getY() <= max.getY() && high.getZ() <= max.getZ();
    }

    /** Some of what only a player could see to has been seen to. */
    static boolean freed(VillageManager village, BuildProjects.Project project, SiteTally tally, ServerLevel level) {
        return tally.freed(level, pos -> {
            PutOff why = dig(village, project, level, pos);
            return why != null && why.needsPlayer();
        });
    }

    /** What the player is asked to do ("Empty the chest at 120, 64, -30 so I can finish"); null when there is nothing. */
    @Nullable
    static BuildStatus.Ask asks(VillageManager village, BuildProjects.Project project, ServerLevel level) {
        int[] cells = project.askedCells();
        if (cells.length == 0) return null;
        BlockPos pos = project.pos(cells[0]);
        int more = cells.length - 1;
        boolean loaded = level.hasChunkAt(pos);
        if (project.reason(cells[0]) == PutOff.ROOM) {
            Building room = loaded ? room(village, project, pos) : null;
            return new BuildStatus.Ask(BuildStatus.Thing.ROOM, room == null ? "" : room.getDisplayName(), pos, more);
        }
        if (!loaded) return new BuildStatus.Ask(BuildStatus.Thing.EMPTY, "", pos, more);
        // Fluid or power (other mods) may have no way out but breaking it.
        boolean items = level.getBlockEntity(pos) instanceof Container;
        return new BuildStatus.Ask(items ? BuildStatus.Thing.EMPTY : BuildStatus.Thing.TAKE_AWAY,
                BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString(), pos, more);
    }

    // =========================================================================
    // Bodies
    // =========================================================================

    /** Who stands where {@code wanted} goes, the Builder himself aside; nobody for a block that bodies pass through. */
    static List<LivingEntity> bodies(ServerLevel level, BlockPos pos, BlockState wanted, NpcEntity builder) {
        if (wanted.getCollisionShape(level, pos).isEmpty()) return List.of();
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), body -> body != builder && !body.isSpectator());
    }

    /** Who stands on the block and would come down hard without it, the Builder himself aside. */
    static List<LivingEntity> bodiesOn(ServerLevel level, BlockPos pos, NpcEntity builder) {
        if (TakeDown.fall(level, pos) < TakeDown.DEEP) return List.of();
        return level.getEntitiesOfClass(LivingEntity.class, topOf(pos), body -> body != builder && body.onGround() && !body.isSpectator());
    }

    /** He stands on it himself, high up. */
    static boolean onItHimself(ServerLevel level, BlockPos pos, NpcEntity builder) {
        return builder.getBoundingBox().intersects(topOf(pos)) && TakeDown.fall(level, pos) >= TakeDown.DEEP;
    }

    /** From inside a slab's cell to a little over the block. */
    private static AABB topOf(BlockPos pos) {
        return new AABB(pos.getX(), pos.getY() + 0.4, pos.getZ(), pos.getX() + 1, pos.getY() + 1.1, pos.getZ() + 1);
    }

    /** He stands in the cell himself; a shoulder over its edge does not count. */
    static boolean inItHimself(ServerLevel level, BlockPos pos, BlockState wanted, NpcEntity builder) {
        return !wanted.getCollisionShape(level, pos).isEmpty()
                && builder.getBoundingBox().deflate(0.06, 0.01, 0.06).intersects(new AABB(pos));
    }

    /**
     * Sends an animal off the cell, to the nearest free place beside it, sooner to one where nothing is still to be
     * built. {@code lift}: it is set there, when walking did not help (it is stuck in a hole of the floor, say).
     */
    static void nudge(ServerLevel level, Animal animal, BlockPos cell, @Nullable SiteTally tally, boolean lift) {
        if (animal.isPassenger() || animal.isVehicle() || animal.isNoAi() || animal.isLeashed()) return;
        // A horse is wider than a block: one step does not get it off. It is only ever asked to walk that far.
        int reach = !lift && animal.getBbWidth() > 1.0F ? 2 : 1;
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.betweenClosed(cell.offset(-reach, -1, -reach), cell.offset(reach, 1, reach))) {
            int dx = at.getX() - cell.getX(), dy = at.getY() - cell.getY(), dz = at.getZ() - cell.getZ();
            if (dx == 0 && dz == 0) continue;
            Vec3 to = Vec3.atBottomCenterOf(at);
            AABB there = animal.getDimensions(animal.getPose()).makeBoundingBox(to);
            if (there.intersects(new AABB(cell)) || !level.noCollision(animal, there)) continue;
            BlockPos ground = at.below();
            if (!level.getFluidState(at).isEmpty()
                    || !level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) continue;
            // Never round a corner between two walls: that would be out of a pen.
            if (dx != 0 && dz != 0 && !open(level, cell.offset(dx, dy, 0)) && !open(level, cell.offset(0, dy, dz))) continue;
            // Up out of a hole it needs room over its head.
            if (dy > 0 && !level.noCollision(animal, animal.getBoundingBox().move(0, 1, 0))) continue;
            double cost = animal.distanceToSqr(to) + (tally != null && tally.toPlace(at) ? 4 : 0);
            if (cost < least) {
                least = cost;
                best = to;
            }
        }
        if (best == null) return;
        if (lift) {
            animal.getNavigation().stop();
            animal.teleportTo(best.x, best.y, best.z);
        } else animal.getNavigation().moveTo(best.x, best.y, best.z, 1.25);
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** The animals among them. */
    static List<Animal> animals(List<LivingEntity> bodies) {
        List<Animal> out = new ArrayList<>();
        for (LivingEntity body : bodies) if (body instanceof Animal animal) out.add(animal);
        return out;
    }
}
