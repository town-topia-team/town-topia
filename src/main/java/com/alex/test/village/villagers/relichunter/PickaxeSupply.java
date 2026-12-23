package com.alex.test.village.villagers.relichunter;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.miner.PickaxeUtils;
import com.alex.test.village.villagers.miner.settings.MinerSettingsSchema;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToLongFunction;

/**
 * The Relic Hunter's pickaxe (2026-12-21), for the stone under the earth. Fetched
 * like the Miner's, but the Miners come first:
 *
 * <ul>
 *   <li>Wood, stone, gold and iron: taken freely, but while a Miner of the village
 *       has no pickaxe at all, only a wooden one.</li>
 *   <li>Diamond: only once every Miner has a diamond or netherite one that is not nearly
 *       worn out: the new one in storage is meant for that Miner (a Miner set never to use
 *       diamond does not count, one out of sight counts as without).</li>
 *   <li>Netherite: never.</li>
 *   <li>One it already carries it keeps, whatever a Miner loses later.</li>
 * </ul>
 *
 * With "Cutting Stone" off it wants none, and one it still carries goes to storage.
 */
public final class PickaxeSupply {

    private PickaxeSupply() {}

    private static final List<Item> KINDS = List.of(
            Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.GOLDEN_PICKAXE, Items.IRON_PICKAXE);

    public static final ProfessionToolRequirement REQUIREMENT = new ProfessionToolRequirement() {
        @Override public String activityName() { return "get_pickaxe"; }
        @Override public TagKey<Item> toolTag() { return ItemTags.PICKAXES; }
        @Override public Set<Item> allowedTools(Activity.Context ctx) { return allowed(ctx.npc(), ctx.mgr()); }
        @Override public boolean canCraft(Activity.Context ctx) { return cutsStone(ctx.npc()); }
        @Override public ItemStack craftedTool(Activity.Context ctx) { return new ItemStack(Items.WOODEN_PICKAXE); }
        /** Three planks and two sticks, as the Miner's. */
        @Override public int woodCost() { return 4; }
        @Override public int craftTicks() { return 240; }
        @Override public ToLongFunction<ItemStack> quality(Activity.Context ctx) { return PickaxeUtils::quality; }
        /** Without one it still brushes the earth. */
        @Override public boolean requiredForWork() { return false; }
    };

    /** Whether the player lets this Relic Hunter cut stone ("Cutting Stone"). */
    public static boolean cutsStone(NpcEntity npc) {
        return ProfessionSettings.of(npc, RelicHunterSettingsSchema.SCHEMA).getBool(RelicHunterSettingsSchema.CUT_STONE);
    }

    /** The pack slot of the pickaxe it cuts stone with, or -1: none, or cutting is off. */
    public static int slot(NpcEntity npc) {
        if (!cutsStone(npc)) return -1;
        return PickaxeUtils.findFastestUsablePickaxeSlot(npc.getInventory(), CARRIED, null);
    }

    /** Every kind it may work with once it is in the pack. */
    private static final Set<Item> CARRIED = Set.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE,
            Items.GOLDEN_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE);

    /** The kinds it may have now (see the class comment). */
    private static Set<Item> allowed(NpcEntity npc, VillageManager village) {
        if (!cutsStone(npc)) return Set.of();
        boolean minerWithout = false;
        boolean minersHaveDiamond = true;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity other = model.puppet();
            if (other == null || !other.isAlive()) {
                // Out of sight: it may be a Miner still waiting for its diamond pickaxe.
                minersHaveDiamond = false;
                continue;
            }
            if (other.getProfession() != Profession.MINER) continue;
            ProfessionSettings settings = ProfessionSettings.of(other, MinerSettingsSchema.SCHEMA);
            if (!settings.getBool(MinerSettingsSchema.WORK_ENABLED)) continue;
            boolean any = false, diamond = false;
            InventoryManager pack = other.getInventory();
            for (int i = 0; i < InventoryManager.SIZE; i++) {
                ItemStack stack = pack.getSlot(i);
                if (!pack.mayUse(stack) || !PickaxeUtils.isUsablePickaxe(stack)) continue;
                any = true;
                if ((stack.is(Items.DIAMOND_PICKAXE) || stack.is(Items.NETHERITE_PICKAXE))
                        && !com.alex.test.village.villagers.blacksmith.ForgeOrderBook.isWorn(stack)) diamond = true;
            }
            if (!any) minerWithout = true;
            if (!diamond && settings.isAllowed(MinerSettingsSchema.ALLOWED_PICKAXE_TIERS,
                    MinerSettingsSchema.TIER_DIAMOND)) minersHaveDiamond = false;
        }
        Set<Item> allowed = new LinkedHashSet<>();
        if (minerWithout) allowed.add(Items.WOODEN_PICKAXE);
        else allowed.addAll(KINDS);
        if (minersHaveDiamond && !minerWithout) allowed.add(Items.DIAMOND_PICKAXE);
        InventoryManager pack = npc.getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (CARRIED.contains(stack.getItem()) && pack.mayUse(stack)) allowed.add(stack.getItem());
        }
        return allowed;
    }
}
