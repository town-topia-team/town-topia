package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Set;

/**
 * Which item a block of a blueprint costs: the one place that says so (how many:
 * {@code BlueprintMaterials.itemsPerBlock}). Its own item, except for ground: grass, podzol, mycelium,
 * a path and farmland cost one Dirt, since no village gets those as items. Still water costs a Water Bucket (the empty one
 * goes back), a vine that is no item what its tip costs, and a potted plant the pot and, as the only block that costs two
 * different things, the plant ({@link #plant}). What costs nothing here is never built.
 *
 * <p>A Grass Block does wherever Dirt is asked for. Both are counted as Dirt ({@link #counted}), in what an
 * order needs, what storage and the pack hold and what players gave, so every list says the same. Only
 * where a real stack is moved do the two differ: go through {@link #all} there.
 *
 * <p>Common code: the desk counts with it on the client.
 */
public final class BuildItems {
    private BuildItems() {}

    private static final List<Item> DIRT_FIRST = List.of(Items.DIRT, Items.GRASS_BLOCK);
    private static final List<Item> GRASS_FIRST = List.of(Items.GRASS_BLOCK, Items.DIRT);

    /**
     * Blocks only creative mode gives, that a downloaded house may well hold: nobody can bring one, so he never waits for
     * it. What he is given or finds in storage he uses all the same.
     */
    private static final Set<Item> NEVER_HAD = Set.of(Items.BEDROCK, Items.BARRIER, Items.LIGHT, Items.STRUCTURE_VOID,
            Items.STRUCTURE_BLOCK, Items.JIGSAW, Items.COMMAND_BLOCK, Items.CHAIN_COMMAND_BLOCK, Items.REPEATING_COMMAND_BLOCK,
            Items.SPAWNER, Items.TRIAL_SPAWNER, Items.VAULT, Items.END_PORTAL_FRAME, Items.REINFORCED_DEEPSLATE,
            Items.BUDDING_AMETHYST, Items.SUSPICIOUS_SAND, Items.SUSPICIOUS_GRAVEL, Items.FROGSPAWN, Items.CHORUS_PLANT,
            Items.PETRIFIED_OAK_SLAB);

    /** No village can ever get this block ({@link #NEVER_HAD}). */
    public static boolean neverHad(Item item) {
        return NEVER_HAD.contains(item);
    }

    /** Dirt with something on top that no village can get as an item. */
    public static boolean isGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND);
    }

    /** Still water: poured from a Water Bucket. The reader has left out what is too much for that (SmallWater). */
    public static boolean isWater(BlockState state) {
        return state.is(Blocks.WATER) && state.getValue(LiquidBlock.LEVEL) == 0;
    }

    /** The item this block is counted as; air when it has none. */
    public static Item of(BlockState wanted) {
        if (WalkFeel.buildGround && isGround(wanted)) return Items.DIRT;
        if (isWater(wanted)) return Items.WATER_BUCKET;
        if (wanted.is(Blocks.CAVE_VINES_PLANT)) return Items.GLOW_BERRIES;
        if (wanted.is(Blocks.WEEPING_VINES_PLANT)) return Items.WEEPING_VINES;
        if (wanted.is(Blocks.TWISTING_VINES_PLANT)) return Items.TWISTING_VINES;
        if (wanted.is(Blocks.BIG_DRIPLEAF_STEM)) return Items.BIG_DRIPLEAF;
        if (wanted.is(Blocks.BAMBOO_SAPLING)) return Items.BAMBOO;
        Block block = wanted.getBlock();
        // Without an item for its plant a pot is left out whole, or the plant would be a gift.
        if (isPotted(block)) return plant(wanted) == Items.AIR ? Items.AIR : ((FlowerPotBlock) block).getEmptyPot().asItem();
        return block.asItem();
    }

    /** What a potted plant costs besides its pot; air for every other block. One of it goes into one block. */
    public static Item plant(BlockState wanted) {
        return isPotted(wanted.getBlock()) ? ((FlowerPotBlock) wanted.getBlock()).getPotted().asItem() : Items.AIR;
    }

    private static boolean isPotted(Block block) {
        return block instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR;
    }

    /** How many of {@code item} this block takes. */
    public static int count(BlockState wanted, Item item) {
        if (item == Items.AIR) return 0;
        return (of(wanted) == item ? BlueprintMaterials.itemsPerBlock(wanted) : 0) + (plant(wanted) == item ? 1 : 0);
    }

    /** What an item somebody holds is counted as. */
    public static Item counted(Item held) {
        return WalkFeel.buildGround && held == Items.GRASS_BLOCK ? Items.DIRT : held;
    }

    /** {@code held} does where {@code item} is asked for. */
    public static boolean does(Item held, Item item) {
        return held == item || item == Items.DIRT && counted(held) == item;
    }

    /** The real items that do for {@code item}, the one to use up first in front. */
    public static List<Item> all(Item item) {
        return WalkFeel.buildGround && item == Items.DIRT ? DIRT_FIRST : List.of(item);
    }

    /** The same for this block: a Grass Block goes first where grass is wanted. */
    public static List<Item> all(BlockState wanted) {
        return WalkFeel.buildGround && wanted.is(Blocks.GRASS_BLOCK) ? GRASS_FIRST : all(of(wanted));
    }
}
