package com.alex.test.town;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.stats.FoodCatalog;
import com.alex.test.village.stats.HungerSystem;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/** How many days the food in a village's storages lasts, for the Mayor's Overview. */
final class FoodStock {

    /** What an average worker burns in a day ({@link HungerSystem}: awake, asleep, work and walking together). */
    private static final float HUNGER_PER_DAY = 127f;
    /** A child does no work. */
    private static final float CHILD_HUNGER_PER_DAY = 90f;
    /** Past this the number says nothing more. */
    static final int MOST = 99;

    private FoodStock() {}

    /** Whole days, at most {@link #MOST}; -1 when nobody lives here. Storages in land not loaded are left out. */
    static int days(VillageManager village, ServerLevel level) {
        float need = 0f;
        for (VillagerModel model : village.getVillagers()) {
            need += model.brain().profession() == Profession.CHILD ? CHILD_HUNGER_PER_DAY : HUNGER_PER_DAY;
        }
        if (need <= 0f) return -1;
        float fill = 0f;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()
                    || !level.isLoaded(storage.getItemFramePos())) continue;
            // Spoiled food is not in this index, so it does not count.
            for (var chest : StorageBuilding.inventories(level,
                    storage.findChestsWithResource(level, StorageBuilding.ResourceType.FOOD))) {
                for (int i = 0; i < chest.size(); i++) fill += fill(level, storage, chest.peek(i));
            }
        }
        return Math.min(MOST, (int) (fill / need));
    }

    private static float fill(ServerLevel level, StorageBuilding storage, ItemStack stack) {
        if (stack.isEmpty() || !storage.mayUse(level, stack)) return 0f;
        FoodProperties food = VillageItemOwnership.villagerFood(stack, null);
        if (food == null || FoodCatalog.tier(stack, food) == FoodCatalog.Tier.SPOILED) return 0f;
        return stack.getCount() * HungerSystem.hungerRestoredByFood(food) * FoodCatalog.fillShare(stack, food);
    }
}
