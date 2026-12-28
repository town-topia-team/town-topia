package com.alex.test.village.villagers.cook;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.tokens.VillageFood;
import com.alex.test.village.villagers.cook.settings.KitchenRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * "First Pumpkin Pie": the first time a village makes a dish, it stands in the Village Log (no
 * chat line: the user took it out). A village from before this was kept starts with every
 * dish one of its cooks has made or that lies in its storage, so nothing old is called new.
 */
public final class FirstDishes {

    private FirstDishes() {}

    /**
     * {@code cook} finished a batch of {@code dish}. Call it before the cook's own list of dishes
     * takes the dish in: the village's list may still have to be made from those.
     */
    public static void made(VillageManager village, ServerLevel level, NpcEntity cook, Item dish) {
        if (!VillageFood.isDish(dish)) return;
        KitchenRules rules = village.rules().kitchen();
        String key = key(dish);
        CompoundTag made = rules.dishesMade();
        if (made == null) made = madeSoFar(village, level);
        else if (made.contains(key)) return;
        boolean first = !made.contains(key);
        made.putBoolean(key, true);
        rules.setDishesMade(made);
        village.markPersistentDataDirty();
        if (first) log(village, level, cook, dish);
    }

    /** Every dish the village has made up to now, by id. Changes nothing. */
    public static CompoundTag known(VillageManager village, ServerLevel level) {
        CompoundTag made = village.rules().kitchen().dishesMade();
        return made == null ? madeSoFar(village, level) : made.copy();
    }

    /** {@code dish} is not in {@link #known}. */
    public static boolean isNew(CompoundTag known, Item dish) {
        return VillageFood.isDish(dish) && !known.contains(key(dish));
    }

    /**
     * The dishes made for the first time while nobody was near, logged once that time is written
     * down. {@code known}: what the village had made before.
     */
    public static void madeAway(VillageManager village, ServerLevel level, CompoundTag known, Map<Item, NpcEntity> dishes) {
        KitchenRules rules = village.rules().kitchen();
        // The cooks' own lists have the new dishes by now.
        if (rules.dishesMade() == null) rules.setDishesMade(known.copy());
        dishes.forEach((dish, cook) -> made(village, level, cook, dish));
    }

    private static void log(VillageManager village, ServerLevel level, NpcEntity cook, Item dish) {
        VillageLog.record(village, level, VillageLog.Kind.DISH,
                Tr.c("log.dynamicvillages.first_dish", "First %1$s, made by %2$s",
                        dish.getDescription(), cook.getDisplayName()),
                null, cook.blockPosition());
    }

    private static CompoundTag madeSoFar(VillageManager village, ServerLevel level) {
        CompoundTag made = new CompoundTag();
        for (VillagerModel villager : village.getVillagers()) {
            NpcEntity body = villager.puppet();
            if (body == null) continue;
            for (String dish : body.getBrainData().getCompound(VillagerBrain.TAG_COOK_DISHES_LEARNED).getAllKeys()) {
                made.putBoolean(dish, true);
            }
        }
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (var chest : storage.inventories(level)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (VillageFood.isChefMade(stack)) made.putBoolean(key(stack.getItem()), true);
                }
            }
        }
        return made;
    }

    private static String key(Item dish) {
        return BuiltInRegistries.ITEM.getKey(dish).toString();
    }
}
