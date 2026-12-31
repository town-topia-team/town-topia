package com.alex.test.village.villagers.sculptor;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemPart;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.mage.MageSettingsBridge;
import com.alex.test.village.villagers.mage.settings.MageSettingsSchema;
import com.alex.test.village.villagers.sculptor.settings.SculptorSettingsSchema;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/**
 * What a golem is made of and what the village has of it: iron blocks or ingots, a carved pumpkin, and for the
 * waking a Mage's amethyst or lapis or a Druid's bone meal. Counts only; it never takes anything.
 */
public final class SculptorSupplies {

    public static final int INGOTS_PER_BLOCK = 9;

    private SculptorSupplies() {}

    /** Whether it belongs to this job: his pack keeps it when he puts other things back in storage. */
    public static boolean isMaterial(ItemStack stack) {
        return stack.is(Items.IRON_BLOCK) || stack.is(Items.IRON_INGOT) || stack.is(Items.CARVED_PUMPKIN) || stack.is(Items.PUMPKIN)
                || stack.is(Items.SNOW_BLOCK) || stack.is(Items.COPPER_BLOCK) || stack.is(Items.COPPER_INGOT);
    }

    /** Ingots he may use: those in his pack, and those in storage past what the player told him to leave there. */
    public static int ironToUse(VillageManager village, ServerLevel level, NpcEntity npc) {
        return carried(npc, Items.IRON_BLOCK) * INGOTS_PER_BLOCK + carried(npc, Items.IRON_INGOT) + ironInStorage(village, level, npc);
    }

    /** Ingots he may take from storage. */
    public static int ironInStorage(VillageManager village, ServerLevel level, NpcEntity npc) {
        return SculptorBalance.ironToTake(stored(village, level, Items.IRON_BLOCK), stored(village, level, Items.IRON_INGOT),
                SculptorSettingsSchema.of(npc).getInt(SculptorSettingsSchema.KEEP_IRON));
    }

    /** How many of it storage can give for an upgrade: of iron only what is past the amount the player wants left there. {@code npc} null: any Sculptor of the village. */
    public static int toSpare(VillageManager village, ServerLevel level, Item item, @Nullable NpcEntity npc) {
        int there = stored(village, level, item);
        if (item != Items.IRON_INGOT && item != Items.IRON_BLOCK || there == 0) return there;
        for (VillagerModel model : village.getVillagers()) {
            if (npc != null) break;
            if (model.brain().profession() == Profession.SCULPTOR) npc = model.puppet();
        }
        if (npc == null) return there;
        int keep = SculptorSettingsSchema.of(npc).getInt(SculptorSettingsSchema.KEEP_IRON);
        int free = Math.max(0, stored(village, level, Items.IRON_BLOCK) * INGOTS_PER_BLOCK + stored(village, level, Items.IRON_INGOT) - keep);
        return Math.min(there, item == Items.IRON_BLOCK ? free / INGOTS_PER_BLOCK : free);
    }

    /** The most of it that one Sculptor of the village has in his pack: after a day broken off he keeps it for the next. */
    public static int carriedByOne(VillageManager village, Item item) {
        int most = 0;
        for (VillagerModel model : village.getVillagers())
            if (model.brain().profession() == Profession.SCULPTOR && model.puppet() != null) most = Math.max(most, carried(model.puppet(), item));
        return most;
    }

    /** What is left to put on a shape of this kind that stands there half: the blocks below the head, and the head. */
    public static WorkReason missingForRest(GolemKind kind, int blocks, boolean head, VillageManager village, ServerLevel level, NpcEntity npc) {
        if (kind == GolemKind.SNOW) {
            if (snowToUse(village, level, npc) < blocks) return noSnow(village, level);
        } else if (kind == GolemKind.COPPER) {
            if (copperToUse(village, level, npc) < blocks * INGOTS_PER_BLOCK) return WorkReason.NEEDS_COPPER;
        } else if (ironToUse(village, level, npc) < blocks * INGOTS_PER_BLOCK) return WorkReason.NEEDS_IRON;
        return head && !hasHead(village, level, npc) ? WorkReason.NEEDS_PUMPKIN : WorkReason.NONE;
    }

    /** What the next golem of this kind still needs, most important first, or NONE when all of it is there. */
    public static WorkReason missingForGolem(GolemKind kind, VillageManager village, ServerLevel level, NpcEntity npc) {
        if (kind == GolemKind.SNOW) {
            if (snowToUse(village, level, npc) < SculptorBalance.GOLEM_SNOW_BLOCKS) return noSnow(village, level);
        } else if (kind == GolemKind.COPPER) {
            if (copperToUse(village, level, npc) < SculptorBalance.GOLEM_COPPER_INGOTS) return WorkReason.NEEDS_COPPER;
        } else if (ironToUse(village, level, npc) < SculptorBalance.GOLEM_IRON_INGOTS) return WorkReason.NEEDS_IRON;
        if (!hasHead(village, level, npc)) return WorkReason.NEEDS_PUMPKIN;
        return WorkReason.NONE;
    }

    /** What a statue's next block still needs, or NONE. */
    public static WorkReason missingFor(GolemKind kind, GolemPart part, VillageManager village, ServerLevel level, NpcEntity npc) {
        if (!part.isHead() && kind == GolemKind.COPPER) return copperToUse(village, level, npc) < INGOTS_PER_BLOCK ? WorkReason.NEEDS_COPPER : WorkReason.NONE;
        if (!part.isHead() && kind == GolemKind.SNOW) return snowToUse(village, level, npc) < 1 ? noSnow(village, level) : WorkReason.NONE;
        if (!part.isHead()) return ironToUse(village, level, npc) < INGOTS_PER_BLOCK ? WorkReason.NEEDS_IRON : WorkReason.NONE;
        return hasHead(village, level, npc) ? WorkReason.NONE : WorkReason.NEEDS_PUMPKIN;
    }

    /** Snow blocks the Mage conjured: in his pack and in storage. */
    /** Copper in ingots, his own and the storage's. */
    public static int copperToUse(VillageManager village, ServerLevel level, NpcEntity npc) {
        return (carried(npc, Items.COPPER_BLOCK) + stored(village, level, Items.COPPER_BLOCK)) * INGOTS_PER_BLOCK
                + carried(npc, Items.COPPER_INGOT) + stored(village, level, Items.COPPER_INGOT);
    }

    public static int snowToUse(VillageManager village, ServerLevel level, NpcEntity npc) {
        return carried(npc, Items.SNOW_BLOCK) + stored(village, level, Items.SNOW_BLOCK);
    }

    /** Nobody but a Mage makes snow in a village: one that works, and has something to pay with. */
    public static WorkReason noSnow(VillageManager village, ServerLevel level) {
        WorkReason why = WorkReason.SNOW_NEEDS_MAGE;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain().profession() != Profession.MAGE) continue;
            NpcEntity mage = model.puppet();
            if (mage == null || carried(mage, Items.SNOW_BLOCK) > 0) return WorkReason.NEEDS_SNOW;
            if (!MageSettingsBridge.setting(mage, MageSettingsSchema.WORK_ENABLED)) continue;
            if (forSnow(village, level, mage, Items.AMETHYST_SHARD) + forSnow(village, level, mage, Items.LAPIS_LAZULI) >= SculptorBalance.REAGENTS_PER_SNOW_BLOCK)
                return WorkReason.NEEDS_SNOW;
            why = WorkReason.SNOW_NEEDS_MAGIC;
        }
        return why;
    }

    /**
     * What storage has of a reagent that this Mage may spend on snow. The ones it carries are for its spells, and what a
     * waking costs stays: a statue nobody can wake would stand in the way of the next golem.
     */
    public static int forSnow(VillageManager village, ServerLevel level, NpcEntity mage, Item reagent) {
        int amethyst = stored(village, level, Items.AMETHYST_SHARD), lapis = stored(village, level, Items.LAPIS_LAZULI);
        int free = Math.max(0, amethyst + lapis - SculptorBalance.WAKE_MAGE_REAGENTS);
        int first = isForSnow(mage, Items.AMETHYST_SHARD) ? Math.min(amethyst, free) : 0;
        return reagent == Items.AMETHYST_SHARD ? first : isForSnow(mage, Items.LAPIS_LAZULI) ? Math.min(lapis, free - first) : 0;
    }

    private static boolean isForSnow(NpcEntity mage, Item reagent) {
        return MageSettingsBridge.of(mage).isAllowed(MageSettingsSchema.ALLOWED_REAGENTS, BuiltInRegistries.ITEM.getKey(reagent).toString());
    }

    /** A carved pumpkin, or one as the Farmer grows them: he cuts the face into it himself. */
    private static boolean hasHead(VillageManager village, ServerLevel level, NpcEntity npc) {
        return headCarried(npc) != null || stored(village, level, Items.CARVED_PUMPKIN) + stored(village, level, Items.PUMPKIN) > 0;
    }

    /** The pumpkin in his pack he would use, carved ones first, or null. */
    @Nullable
    public static Item headCarried(NpcEntity npc) {
        return carried(npc, Items.CARVED_PUMPKIN) > 0 ? Items.CARVED_PUMPKIN : carried(npc, Items.PUMPKIN) > 0 ? Items.PUMPKIN : null;
    }

    /** Whether storage has what a Mage or a Druid spends on waking a golem. */
    public static boolean canPayWaking(VillageManager village, ServerLevel level, boolean mage) {
        if (!mage) return stored(village, level, Items.BONE_MEAL) >= SculptorBalance.WAKE_DRUID_BONE_MEAL;
        return stored(village, level, Items.AMETHYST_SHARD) + stored(village, level, Items.LAPIS_LAZULI)
                >= SculptorBalance.WAKE_MAGE_REAGENTS;
    }

    /** What the storage has of it that nobody else's order is waiting for. */
    public static int stored(VillageManager village, ServerLevel level, Item item) {
        StockReserves reserves = StockReserves.get(level.getServer());
        return Math.max(0, Math.min(reserves.villageTotal(village, level, item),
                reserves.free(village, level, item, Profession.SCULPTOR)));
    }

    public static int carried(NpcEntity npc, Item item) {
        int count = 0;
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) {
            ItemStack stack = npc.getInventory().getSlot(slot);
            if (stack.is(item) && npc.getInventory().mayUse(stack)) count += stack.getCount();
        }
        return count;
    }
}
