package com.alex.test.village.villagers.blacksmith;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.tokens.PlayerGear;
import com.alex.test.village.villagers.blacksmith.settings.BlacksmithSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.enchanter.EnchantNeeds;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Worn enchanted gear (and plain diamond helmets, chestplates and leggings) is mended instead of used until it breaks. Its owner fetches the
 * ingots and goes to the smith, the same visit as with an enchanted book ({@code BookFitting}): the piece never leaves
 * the owner's pack or body, so it cannot get lost on the way. The rules are {@link MendingRules}'.
 *
 * <p>Who takes books is who comes: Miner, Lumberjack, Farmer, Guard, Captain, Archer. A player's own gear is used as it
 * is, as with books. Bows and shields are not mended: no ingot does.
 */
public final class GearMending {

    private static final Item[] MATERIALS = {Items.IRON_INGOT, Items.DIAMOND, Items.NETHERITE_INGOT};
    /** Ingots of one kind kept for mending at most, for the whole village. */
    private static final int MOST_KEPT = 6;

    private static final Map<UUID, MendingRules.Trips> TRIPS = new HashMap<>();
    /** How long a villager has had something to be mended, for each material. */
    private static final Map<UUID, Map<Item, MendingRules.Wait>> WAITS = new HashMap<>();

    /** A worn piece, what mends it and how much of that. */
    public record Worn(EnchantNeeds.WorkTool tool, Item material, int pieces, float left) {}

    private GearMending() {}

    /** Another world: other villagers, another clock. */
    public static void clear() {
        TRIPS.clear();
        WAITS.clear();
    }

    /** What this villager should have mended, the piece nearest to breaking first; one of each material. */
    public static List<Worn> of(Activity.Context his) {
        NpcEntity npc = his.npc();
        if (!comes(npc)) return List.of();
        List<Worn> worn = new ArrayList<>();
        for (EnchantNeeds.WorkTool tool : EnchantNeeds.workTools(npc, his)) {
            ItemStack stack = tool.stack(npc);
            Item material = material(stack);
            if (material == null) continue;
            worn.add(new Worn(tool, material, pieces(stack, material), ForgeRecycling.durabilityLeft(stack)));
        }
        return MendingRules.worstFirst(worn, Worn::material, Worn::left);
    }

    /** Whether he takes his things to the smith at all: he goes in place of work, so not with his work switched off. */
    private static boolean comes(NpcEntity npc) {
        return EnchantNeeds.usesBooks(npc.getProfession()) && npc.workReason() != WorkReason.WORK_SWITCHED_OFF;
    }

    /** How much {@code material} goes into {@code stack}, which {@link #material} says it mends. */
    private static int pieces(ItemStack stack, Item material) {
        // A new netherite piece is a diamond one with a single ingot.
        int newCost = material == Items.NETHERITE_INGOT ? 1 : ForgeRecycling.salvageOf(stack.getItem()).count();
        return MendingRules.pieces(stack.getDamageValue(), stack.getMaxDamage(), newCost);
    }

    /** What mends {@code stack}, or null when it is not worn or not worth it. */
    @Nullable
    private static Item material(ItemStack stack) {
        if (stack.isEmpty() || !ForgeOrderBook.isWorn(stack) || PlayerGear.isPenalised(stack)) return null;
        ForgeRecycling.Salvage made = ForgeRecycling.salvageOf(stack.getItem());
        if (made == null) return null;
        for (Item material : MATERIALS) {
            if (!stack.getItem().isValidRepairItem(stack, new ItemStack(material))) continue;
            return MendingRules.worth(special(stack), material == Items.DIAMOND, made.count()) ? material : null;
        }
        return null;
    }

    private static boolean special(ItemStack stack) {
        int unbreaking = 0;
        for (var entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(Enchantments.UNBREAKING)) unbreaking = entry.getIntValue();
        }
        return MendingRules.special(stack.getEnchantments().size(), unbreaking);
    }

    /**
     * Whether {@code stack}, the very one in this villager's pack or on its body, is worn and it goes to the smith with
     * it: something it works with (not a spare, nor a farmer's axe, which gets no books either).
     */
    public static boolean isMended(Activity.Context his, ItemStack stack) {
        NpcEntity npc = his.npc();
        if (!comes(npc)) return false;
        Item material = material(stack);
        if (material == null || givenUp(npc.getNpcId(), material, his.level().getGameTime())) return false;
        for (EnchantNeeds.WorkTool tool : EnchantNeeds.workTools(npc, his)) if (tool.stack(npc) == stack) return true;
        return false;
    }

    /** As {@link #isMended}, and it lasts until then: the smith makes no new one yet. */
    public static boolean waits(Activity.Context his, ItemStack stack) {
        return isMended(his, stack) && MendingRules.waits(ForgeRecycling.durabilityLeft(stack), false);
    }

    /** Whether he may set off: not when his last trips all came to nothing. */
    public static boolean mayGo(NpcEntity npc, long now) {
        return !TRIPS.getOrDefault(npc.getNpcId(), MendingRules.Trips.NONE).givenUp(now);
    }

    private static boolean givenUp(UUID owner, Item material, long now) {
        MendingRules.Wait wait = WAITS.getOrDefault(owner, Map.of()).get(material);
        return TRIPS.getOrDefault(owner, MendingRules.Trips.NONE).givenUp(now)
                || wait != null && MendingRules.tooLong(wait.at(now).since(), now);
    }

    /** The ingots and diamonds the smith leaves alone because somebody comes for them, less what they carry already. */
    public static Map<Item, Integer> kept(VillageManager village, ServerLevel level) {
        Map<Item, Integer> kept = new HashMap<>();
        long now = level.getGameTime();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive()) continue;
            List<Worn> all = of(new Activity.Context(model.brain(), model, village, level, npc));
            if (all.isEmpty()) {
                WAITS.remove(model.npcId);
                continue;
            }
            Map<Item, MendingRules.Wait> waits = WAITS.computeIfAbsent(model.npcId, id -> new HashMap<>());
            waits.keySet().removeIf(material -> all.stream().noneMatch(worn -> worn.material() == material));
            for (Worn worn : all) {
                waits.merge(worn.material(), MendingRules.Wait.from(now), (wait, fresh) -> wait.at(now));
                if (givenUp(model.npcId, worn.material(), now)) continue;
                int missing = worn.pieces() - carried(npc, worn.material());
                if (missing > 0) kept.merge(worn.material(), missing, (a, b) -> Math.min(MOST_KEPT, a + b));
            }
        }
        return kept;
    }

    /** What this villager carries of {@code material} that the village made. */
    public static int carried(NpcEntity npc, Item material) {
        InventoryManager inv = npc.getInventory();
        int total = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (stack.is(material) && inv.mayUseAsMaterial(stack)) total += stack.getCount();
        }
        return total;
    }

    /**
     * {@code material} in storage that may go into mending: above what the smith and the Stock tab leave the player,
     * and what the player ordered from the smith.
     */
    public static int free(VillageManager village, ServerLevel level, Item material, NpcEntity smith) {
        int stored = stored(village, level, material);
        if (stored == 0) return 0;
        int save = ProfessionSettings.of(smith, BlacksmithSettingsSchema.SCHEMA).getInt(BlacksmithSettingsSchema.SAVE_MATERIALS);
        int free = stored;
        if (material == Items.IRON_INGOT) {
            free += stored(village, level, Items.RAW_IRON) - BlacksmithSettingsSchema.ironReserve(save);
        } else if (material == Items.DIAMOND) {
            free -= BlacksmithSettingsSchema.diamondReserve(save);
        }
        StockReserves reserves = StockReserves.get(level.getServer());
        int ordered = reserves.heldFor(village, level, Profession.BLACKSMITH).getOrDefault(material, 0);
        return Math.max(0, Math.min(Math.min(stored, free),
                reserves.free(village, level, material, Profession.BLACKSMITH)) - ordered);
    }

    private static int stored(VillageManager village, ServerLevel level, Item item) {
        int total = 0;
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) total += storage.countItem(level, item);
        }
        return total;
    }

    /** His trip to the smith came to nothing. */
    public static void failed(UUID owner, long now) {
        TRIPS.put(owner, TRIPS.getOrDefault(owner, MendingRules.Trips.NONE).failed(now));
    }

    /**
     * Mends the piece in its owner's pack or on its body with what the owner carries: all of it that does its full
     * share. False when the piece or the material is gone.
     */
    public static boolean mend(NpcEntity owner, EnchantNeeds.WorkTool tool, Item material) {
        ItemStack stack = tool.stack(owner);
        if (stack.isEmpty() || material(stack) != material) return false;
        int pieces = Math.min(pieces(stack, material), carried(owner, material));
        if (pieces <= 0) return false;
        InventoryManager inv = owner.getInventory();
        int left = pieces;
        for (int i = 0; i < InventoryManager.SIZE && left > 0; i++) {
            ItemStack slot = inv.getSlot(i);
            if (!slot.is(material) || !inv.mayUseAsMaterial(slot)) continue;
            int n = Math.min(left, slot.getCount());
            inv.reduceSlot(i, n);
            left -= n;
        }
        stack.setDamageValue(MendingRules.damageAfter(stack.getDamageValue(), stack.getMaxDamage(), pieces));
        TRIPS.remove(owner.getNpcId());
        Map<Item, MendingRules.Wait> waits = WAITS.get(owner.getNpcId());
        if (waits != null) waits.remove(material);
        return true;
    }
}
