package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import com.alex.test.village.villagers.tools.ToolSpeed;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Set;
import java.util.function.ToLongFunction;

/** The Cartographer's shovel, for the roads that are paths: from storage, or a wooden one of the village's wood. */
public final class GetShovelActivity extends GetToolActivity {

    private static final Set<Item> SHOVELS = Set.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
            Items.GOLDEN_SHOVEL, Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL);

    public static final ProfessionToolRequirement REQUIREMENT = new ProfessionToolRequirement() {
        @Override public String activityName() { return "get_shovel"; }
        @Override public TagKey<Item> toolTag() { return ItemTags.SHOVELS; }
        /** None while the map has no path on it: storage visits bring along every tool that is allowed. */
        @Override public Set<Item> allowedTools(Context ctx) { return RoadWork.wantsShovel(ctx) ? SHOVELS : Set.of(); }
        @Override public boolean canCraft(Context ctx) { return true; }
        @Override public ItemStack craftedTool(Context ctx) { return new ItemStack(Items.WOODEN_SHOVEL); }
        @Override public int woodCost() { return 2; }
        @Override public int craftTicks() { return 160; }
        /** Everything else he does needs no tool. */
        @Override public boolean requiredForWork() { return false; }
        @Override public ToLongFunction<ItemStack> quality(Context ctx) { return ToolSpeed::quality; }
    };

    public GetShovelActivity() {
        super(REQUIREMENT);
    }

    /** Whether he has a shovel, or storage has one or the wood for one. */
    public static boolean canBeHad(VillageManager village, ServerLevel level, NpcEntity npc) {
        if (ToolSelectionHelper.findUsableToolSlot(npc.getInventory(), ItemTags.SHOVELS, SHOVELS, ToolSelectionHelper::isUsableByDefault) >= 0) return true;
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && (!storage.peekToolOfTypes(level, ItemTags.SHOVELS, SHOVELS, npc.getUUID()).isEmpty()
                    || storage.hasCraftingTable() && storage.freeWood(level, npc.getUUID()) >= REQUIREMENT.woodCost())) return true;
        }
        return false;
    }

    /** The shovel he works with, or -1. */
    static int slot(Context ctx) {
        return ToolSelectionHelper.findBestToolSlot(ctx.npc().getInventory(), ItemTags.SHOVELS, SHOVELS,
                ToolSelectionHelper::isUsableByDefault, ToolSpeed::quality);
    }
}
