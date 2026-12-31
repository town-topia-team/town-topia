package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.Tr;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * What goes under a building on a slope, so it doesn't hang in the air: below every block that is meant to stand on the
 * ground, down to the ground, at most {@link #DEEPEST} blocks. A column that finds no ground by then, or water, or
 * another building, stays open. The preview works it out from the player's world and the order from the server's, by
 * this one rule; the blocks become cells of the order's own blueprint ({@link #under}), so the Builder knows no difference.
 */
public final class Foundation {
    /** Most blocks under one block of the building. */
    public static final int DEEPEST = 6;

    private enum Below { GAP, GROUND, WATER, BLOCKED }

    private final Blueprint blueprint;
    private final BlockPos origin;
    private final int lowestY;
    private final Predicate<BlockPos> taken;
    /** Per column (z * sizeX + x) the row of the block that stands on the ground, or -1. */
    private final int[] feet;
    /** Per column how many blocks go under it. */
    private final int[] down;
    private int next;
    private int blocks, deep, water, blocked;

    /**
     * @param turned  as it will stand, its lowest corner at {@code origin}
     * @param lowestY nothing goes below this height ({@link #lowestY})
     * @param taken   a spot of another building
     */
    public Foundation(Blueprint turned, BlockPos origin, int lowestY, Predicate<BlockPos> taken) {
        this.blueprint = turned;
        this.origin = origin;
        this.lowestY = lowestY;
        this.taken = taken;
        this.feet = feet(turned);
        this.down = new int[feet.length];
    }

    /**
     * How far down a foundation may go there: not out of the world, not into the box of another order, and never so far
     * that the whole would be too big to be read again ({@link BlueprintLimits}).
     */
    public static int lowestY(int worldBottom, Blueprint turned, BlockPos origin, BiPredicate<BlockPos, BlockPos> ordered) {
        int plan = turned.sizeX() * turned.sizeZ(), y = origin.getY();
        int rows = Math.min(DEEPEST, Math.min(BlueprintLimits.MAX_AXIS, BlueprintLimits.MAX_VOLUME / plan) - turned.sizeY());
        while (y > worldBottom && origin.getY() - y < rows && !ordered.test(origin.atY(y - 1),
                new BlockPos(origin.getX() + turned.sizeX() - 1, y - 1, origin.getZ() + turned.sizeZ() - 1))) {
            y--;
        }
        return y;
    }

    /** The spot lies in this box, its corners included. */
    public static boolean within(BlockPos at, BlockPos min, BlockPos max) {
        return at.getX() >= min.getX() && at.getX() <= max.getX() && at.getY() >= min.getY() && at.getY() <= max.getY()
                && at.getZ() >= min.getZ() && at.getZ() <= max.getZ();
    }

    // =========================================================================
    // Which blocks stand on the ground
    // =========================================================================

    /**
     * The lowest row does, whatever the file. In a copied building, whose floor row is known, also what stands beside
     * the house (a step, a barrel, a fence): one row above the floor, with nothing said about the block below. A floor
     * further up counts only over a cellar; without rooms below it is a house on posts, open on purpose.
     */
    private static int[] feet(Blueprint blueprint) {
        int sizeX = blueprint.sizeX(), sizeZ = blueprint.sizeZ(), floor = Math.max(0, blueprint.floorRow());
        int top = blueprint.floorRow() < 0 ? 0 : Math.min(blueprint.sizeY() - 1, floor + 1);
        List<BlockState> palette = blueprint.palette();
        boolean[] stands = new boolean[palette.size()];
        for (int p = 0; p < stands.length; p++) stands[p] = stands(palette.get(p));
        boolean cellar = floor == 0;
        for (int i = 0; i < floor * sizeX * sizeZ && !cellar; i++) {
            int p = blueprint.paletteIndex(i);
            cellar = p != Blueprint.VOID && palette.get(p).isAir();
        }
        int[] feet = new int[sizeX * sizeZ];
        Arrays.fill(feet, -1);
        for (int z = 0; z < sizeZ; z++) {
            for (int x = 0; x < sizeX; x++) {
                for (int y = 0; y <= top; y++) {
                    int p = blueprint.paletteIndexAt(x, y, z);
                    if (p == Blueprint.VOID) continue;
                    // Air there on purpose: open below. Else the column's lowest block.
                    if (stands[p] && (y == 0 || cellar)) feet[z * sizeX + x] = y;
                    break;
                }
            }
        }
        return feet;
    }

    /** It rests on what is below it, not on a wall beside it or a ceiling above. */
    private static boolean stands(BlockState state) {
        if (state.isAir()) return false;
        return !state.getFluidState().isEmpty() || BlueprintKind.isDoor(state) || state.is(BlockTags.LEAVES)
                || state.getBlock() instanceof CarpetBlock
                || state.getBlock() instanceof TorchBlock && !(state.getBlock() instanceof WallTorchBlock)
                || state.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN, SupportType.CENTER);
    }

    // =========================================================================
    // Down to the ground
    // =========================================================================

    /** Looks at the next {@code columns} columns; true when that was the last of them. {@code seen}: its world is known there. */
    public boolean step(BlockGetter level, Predicate<BlockPos> seen, int columns) {
        int end = Math.min(feet.length, next + columns);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (; next < end; next++) {
            if (feet[next] < 0) continue;
            at.set(origin.getX() + next % blueprint.sizeX(), origin.getY() + feet[next], origin.getZ() + next / blueprint.sizeX());
            if (seen.test(at)) look(level, at);
        }
        return next >= feet.length;
    }

    private void look(BlockGetter level, BlockPos.MutableBlockPos at) {
        for (int n = 0; ; n++) {
            at.move(Direction.DOWN);
            BlockState there = level.getBlockState(at);
            Below below = taken.test(at) ? Below.BLOCKED : below(level, at, there);
            switch (below) {
                case GROUND -> {
                    down[next] = n;
                    blocks += n;
                    return;
                }
                case WATER -> {
                    water++;
                    return;
                }
                case BLOCKED -> {
                    blocked++;
                    return;
                }
                case GAP -> {
                    if (n == DEEPEST) {
                        deep++;
                        return;
                    }
                    if (at.getY() < lowestY) {
                        blocked++;
                        return;
                    }
                }
            }
        }
    }

    /** What the world has under a floor: plants and leaves give way, anything solid holds, the rest is somebody's. */
    private static Below below(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isEmpty()) return Below.WATER;
        // Leaves a player set stay.
        boolean grown = state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT);
        if (state.isAir() || state.canBeReplaced() || grown || state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.BAMBOO) || state.is(Blocks.BAMBOO_SAPLING) || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.CACTUS) || state.getBlock() instanceof BushBlock && !state.is(BlockTags.CROPS)) return Below.GAP;
        if (state.hasBlockEntity() || state.getCollisionShape(level, pos).isEmpty()) return Below.BLOCKED;
        return Below.GROUND;
    }

    /** Cobblestone when the village has enough to spare for all of it, or uses none at all ({@code free}); else dirt. */
    public static Block block(int stored, int buildingNeeds, int blocks, boolean free) {
        return free || stored >= buildingNeeds + blocks ? Blocks.COBBLESTONE : Blocks.DIRT;
    }

    // =========================================================================
    // What came out
    // =========================================================================

    public int sizeX() {
        return blueprint.sizeX();
    }

    public int sizeZ() {
        return blueprint.sizeZ();
    }

    /** Blocks that go under the building. */
    public int blocks() {
        return blocks;
    }

    /** Places that stay open below: deeper than {@link #DEEPEST}, over water, or over something that isn't his to build on. */
    public int open() {
        return deep + water + blocked;
    }

    /** "too deep", "over water" or "something is there": why most of the open ones stay open. */
    public String why() {
        return deep >= water && deep >= blocked ? Tr.s("screen.dynamicvillages.builder_desk.open_deep", "too deep") : water >= blocked ? Tr.s("screen.dynamicvillages.builder_desk.open_water", "over water")
                : Tr.s("screen.dynamicvillages.builder_desk.open_blocked", "something is there");
    }

    /** In this column the foundation's lowest row and the row over its highest one; the same number twice: none. Below 0 is under the box. */
    public int bottom(int x, int z) {
        int column = z * blueprint.sizeX() + x;
        return feet[column] - down[column];
    }

    public int top(int x, int z) {
        return feet[z * blueprint.sizeX() + x];
    }

    /** How many rows the foundation adds below the building's own box. */
    public int rows() {
        int rows = 0;
        for (int column = 0; column < feet.length; column++) if (down[column] > 0) rows = Math.max(rows, down[column] - feet[column]);
        return rows;
    }

    /** The building with its foundation of this block: a box {@link #rows} higher whose lowest corner lies as much lower. */
    public Blueprint under(BlockState fill) {
        int rows = rows(), sizeX = blueprint.sizeX(), sizeZ = blueprint.sizeZ(), shift = rows * sizeX * sizeZ;
        List<BlockState> palette = new ArrayList<>(blueprint.palette());
        int filled = palette.indexOf(fill);
        if (filled < 0) {
            filled = palette.size();
            palette.add(fill);
        }
        int[] cells = new int[blueprint.volume() + shift];
        Arrays.fill(cells, 0, shift, Blueprint.VOID);
        for (int i = 0; i < blueprint.volume(); i++) cells[shift + i] = blueprint.paletteIndex(i);
        for (int column = 0; column < feet.length; column++) {
            for (int n = 1; n <= down[column]; n++) cells[(rows + feet[column] - n) * sizeX * sizeZ + column] = filled;
        }
        Map<Integer, CompoundTag> data = new HashMap<>();
        for (int i : blueprint.blockEntityIndexes()) {
            data.put(shift + i, blueprint.blockEntityAt(blueprint.xOf(i), blueprint.yOf(i), blueprint.zOf(i)));
        }
        return new Blueprint(blueprint.name(), sizeX, blueprint.sizeY() + rows, sizeZ, palette, cells, data,
                blueprint.unknownBlocks(), blueprint.sourceFormat(), blueprint.dataVersion(),
                blueprint.floorRow() < 0 ? -1 : blueprint.floorRow() + rows).withKind(blueprint.kind().raised(rows));
    }
}
