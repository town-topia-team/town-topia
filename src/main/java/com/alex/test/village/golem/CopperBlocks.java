package com.alex.test.village.golem;

import com.alex.test.village.golem.copper.CopperAge;
import net.minecraft.world.item.HoneycombItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** The plain copper block in all its greens, waxed or not: what a copper golem's statue stands on. */
public final class CopperBlocks {

    private static final List<Block> BY_AGE = List.of(Blocks.COPPER_BLOCK, Blocks.EXPOSED_COPPER, Blocks.WEATHERED_COPPER, Blocks.OXIDIZED_COPPER);

    private CopperBlocks() {}

    private static Block unwaxed(BlockState state) {
        return HoneycombItem.WAX_OFF_BY_BLOCK.get().getOrDefault(state.getBlock(), state.getBlock());
    }

    public static boolean isOne(BlockState state) {
        return BY_AGE.contains(unwaxed(state));
    }

    public static boolean isWaxed(BlockState state) {
        return isOne(state) && !BY_AGE.contains(state.getBlock());
    }

    /** As green as the block. */
    public static CopperAge ageOf(BlockState state) {
        return CopperAge.byNumber(BY_AGE.indexOf(unwaxed(state)));
    }
}
