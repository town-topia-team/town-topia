package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.block.ZalithPianoBlock;
import com.alex.test.village.villagers.builder.project.BuildItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The items a blueprint takes to build: one item per placed block, with the
 * exceptions a player would expect. The top half of a door or tall flower, the
 * head of a bed, lava and running water cost nothing (they come with the other half, or not at
 * all); a double slab costs two slabs, a cluster of candles or sea pickles one per
 * piece, a potted plant its pot and the plant. Air cells are clearing work, not material. Ground (grass, a path,
 * farmland) costs Dirt, still water a Water Bucket: which item a block costs is asked of {@link BuildItems}.
 * Its armour stands, no blocks at all, are counted too ({@link BlueprintKind#stands}).
 *
 * <p>Common code: the server counts the same way when it checks the storage room.
 */
public final class BlueprintMaterials {

    private BlueprintMaterials() {}

    /**
     * @param items        item to how many, most used first
     * @param total        all items together
     * @param noItem       placed blocks that have no item at all (fire, a piston head):
     *                     the Builder will skip them
     * @param dry          blocks of water and lava he does not pour
     */
    public record Result(Map<Item, Integer> items, int total, int noItem, int dry) {
        /** The items, most used first. */
        public List<Map.Entry<Item, Integer>> lines() {
            return new ArrayList<>(items.entrySet());
        }
    }

    public static Result count(Blueprint blueprint) {
        int[] perState = new int[blueprint.palette().size()];
        for (int i = 0; i < blueprint.volume(); i++) {
            int p = blueprint.paletteIndex(i);
            if (p != Blueprint.VOID) perState[p]++;
        }
        Map<Item, Integer> counts = new LinkedHashMap<>();
        int total = 0, noItem = 0, dry = 0;
        for (int p = 0; p < perState.length; p++) {
            if (perState[p] == 0) continue;
            BlockState state = blueprint.palette().get(p);
            if (AsNew.isLeftDry(state)) dry += perState[p];
            int each = itemsPerBlock(state);
            if (each == 0) continue;
            Item item = BuildItems.of(state);
            if (item == Items.AIR) {
                noItem += perState[p];
                continue;
            }
            counts.merge(item, each * perState[p], Integer::sum);
            total += each * perState[p];
            Item plant = BuildItems.plant(state);
            if (plant == Items.AIR) continue;
            counts.merge(plant, perState[p], Integer::sum);
            total += perState[p];
        }
        int stands = blueprint.kind().stands().size();
        if (stands > 0) counts.merge(Items.ARMOR_STAND, stands, Integer::sum);
        total += stands;
        List<Map.Entry<Item, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
        Map<Item, Integer> ordered = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : sorted) ordered.put(e.getKey(), e.getValue());
        return new Result(Collections.unmodifiableMap(ordered), total, noItem, dry);
    }

    /** How many of its item ({@link BuildItems#of}) one block of this state takes; 0 for free cells. */
    public static int itemsPerBlock(BlockState state) {
        if (state.isAir()) return 0;
        Block block = state.getBlock();
        if (block instanceof LiquidBlock) return BuildItems.isWater(state) ? 1 : 0;
        if (ZalithPianoBlock.isPianoOrBench(state)) return 0; // never built (BuildSite.need)
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return 0;
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return 0;
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) return 2;
        if (state.hasProperty(BlockStateProperties.FLOWER_AMOUNT)) return state.getValue(BlockStateProperties.FLOWER_AMOUNT);
        if (state.hasProperty(BlockStateProperties.CANDLES)) return state.getValue(BlockStateProperties.CANDLES);
        if (state.hasProperty(BlockStateProperties.PICKLES)) return state.getValue(BlockStateProperties.PICKLES);
        if (state.hasProperty(BlockStateProperties.EGGS)) return state.getValue(BlockStateProperties.EGGS);
        if (block instanceof SnowLayerBlock) return state.getValue(SnowLayerBlock.LAYERS);
        return 1;
    }
}
