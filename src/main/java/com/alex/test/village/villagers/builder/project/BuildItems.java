package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.WalkFeel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Which item a block of a blueprint costs: the one place that says so (how many:
 * {@code BlueprintMaterials.itemsPerBlock}). Its own item, except for ground: grass, podzol, mycelium,
 * a path and farmland cost one Dirt, since no village gets those as items.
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

    /** Dirt with something on top that no village can get as an item. */
    public static boolean isGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.FARMLAND);
    }

    /** The item this block is counted as; air when it has none. */
    public static Item of(BlockState wanted) {
        return WalkFeel.buildGround && isGround(wanted) ? Items.DIRT : wanted.getBlock().asItem();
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
