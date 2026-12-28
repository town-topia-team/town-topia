package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.villagers.cleric.ClericBalance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a cleric has in its satchel for healing potions: one nether wart and one
 * melon slice make a batch. Kept as a number, saved with it: melon in the pack
 * would be eaten, or given to the hungry.
 */
public final class ClericGoods {

    private static final String TAG = "ClericBrewGoods";

    private ClericGoods() {}

    public static int batches(NpcEntity cleric) {
        return cleric.getBrainData().getInt(TAG);
    }

    static boolean useBatch(NpcEntity cleric) {
        int have = batches(cleric);
        if (have <= 0) return false;
        cleric.getBrainData().putInt(TAG, have - 1);
        return true;
    }

    /** Puts the pairs a trip to storage brought into the satchel; how many. */
    static int packAway(NpcEntity cleric) {
        InventoryManager pack = cleric.getInventory();
        int pairs = Math.min(Math.min(count(pack, Items.NETHER_WART), count(pack, Items.MELON_SLICE)),
                ClericBalance.GOODS_BATCHES - batches(cleric));
        if (pairs <= 0) return 0;
        remove(pack, Items.NETHER_WART, pairs);
        remove(pack, Items.MELON_SLICE, pairs);
        CompoundTag data = cleric.getBrainData();
        data.putInt(TAG, data.getInt(TAG) + pairs);
        return pairs;
    }

    static int count(InventoryManager pack, Item item) {
        int count = 0;
        for (ItemStack stack : pack.getSlots()) if (stack != null && stack.is(item) && pack.mayUseAsMaterial(stack)) count += stack.getCount();
        return count;
    }

    static void remove(InventoryManager pack, Item item, int amount) {
        ItemStack[] slots = pack.getSlots();
        for (int i = 0; i < slots.length && amount > 0; i++) {
            ItemStack stack = slots[i];
            if (stack == null || !stack.is(item) || !pack.mayUseAsMaterial(stack)) continue;
            int take = Math.min(amount, stack.getCount());
            pack.reduceSlot(i, take);
            amount -= take;
        }
    }
}
