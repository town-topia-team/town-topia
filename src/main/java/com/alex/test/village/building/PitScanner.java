package com.alex.test.village.building;

import com.alex.test.village.chat.RegistrationFailure;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.PitShape;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Finds a Dig Site: a ring around a dug pit, entered through a fence gate
 * or (since 2026-12-21) a wooden door; {@code gatePos} is either.
 *
 * <p>The farm and ranch scan walks the ground and only allows a step of one
 * block, so a pit three deep breaks it. This one floods sideways at the gate's
 * feet height instead (the rim height): every open cell there is inside, and
 * anything with a collision box (a slab, a block, a fence, a wall, the gate
 * itself, the workshop's table and furnace) is the edge. Fences, walls and
 * gates count as edge even when open, so an open gate does not leak. A ring
 * with a gap floods out across the land and gives up past 512 cells.
 *
 * <p>Then each column's ground is found going down from the rim. Ground just
 * under the rim is rim ground (the workshop strip); anything lower is a hole.
 * The pit is one hole: the one holding the saved ladder column, or for a new
 * site the largest beside rim ground. Other holes in the ring are not the site's.
 * {@link PitShape} decides whether the pit is big and deep enough.
 */
public final class PitScanner {

    /** How far down a column is searched for ground; a deeper hole counts as this deep. */
    private static final int MAX_SEARCH_DEPTH = 64;

    private PitScanner() {}

    /**
     * @param tiles     feet positions villagers stand on: rim tiles at the rim height,
     *                  pit tiles on the pit floor (null when the scan failed)
     * @param groundY   top solid block of every inside column, by {@link Columns#key}
     * @param rimTiles  feet positions of the rim ground inside the ring where a villager
     *                  has room to stand ({@code NavGraph.standingCandidate}); a low roof
     *                  leaves its cells out
     * @param pitCells  the pit: the one hole the site works ({@link PitShape#keptHole})
     * @param holeCells every column below the rim inside the ring, other holes included
     * @param shape     the pit's measurements
     */
    public record Result(@Nullable Set<BlockPos> tiles, @Nullable RegistrationFailure failure,
                         int rimY, Map<Long, Integer> groundY, Set<BlockPos> rimTiles,
                         Set<Long> pitCells, Set<Long> holeCells, @Nullable PitShape.Result shape) {
        static Result failed(RegistrationFailure failure, int rimY, @Nullable PitShape.Result shape) {
            return new Result(null, failure, rimY, Map.of(), Set.of(), Set.of(), Set.of(), shape);
        }

        /**
         * A closed ring whose pit failed the measure: {@code groundY} still holds
         * every inside column, so the caller can tell which ring it was (12-21).
         */
        static Result measuredFailure(RegistrationFailure failure, int rimY, PitShape.Result shape,
                                      Map<Long, Integer> groundY) {
            return new Result(null, failure, rimY, groundY, Set.of(), Set.of(), Set.of(), shape);
        }

        /** The ring closed and was measured: found, or failed only on its pit. */
        public boolean closedRing() {
            return !groundY.isEmpty();
        }

        public boolean found() {
            return tiles != null && !tiles.isEmpty();
        }
    }

    public static Result scan(ServerLevel level, BlockPos gatePos, Direction interiorDirection) {
        return scan(level, gatePos, interiorDirection, null);
    }

    /**
     * @param ladderColumn a saved site's ladder column ({@link Columns#key}): its hole is the pit;
     *                     null for a new site (the largest hole beside rim ground)
     */
    public static Result scan(ServerLevel level, BlockPos gatePos, Direction interiorDirection,
                              @Nullable Long ladderColumn) {
        int rimY = gatePos.getY();
        BlockPos start = gatePos.relative(interiorDirection);
        if (!isClear(level, start) || !isClear(level, start.above())) {
            return Result.failed(RegistrationFailure.DIG_SITE_BLOCKED_ENTRANCE, rimY, null);
        }
        if (groundY(level, start.getX(), start.getZ(), rimY) != rimY - 1) {
            return Result.failed(RegistrationFailure.DIG_SITE_GATE_OVER_DROP, rimY, null);
        }

        Set<Long> inside = new LinkedHashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        inside.add(Columns.key(start.getX(), start.getZ()));
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos next = cur.relative(dir);
                long key = Columns.key(next.getX(), next.getZ());
                if (inside.contains(key) || !isClear(level, next)) continue;
                if (!level.isLoaded(next)) {
                    return Result.failed(RegistrationFailure.DIG_SITE_OPEN_OR_TOO_LARGE, rimY, null);
                }
                inside.add(key);
                if (inside.size() > RelicHunterBalance.MAX_INSIDE_TILES) {
                    return Result.failed(RegistrationFailure.DIG_SITE_OPEN_OR_TOO_LARGE, rimY, null);
                }
                queue.add(next);
            }
        }

        Map<Long, Integer> ground = new HashMap<>();
        Set<BlockPos> tiles = new LinkedHashSet<>();
        Set<BlockPos> rimTiles = new LinkedHashSet<>();
        Set<Long> holes = new LinkedHashSet<>();
        Set<Long> rimCells = new HashSet<>();
        Map<Long, BlockPos> floorFeet = new HashMap<>();
        for (long key : inside) {
            int x = Columns.x(key), z = Columns.z(key);
            int y = groundY(level, x, z, rimY);
            ground.put(key, y);
            if (y == rimY - 1) {
                BlockPos feet = new BlockPos(x, rimY, z);
                // Rim ground either way: the pit's edge and the ladder spot read it.
                rimCells.add(key);
                // A place to stand only where the walking map has room to stand
                // (12-21, roofed dig halls): under a roof one block up, villagers
                // never got there, yet the workshop beside it and the druid's
                // spot counted it.
                if (com.alex.test.village.NavGraph.standingCandidate(level, feet).headroom()) {
                    rimTiles.add(feet);
                    tiles.add(feet);
                }
            } else {
                holes.add(key);
                BlockPos floor = new BlockPos(x, y, z);
                if (level.getFluidState(floor).isEmpty()) floorFeet.put(key, floor.above());
            }
        }

        // Only the hole the ladder goes into is the pit; other holes in the ring
        // are left alone (not dug, not refilled, not stood in).
        Set<Long> pit = PitShape.keptHole(holes, rimCells, ladderColumn,
                Columns.key(start.getX(), start.getZ()));
        for (long key : pit) {
            BlockPos feet = floorFeet.get(key);
            if (feet != null) tiles.add(feet);
        }

        PitShape.Result shape = PitShape.measure(ground, pit, rimY, inside.size());
        RegistrationFailure failure = switch (shape.problem()) {
            case NONE -> null;
            case TOO_BIG -> RegistrationFailure.DIG_SITE_OPEN_OR_TOO_LARGE;
            case TOO_SMALL -> RegistrationFailure.DIG_SITE_TOO_SMALL;
            case TOO_SHALLOW -> RegistrationFailure.DIG_SITE_TOO_SHALLOW;
        };
        if (failure != null) return Result.measuredFailure(failure, rimY, shape, ground);
        return new Result(tiles, null, rimY, ground, rimTiles, pit, holes, shape);
    }

    /**
     * Another building's entrance standing inside this ring (on the rim ground
     * or down in a hole), or null. One Dig Site per ring: two tokens on one ring
     * both took the same pit (12-06 log), and a hunter of either dug the other's.
     */
    @Nullable
    public static BlockPos rivalInside(Result scan, java.util.Collection<BlockPos> rivalEntries) {
        if (!scan.found()) return null;
        for (BlockPos entry : rivalEntries) {
            Integer ground = scan.groundY().get(Columns.key(entry.getX(), entry.getZ()));
            if (ground != null && entry.getY() > ground && entry.getY() <= scan.rimY() + 1) return entry;
        }
        return null;
    }

    /** The y of the first block below the rim with a collision box or a fluid. */
    public static int groundY(ServerLevel level, int x, int z, int rimY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, rimY - 1, z);
        int lowest = Math.max(level.getMinBuildHeight(), rimY - 1 - MAX_SEARCH_DEPTH);
        for (int y = rimY - 1; y >= lowest; y--) {
            pos.setY(y);
            if (!isClearGround(level, pos)) return y;
        }
        return lowest - 1;
    }

    /** Open at the rim height: no collision box, no fluid, not a fence, wall or gate. */
    private static boolean isClear(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return false;
        if (isFenceLike(state)) return false;
        if (isFloorCarpet(level, pos, state)) return true;
        return state.getCollisionShape(level, pos).isEmpty();
    }

    /**
     * A carpet lying on solid ground is floor, not edge (12-21, for walled dig
     * halls): the walking map counts it the same way (NavGraph.floorCoveringHeight),
     * with the feet in the carpet's own cell. Before, a carpet just inside the
     * entrance refused the site and carpets on the rim cut it apart. A carpet
     * over a hole or water stays edge.
     */
    private static boolean isFloorCarpet(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock)) return false;
        BlockPos below = pos.below();
        BlockState under = level.getBlockState(below);
        return under.getFluidState().isEmpty() && !under.getCollisionShape(level, below).isEmpty();
    }

    /** Open below the rim: ladders, torches and plants are not ground. */
    private static boolean isClearGround(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return false;
        if (state.getBlock() instanceof net.minecraft.world.level.block.LadderBlock) return true;
        return state.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isFenceLike(BlockState state) {
        return state.getBlock() instanceof FenceBlock
                || state.getBlock() instanceof WallBlock
                || state.getBlock() instanceof FenceGateBlock;
    }
}
