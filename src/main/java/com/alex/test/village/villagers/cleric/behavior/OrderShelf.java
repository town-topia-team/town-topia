package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.building.SophisticatedCompat;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.NavGraph;
import com.alex.test.village.villagers.cleric.potions.PotionOrderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.List;

/** A chest or barrel of an Infirmary with room for a brew, and the tile a cleric puts it in from. {@code high}: one block above that tile. */
record OrderShelf(BlockPos chest, BlockPos tile, boolean high) {

    /** The nearest one it can stand before; one on the floor before one a block up. */
    @Nullable
    static OrderShelf nearest(Activity.Context ctx) {
        NavGraph graph = ctx.mgr().graph();
        if (graph == null) return null;
        BlockPos from = ctx.npc().blockPosition();
        OrderShelf best = null;
        double least = Double.MAX_VALUE;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!building.isValid() || !(building instanceof InfirmaryBuilding infirmary)) continue;
            for (BlockPos chest : infirmary.getShelves()) {
                if (!hasRoom(ctx.level(), chest)) continue;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    for (int down = 0; down <= 1; down++) {
                        BlockPos tile = chest.relative(side).below(down);
                        double way = tile.distSqr(from) + down * 64;
                        if (way < least && !ctx.model().hasRecentMoveFailure(tile) && infirmary.getNavMeshBlocks().contains(tile)
                                && BrewingStands.isUsable(ctx.level(), graph, tile, ctx.npc().getNpcId())) {
                            best = new OrderShelf(chest, tile, down == 1);
                            least = way;
                        }
                    }
                }
            }
        }
        return best;
    }

    /** Whether any shelf of the village has room for a brew. */
    static boolean anyRoom(VillageManager village, ServerLevel level) {
        for (Building building : village.getBuildings()) {
            if (!building.isValid() || !(building instanceof InfirmaryBuilding infirmary)) continue;
            for (BlockPos chest : infirmary.getShelves()) if (hasRoom(level, chest)) return true;
        }
        return false;
    }

    static boolean hasRoom(ServerLevel level, BlockPos chest) {
        StorageInventory inside = level.isLoaded(chest) ? StorageContainers.inventory(level, chest) : null;
        // A chest of another mod may take only what it is locked to, or do away with what is put in.
        return inside != null && inside.emptySlots() >= PotionOrderRules.BATCH && takes(inside, new ItemStack(Items.POTION))
                && !SophisticatedCompat.transformsItems(level.getBlockEntity(chest));
    }

    private static boolean takes(StorageInventory inside, ItemStack bottle) {
        return inside.insert(bottle.copy(), true).isEmpty();
    }

    /** Puts all of them in, or, with no room left for them, none. */
    boolean put(ServerLevel level, List<ItemStack> bottles) {
        if (!hasRoom(level, chest)) return false;
        StorageInventory inside = StorageContainers.inventory(level, chest);
        if (inside == null) return false;
        for (ItemStack bottle : bottles) if (!takes(inside, bottle)) return false;
        for (ItemStack bottle : bottles) {
            ItemStack rest = inside.insert(bottle, false);
            if (!rest.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, tile, rest);
        }
        return true;
    }
}
