package com.alex.test.village.villagers.relichunter;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * The Relic Hunter's brush: fetched from storage like any tool, never made by
 * the Relic Hunter itself (the Blacksmith makes them). Ladders are its other
 * kept supply, handled by the dig itself.
 */
public final class BrushSupply {

    private BrushSupply() {}

    public static final TagKey<Item> BRUSHES = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "brushes"));

    /** Ladders kept back from a deposit: enough to hang a fresh pit. */
    public static final int LADDERS_KEPT = 24;

    public static final ProfessionToolRequirement REQUIREMENT = new ProfessionToolRequirement() {
        @Override public String activityName() { return "get_brush"; }
        @Override public TagKey<Item> toolTag() { return BRUSHES; }
        @Override public Set<Item> allowedTools(Activity.Context ctx) { return Set.of(Items.BRUSH); }
        @Override public boolean canCraft(Activity.Context ctx) { return false; }
        @Override public ItemStack craftedTool(Activity.Context ctx) { return ItemStack.EMPTY; }
        @Override public int woodCost() { return 0; }
        @Override public int craftTicks() { return 0; }
        /** With a pickaxe it still has the stone to cut. */
        @Override public boolean requiredForWork(Activity.Context ctx) { return PickaxeSupply.slot(ctx.npc()) < 0; }
    };

    /** The pack slot of a brush it may use, or -1. */
    public static int brushSlot(NpcEntity npc) {
        InventoryManager inv = npc.getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (stack.is(Items.BRUSH) && inv.mayUse(stack) && ToolSelectionHelper.isUsableByDefault(stack)) return i;
        }
        return -1;
    }

    @Nullable
    public static ItemStack brush(NpcEntity npc) {
        int slot = brushSlot(npc);
        return slot < 0 ? null : npc.getInventory().getSlot(slot);
    }

    /** Ladders it carries and may use. */
    public static int ladders(NpcEntity npc) {
        return count(npc, Items.LADDER);
    }

    public static int count(NpcEntity npc, Item item) {
        InventoryManager inv = npc.getInventory();
        int total = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (stack.is(item) && inv.mayUse(stack)) total += stack.getCount();
        }
        return total;
    }

    /** Uses {@code amount} of {@code item} from the pack; false (and nothing used) if short. */
    public static boolean consume(NpcEntity npc, Item item, int amount) {
        if (count(npc, item) < amount) return false;
        InventoryManager inv = npc.getInventory();
        int left = amount;
        for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
            ItemStack stack = inv.getSlot(i);
            if (!stack.is(item) || !inv.mayUse(stack)) continue;
            int take = Math.min(left, stack.getCount());
            inv.reduceSlot(i, take);
            left -= take;
        }
        return true;
    }
}
