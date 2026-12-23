package com.alex.test.village.villagers.farmer.crops;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.Optional;

/**
 * A farmer-workable crop family: what item plants it, what block(s) represent
 * it planted, when it is ready, where it may be planted, and how it is
 * harvested. Instances come from reloadable datapack JSON
 * (see {@code CropDefinitionReloadListener}) under {@code data/<namespace>/farmer_crops/*.json},
 * not from Java source.
 */
public record CropDefinition(
        ResourceLocation id,
        ItemMatcher plantingItem,
        BlockMatcher cropBlock,
        CropMaturity maturity,
        CropPlantingStrategy planting,
        CropHarvestStrategy harvest,
        HarvestTool harvestTool) {

    public boolean matchesPlantingItem(Item item) {
        return plantingItem.matches(item);
    }

    public boolean matchesCropBlock(Block block) {
        return cropBlock.matches(block);
    }

    /**
     * A single concrete item that stands in for this definition's planting
     * item, used wherever farmer logic needs to search inventory/storage for
     * a real {@link Item} (inventory and storage APIs work on exact items,
     * not tags). Present for a single-item or any-of-with-a-single-item
     * matcher; absent for a purely tag-based planting item, in which case
     * this crop cannot be auto-selected for supply fetching or inferred
     * replanting (it can still be discovered, harvested and replanted
     * wherever it is already planted, since that path resolves the
     * definition directly from the crop block, not the planting item).
     */
    public Optional<Item> representativePlantingItem() {
        // Java 17 (1.20.1) has no pattern switch: the same three cases as instanceof checks.
        if (plantingItem instanceof ItemMatcher.Single single) {
            return Optional.of(single.item());
        }
        if (plantingItem instanceof ItemMatcher.AnyOf anyOf) {
            return anyOf.matchers().stream()
                    .filter(matcher -> matcher instanceof ItemMatcher.Single)
                    .map(matcher -> ((ItemMatcher.Single) matcher).item())
                    .findFirst();
        }
        return Optional.empty(); // ItemMatcher.Tagged
    }

    /**
     * A concrete planted block for inventory-only helpers that cannot query a
     * world position. As with {@link #representativePlantingItem()}, tag-only
     * definitions deliberately have no representative.
     */
    public Optional<Block> representativeCropBlock() {
        // Java 17 (1.20.1) has no pattern switch: the same three cases as instanceof checks.
        if (cropBlock instanceof BlockMatcher.Single single) {
            return Optional.of(single.block());
        }
        if (cropBlock instanceof BlockMatcher.AnyOf anyOf) {
            return anyOf.matchers().stream()
                    .filter(matcher -> matcher instanceof BlockMatcher.Single)
                    .map(matcher -> ((BlockMatcher.Single) matcher).block())
                    .findFirst();
        }
        return Optional.empty(); // BlockMatcher.Tagged
    }
}
