package com.alex.test.village.takeover;

import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where a building's token goes beside its door, for a villager who hangs it himself (the Builder, round 14 of the 12-28
 * plan): the same places, in the same order, as for the houses of a village that was taken over ({@link VanillaHouses}).
 */
public final class FrameSpots {
    private FrameSpots() {}

    /** A door (its lower half) and the way out of it. */
    public record Entrance(BlockPos door, Direction out) {}

    /** A free place for a frame, for the token of {@code door}'s room: {@code facing} is the way it looks. */
    public record Spot(BlockPos door, BlockPos pos, Direction facing) {}

    /**
     * Which of a building's doors is the front one: the lowest that leads out under open sky, the nearest to it. With none
     * that does, the first; null without doors.
     */
    @Nullable
    public static Entrance front(ServerLevel level, List<BlockPos> doors) {
        Entrance best = null, first = null;
        int bestSteps = 0;
        for (BlockPos door : doors) {
            BlockState state = level.getBlockState(door);
            if (!(state.getBlock() instanceof DoorBlock)) continue;
            // A door faces the way its builder went through it: mostly in.
            Direction out = state.getValue(DoorBlock.FACING).getOpposite();
            if (first == null) first = new Entrance(door, out);
            int there = VanillaHouses.stepsToSky(level, door, out), back = VanillaHouses.stepsToSky(level, door, out.getOpposite());
            int steps = Math.min(there, back);
            if (steps == Integer.MAX_VALUE) continue;
            if (best != null && (door.getY() > best.door().getY()
                    || door.getY() == best.door().getY() && steps >= bestSteps)) continue;
            best = new Entrance(door, there <= back ? out : out.getOpposite());
            bestSteps = steps;
        }
        return best != null ? best : first;
    }

    /**
     * The best free place for this door's token, on the outside if there is one; null when there is none on either side.
     * {@code free}: the caller's own say about the frame's cell.
     */
    @Nullable
    public static Spot beside(ServerLevel level, Entrance entrance, Predicate<BlockPos> free) {
        BlockPos door = entrance.door();
        for (Direction facing : new Direction[]{entrance.out(), entrance.out().getOpposite()}) {
            for (BlockPos support : VanillaHouses.supportSpots(door, facing)) {
                Spot spot = new Spot(door, support.relative(facing), facing);
                if (free.test(spot.pos()) && holds(level, spot)) return spot;
            }
        }
        return null;
    }

    /** A frame would hang there, alone in its block, and its token would be for this door. */
    public static boolean holds(ServerLevel level, Spot spot) {
        return level.getBlockState(spot.pos()).isAir() && marks(level, spot)
                && new ItemFrame(level, spot.pos(), spot.facing()).survives();
    }

    /** Of a double door either leaf will do. */
    private static boolean marks(ServerLevel level, Spot spot) {
        BlockPos found = VillageManager.doorOf(level, spot.pos(), spot.facing());
        if (found == null || found.equals(spot.door())) return found != null;
        BlockState one = level.getBlockState(spot.door()), other = level.getBlockState(found);
        return found.getY() == spot.door().getY() && found.distManhattan(spot.door()) == 1
                && one.getBlock() instanceof DoorBlock && other.getBlock() instanceof DoorBlock
                && one.getValue(DoorBlock.FACING) == other.getValue(DoorBlock.FACING);
    }

    /** Hangs a new frame there with one of {@code token} in it, as a player would: the empty frame first. Null when it can't be. */
    @Nullable
    public static ItemFrame hang(ServerLevel level, Spot spot, ItemStack token) {
        if (!holds(level, spot)) return null;
        ItemFrame frame = new ItemFrame(level, spot.pos(), spot.facing());
        if (!level.addFreshEntity(frame)) return null;
        frame.playPlacementSound();
        frame.setItem(token.copyWithCount(1), false);
        return frame;
    }
}
