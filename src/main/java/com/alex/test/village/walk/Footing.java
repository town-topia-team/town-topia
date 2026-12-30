package com.alex.test.village.walk;

import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the blocks round a body are to it, where no map knows them (out of {@code GolemNavigation}, 12-30): dry floor, water, a bank it can climb, something hot, a drop.
 * A cell is one block, for a body two blocks wide the two by two from that block on.
 */
public final class Footing {

    /** So many tiles make a bank worth climbing. */
    private static final int ROOM = 150;

    private final PathfinderMob body;
    private final Level level;
    private final boolean big;

    Footing(PathfinderMob body, boolean big) {
        this.body = body;
        this.level = body.level();
        this.big = big;
    }

    private int wide() { return big ? 2 : 1; }

    Vec3 middleOf(BlockPos cell) { return new Vec3(cell.getX() + wide() * 0.5, cell.getY(), cell.getZ() + wide() * 0.5); }

    BlockPos cellAt(Vec3 middle, int y) { return big ? new BlockPos((int) Math.round(middle.x) - 1, y, (int) Math.round(middle.z) - 1) : new BlockPos(Mth.floor(middle.x), y, Mth.floor(middle.z)); }

    private Iterable<BlockPos> under(BlockPos cell, int high) { return BlockPos.betweenClosed(cell, cell.offset(wide() - 1, high - 1, wide() - 1)); }

    boolean isClear(BlockPos feet) {
        for (BlockPos each : under(feet, big ? Mth.ceil(body.getBbHeight()) : 2)) if (!level.getBlockState(each).getCollisionShape(level, each).isEmpty()) return false;
        return true;
    }

    /** Safe dry floor, by the same rules as the map: field and path, slabs and stairs too. */
    private boolean isFloor(BlockPos feet) {
        BlockPos below = feet.below();
        if (!level.getFluidState(feet).isEmpty() || NavGraph.isHazard(level.getBlockState(feet)) || NavGraph.isHazard(level.getBlockState(below))) return false;
        NavGraph.StandingCandidate found = NavGraph.standingCandidate(level, feet);
        return found.surface() && found.headroom();
    }

    boolean isDry(BlockPos feet) {
        for (BlockPos each : under(feet, 1)) if (!isFloor(each)) return false;
        return !big || isClear(feet);
    }

    boolean isWater(BlockPos at) {
        for (BlockPos each : under(at, 1)) if (!level.getFluidState(each).is(FluidTags.WATER) || !level.getBlockState(each).getCollisionShape(level, each).isEmpty()) return false;
        return true;
    }

    /** Water, but no waterfall. */
    static boolean isStill(FluidState water) {
        return !water.isEmpty() && !(water.hasProperty(BlockStateProperties.FALLING) && water.getValue(BlockStateProperties.FALLING));
    }

    /** The top of the water it can swim on in there, at this height or one below; null: none. */
    @Nullable
    BlockPos topOfWater(BlockPos at) {
        if (!isWater(at)) {
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !isWater(at.below())) return null;
            at = at.below();
        }
        for (int up = 0; up < 8 && isWater(at.above()); up++) at = at.above();
        return at;
    }

    /** Whether nothing (ice, a bridge) is over the water there up to that height. */
    boolean rises(BlockPos from, int to) {
        for (int y = from.getY(); y <= to; y++) if (!isClear(from.atY(y))) return false;
        return true;
    }

    /** Whether the bank leads anywhere: a strip shut in between the water and a hedge does not. */
    boolean hasRoom(BlockPos bank, Map<BlockPos, Boolean> rooms) {
        Boolean known = rooms.get(bank);
        if (known != null) return known;
        Set<BlockPos> seen = new HashSet<>(Set.of(bank));
        ArrayDeque<BlockPos> open = new ArrayDeque<>(seen);
        while (!open.isEmpty() && seen.size() < ROOM) {
            BlockPos from = open.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) for (int up = 1; up >= -1; up--) {
                BlockPos next = from.relative(side).above(up);
                if (seen.contains(next) || !level.hasChunkAt(next) || !isDry(next) || up > 0 && !isClear(from.above()) || up < 0 && !isClear(next.above())) continue;
                seen.add(next);
                open.add(next);
                break;
            }
        }
        boolean room = seen.size() >= ROOM;
        for (BlockPos each : seen) rooms.put(each, room);
        return room;
    }

    /** The nearest water beside it, so far round; null: none. */
    @Nullable
    Vec3 waterBeside(int round) {
        BlockPos at = cellAt(body.position(), body.blockPosition().getY());
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (BlockPos each : BlockPos.betweenClosed(at.offset(-round, -2, -round), at.offset(round, 0, round))) {
            Vec3 spot = middleOf(each);
            double far = spot.distanceToSqr(body.position());
            if (far >= least || !isWater(each) || crossesLava(body, spot)) continue;
            least = far;
            best = spot;
        }
        return best;
    }

    /** The nearest safe floor it can walk to over the hot one, round walls, and the way there; through lava only if it is in it already. Null: none so far round. */
    @Nullable
    Vec3 coolSpot(boolean lava, int round, java.util.function.Predicate<Vec3> wanted, ArrayDeque<Vec3> way) {
        BlockPos at = cellAt(body.position(), body.blockPosition().getY());
        if (lava) for (int up = 0; up < 8 && level.getFluidState(at.above()).is(FluidTags.LAVA); up++) at = at.above();
        Map<BlockPos, BlockPos> from = new HashMap<>(Map.of(at, at));
        ArrayDeque<BlockPos> open = new ArrayDeque<>(Set.of(at));
        way.clear();
        while (!open.isEmpty()) {
            BlockPos here = open.poll();
            Vec3 spot = middleOf(here);
            if (!here.equals(at) && isDry(here) && wanted.test(spot)) {
                for (BlockPos each = here; !each.equals(at); each = from.get(each)) way.addFirst(middleOf(each));
                return spot;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) for (int up = 1; up >= -1; up--) {
                BlockPos next = here.relative(side).above(up);
                if (Math.abs(next.getX() - at.getX()) > round || Math.abs(next.getZ() - at.getZ()) > round || from.containsKey(next)
                        || !isClear(next) || up > 0 && !isClear(here.above()) || up < 0 && !isClear(next.above()) || !carries(next, lava)) continue;
                from.put(next.immutable(), here);
                open.add(next.immutable());
                break;
            }
        }
        return null;
    }

    /** Something under it there, hot or not; lava only for one that is in it. */
    private boolean carries(BlockPos cell, boolean lava) {
        boolean floor = false;
        for (BlockPos each : BlockPos.betweenClosed(cell.below(), cell.offset(wide() - 1, 0, wide() - 1))) {
            boolean hot = level.getFluidState(each).is(FluidTags.LAVA);
            if (hot && !lava) return false;
            floor |= hot || each.getY() < cell.getY() && !level.getBlockState(each).getCollisionShape(level, each).isEmpty();
        }
        return floor;
    }

    private static final int[] TURNS = {0, 30, -30, 60, -60, 90, -90};

    /** Three blocks on, away from there: straight off, else more and more to the side. Only over safe floor, a step up or down at most. Null: nowhere to. */
    @Nullable
    public static Vec3 stepAway(PathfinderMob body, Vec3 from) {
        Footing ground = new Footing(body, false);
        Vec3 off = body.position().subtract(from).multiply(1, 0, 1);
        Vec3 away = off.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : off.normalize();
        for (int turn : TURNS) {
            Vec3 way = away.yRot((float) Math.toRadians(turn));
            int y = NavGraph.feetCell(body).getY();
            boolean carries = true;
            for (int gone = 1; gone <= 3 && carries; gone++) {
                BlockPos at = BlockPos.containing(body.getX() + way.x * gone, y, body.getZ() + way.z * gone);
                carries = false;
                for (int up : new int[]{0, 1, -1}) if (ground.isDry(at.above(up))) {
                    y += up;
                    carries = true;
                    break;
                }
            }
            if (carries) return body.position().add(way.scale(3));
        }
        return null;
    }

    /** Whether lava lies on or right under the straight way there, for the whole width of its body. */
    public static boolean crossesLava(PathfinderMob body, Vec3 to) {
        Vec3 way = to.subtract(body.position()).multiply(1, 0, 1);
        double far = way.length(), half = body.getBbWidth() / 2;
        if (far < 0.01) return false;
        way = way.scale(1 / far);
        for (double gone = 0.5; gone <= far; gone += 0.5) for (int side = -1; side <= 1; side++) {
            BlockPos at = BlockPos.containing(body.getX() + way.x * gone - way.z * side * half, body.getY() + 0.01, body.getZ() + way.z * gone + way.x * side * half);
            for (int down = 0; down <= 2; down++) {
                BlockPos each = at.below(down);
                if (body.level().getFluidState(each).is(FluidTags.LAVA)) return true;
                if (!body.level().getBlockState(each).getCollisionShape(body.level(), each).isEmpty()) break;
            }
        }
        return false;
    }

    /** Fire, lava or a deep drop within two blocks that way. */
    boolean isDeadlyAhead(Vec3 to, boolean overMagma) {
        Vec3 way = to.subtract(body.position()).multiply(1, 0, 1).normalize();
        for (double ahead = 1; ahead <= 2; ahead += 0.5) {
            BlockPos at = BlockPos.containing(body.getX() + way.x * ahead, body.getY() + 1.01, body.getZ() + way.z * ahead);
            boolean floor = false;
            for (int down = 0; down <= 5 && !floor; down++) {
                BlockState state = level.getBlockState(at.below(down));
                if (state.getFluidState().is(FluidTags.LAVA) || NavGraph.isHazard(state) && !(overMagma && state.is(Blocks.MAGMA_BLOCK))) return true;
                floor = !state.getFluidState().isEmpty() || !state.getCollisionShape(level, at.below(down)).isEmpty();
            }
            if (!floor) return true;
        }
        return crossesLava(body, body.position().add(way.scale(2)));
    }
}
