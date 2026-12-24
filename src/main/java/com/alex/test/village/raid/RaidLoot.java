package com.alex.test.village.raid;

import com.alex.test.util.LegacyNbt;

import com.alex.test.GuideBookItem;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.tokens.VillageTokenItem;
import com.alex.test.village.visitors.MerchantPricing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a looter carries: stacks taken from one storage container, kept on the
 * raider itself (so they survive its chunk unloading) together with where
 * they came from. A looter killed gives them back to that container; one that
 * gets home puts them in the camp's war chest.
 *
 * <p>A looter never takes village tokens, the guide book, enchanted gear and
 * named items. The Raiding Thief ({@link #pocket}) takes anything, but only half
 * of a pile, and each pile only once a raid.
 */
public final class RaidLoot {

    private static final String TAG = "dynamicvillages_loot";
    private static final String TAG_SOURCE = "source";
    private static final String TAG_ITEMS = "items";
    /** The Raiding Thief's bag only: where each stack came from, in the order of the stacks. */
    private static final String TAG_SOURCES = "sources";

    private RaidLoot() {}

    /** Whether a raider of this raid may carry {@code stack} off. */
    public static boolean stealable(ItemStack stack, boolean foodOnly) {
        if (foodOnly && !VillageItemOwnership.isVillagerFood(stack)) return false;
        if (stack.isEmpty() || stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME)) return false;
        if (stack.getItem() instanceof VillageTokenItem || stack.getItem() instanceof GuideBookItem
                || stack.getItem() instanceof RaidTrophyItem
                || stack.getItem() instanceof com.alex.test.village.raid.warlord.WarlordHelmItem) return false;
        // Never a box or bag with things inside: its whole contents would be lost with it.
        net.minecraft.world.item.component.ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null && contents.nonEmptyItemCopyStream().findAny().isPresent()) return false;
        net.minecraft.world.item.component.BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) return false;
        return MerchantPricing.fullStackPrice(stack.getItem()) > 0;
    }

    /** Emeralds a stack is worth at today's base price. */
    public static double value(ItemStack stack) {
        int price = MerchantPricing.fullStackPrice(stack.getItem());
        return price * (double) stack.getCount() / Math.max(1, stack.getMaxStackSize());
    }

    /** Whether the container at {@code pos} holds anything a looter would take. */
    public static boolean hasLoot(ServerLevel level, BlockPos pos, boolean foodOnly) {
        StorageInventory inventory = StorageContainers.inventory(level, pos);
        if (inventory == null) return false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (stealable(inventory.peek(slot), foodOnly)) return true;
        }
        return false;
    }

    /**
     * Takes up to {@code maxStacks} of the most valuable stacks from the
     * container at {@code pos}, stopping once {@code valueLeft} emeralds' worth
     * is gone (but always at least one stack). Returns the value taken; 0 when
     * there was nothing to take.
     */
    public static double steal(ServerLevel level, Mob looter, BlockPos pos, int maxStacks, double valueLeft,
                               boolean foodOnly) {
        StorageInventory inventory = StorageContainers.inventory(level, pos);
        if (inventory == null) return 0;
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (stealable(inventory.peek(slot), foodOnly)) slots.add(slot);
        }
        slots.sort(Comparator.comparingDouble((Integer slot) -> value(inventory.peek(slot))).reversed());
        List<ItemStack> taken = new ArrayList<>(carried(looter, level));
        double total = 0;
        for (int slot : slots) {
            if (taken.size() >= maxStacks) break;
            if (total > 0 && total >= valueLeft) break;
            ItemStack peek = inventory.peek(slot);
            // One normal stack at most: a modded slot can hold more than an item stack may save.
            ItemStack stack = inventory.take(slot, Math.min(peek.getCount(), peek.getMaxStackSize()));
            if (stack.isEmpty()) continue;
            total += value(stack);
            taken.add(stack);
        }
        if (total <= 0) return 0;
        save(level, looter, pos, taken);
        level.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.6F, 0.9F);
        level.playSound(null, pos, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.6F, 0.9F);
        showCarrying(looter, taken.size());
        return total;
    }

    /** Names the pile in {@code slot}: the same one from both halves of a chest that share their contents. */
    private static String pile(StorageInventory inventory, BlockPos pos, int slot) {
        Object key = inventory.key();
        return (key instanceof BlockPos at ? at.toShortString() : key instanceof java.util.UUID ? key.toString()
                : pos.toShortString()) + "#" + slot;
    }

    /** Whether the container at {@code pos} holds a pile for the Raiding Thief: anything, except from the piles in {@code robbed}. */
    static boolean hasPile(ServerLevel level, BlockPos pos, boolean foodOnly, java.util.Set<String> robbed) {
        StorageInventory inventory = StorageContainers.inventory(level, pos);
        if (inventory == null) return false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (pocketable(inventory.peek(slot), foodOnly) && !robbed.contains(pile(inventory, pos, slot))) return true;
        }
        return false;
    }

    /** The Raiding Thief takes anything; in a hungry raid any food. */
    private static boolean pocketable(ItemStack stack, boolean foodOnly) {
        return !stack.isEmpty() && (!foodOnly || VillageItemOwnership.isVillagerFood(stack));
    }

    /** Emeralds' worth of what it carries. */
    static double carriedValue(Mob looter, ServerLevel level) {
        double total = 0;
        for (ItemStack stack : carried(looter, level)) total += value(stack);
        return total;
    }

    /**
     * The Raiding Thief puts half of the most valuable pile of the container at {@code pos} in its bag, on top of what is
     * in it already; what a looter would leave alone (tokens, named and enchanted things, filled boxes) goes last: never from a pile in {@code robbed}, and no more than {@code left} emeralds' worth (but always one
     * item). False when there was nothing (more) to take.
     */
    static boolean pocket(ServerLevel level, Mob thief, BlockPos pos, boolean foodOnly, double left, java.util.Set<String> robbed) {
        StorageInventory inventory = StorageContainers.inventory(level, pos);
        if (inventory == null) return false;
        int best = -1;
        double bestValue = -1;
        boolean bestPlain = false;
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.peek(slot);
            if (!pocketable(stack, foodOnly) || robbed.contains(pile(inventory, pos, slot))) continue;
            double value = value(stack);
            boolean plain = stealable(stack, false);
            if (best < 0 || (plain == bestPlain ? value > bestValue : plain)) {
                bestPlain = plain;
                bestValue = value;
                best = slot;
            }
        }
        if (best < 0) return false;
        ItemStack peek = inventory.peek(best);
        // One normal stack at most: a modded slot can hold more than an item stack may save.
        int share = ThiefMath.share(peek.getCount(), bestValue / peek.getCount(), left);
        ItemStack taken = inventory.take(best, Math.min(share, peek.getMaxStackSize()));
        if (taken.isEmpty()) return false;
        robbed.add(pile(inventory, pos, best));
        CompoundTag data = thief.getPersistentData();
        CompoundTag tag = LegacyNbt.contains(data, TAG, Tag.TAG_COMPOUND) ? data.getCompoundOrEmpty(TAG) : new CompoundTag();
        ListTag items = LegacyNbt.list(tag, TAG_ITEMS, Tag.TAG_COMPOUND);
        long[] sources = java.util.Arrays.copyOf(tag.getLongArray(TAG_SOURCES).orElse(new long[0]), items.size() + 1);
        sources[items.size()] = pos.asLong();
        items.add(LegacyNbt.saveItem(taken, level.registryAccess()));
        tag.put(TAG_ITEMS, items);
        tag.putLongArray(TAG_SOURCES, sources);
        tag.putLong(TAG_SOURCE, pos.asLong());
        data.put(TAG, tag);
        return true;
    }

    /** How many stacks a looter carries. */
    static int stacks(Mob looter) {
        CompoundTag data = looter.getPersistentData();
        return LegacyNbt.contains(data, TAG, Tag.TAG_COMPOUND)
                ? LegacyNbt.list(data.getCompoundOrEmpty(TAG), TAG_ITEMS, Tag.TAG_COMPOUND).size() : 0;
    }

    /** The stacks a looter carries (copies). */
    public static List<ItemStack> carried(Mob looter, ServerLevel level) {
        List<ItemStack> stacks = new ArrayList<>();
        CompoundTag data = looter.getPersistentData();
        if (!LegacyNbt.contains(data, TAG, Tag.TAG_COMPOUND)) return stacks;
        ListTag items = LegacyNbt.list(data.getCompoundOrEmpty(TAG), TAG_ITEMS, Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = LegacyNbt.parseItemOptional(level.registryAccess(), items.getCompoundOrEmpty(i));
            if (!stack.isEmpty()) stacks.add(stack);
        }
        return stacks;
    }

    public static boolean isCarrying(Mob looter) {
        CompoundTag data = looter.getPersistentData();
        return LegacyNbt.contains(data, TAG, Tag.TAG_COMPOUND) && !LegacyNbt.list(data.getCompoundOrEmpty(TAG), TAG_ITEMS, Tag.TAG_COMPOUND).isEmpty();
    }

    /** "64 iron ingots and 2 more": what a looter carries, for a chat line. */
    public static Component describeText(List<ItemStack> stacks) {
        if (stacks.isEmpty()) return com.alex.test.Tr.c("chat.dynamicvillages.raid.loot.nothing", "nothing");
        ItemStack first = stacks.get(0);
        int more = stacks.size() - 1;
        if (more == 0) {
            return com.alex.test.Tr.c("chat.dynamicvillages.raid.loot.one", "%1$s %2$s", first.getCount(), first.getHoverName());
        }
        return com.alex.test.Tr.c("chat.dynamicvillages.raid.loot.more", "%1$s %2$s and %3$s more",
                first.getCount(), first.getHoverName(), more);
    }

    /**
     * A looter was beaten: what it carried goes back into the container it
     * came from; whatever no longer fits drops where the looter fell.
     * Returns the stacks given back.
     */
    public static int giveBack(ServerLevel level, Mob looter) {
        CompoundTag tag = looter.getPersistentData().getCompoundOrEmpty(TAG);
        if (LegacyNbt.contains(tag, TAG_SOURCES, Tag.TAG_LONG_ARRAY)) return emptyBagBack(level, looter, tag);
        List<ItemStack> stacks = carried(looter, level);
        if (stacks.isEmpty()) return 0;
        BlockPos source = BlockPos.of(tag.getLongOr(TAG_SOURCE, 0L));
        StorageInventory inventory = level.hasChunk(source.getX() >> 4, source.getZ() >> 4)
                ? StorageContainers.inventory(level, source) : null;
        for (ItemStack stack : stacks) {
            ItemStack left = inventory != null ? inventory.insert(stack, false) : stack;
            if (!left.isEmpty()) looter.spawnAtLocation((net.minecraft.server.level.ServerLevel) looter.level(), left, 0.5F);
        }
        if (inventory != null) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, source.getX() + 0.5, source.getY() + 1.1,
                    source.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
        }
        clear(looter);
        return stacks.size();
    }

    /** {@link #giveBack} for the Raiding Thief's bag: each stack into the container it came from. */
    private static int emptyBagBack(ServerLevel level, Mob thief, CompoundTag tag) {
        ListTag items = LegacyNbt.list(tag, TAG_ITEMS, Tag.TAG_COMPOUND);
        long[] sources = tag.getLongArray(TAG_SOURCES).orElse(new long[0]);
        java.util.Set<BlockPos> filled = new java.util.LinkedHashSet<>();
        int back = 0;
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = LegacyNbt.parseItemOptional(level.registryAccess(), items.getCompoundOrEmpty(i));
            if (stack.isEmpty()) continue;
            back++;
            BlockPos source = i < sources.length ? BlockPos.of(sources[i]) : null;
            StorageInventory inventory = source != null && level.hasChunk(source.getX() >> 4, source.getZ() >> 4)
                    ? StorageContainers.inventory(level, source) : null;
            ItemStack left = inventory != null ? inventory.insert(stack, false) : stack;
            if (!left.isEmpty()) thief.spawnAtLocation((net.minecraft.server.level.ServerLevel) thief.level(), left, 0.5F);
            if (inventory != null) filled.add(source);
        }
        for (BlockPos source : filled) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, source.getX() + 0.5, source.getY() + 1.1,
                    source.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
        }
        clear(thief);
        return back;
    }

    /**
     * A looter got home: its stacks go into the war chest at {@code chest}
     * (or onto the ground there when the chest is gone or full). Returns the
     * stacks carried off.
     */
    public static int stash(ServerLevel level, Mob looter, BlockPos chest) {
        List<ItemStack> stacks = carried(looter, level);
        if (stacks.isEmpty()) return 0;
        StorageInventory inventory = chest != null ? StorageContainers.inventory(level, chest) : null;
        for (ItemStack stack : stacks) {
            ItemStack left = inventory != null ? inventory.insert(stack, false) : stack;
            if (!left.isEmpty()) looter.spawnAtLocation((net.minecraft.server.level.ServerLevel) looter.level(), left, 0.5F);
        }
        clear(looter);
        return stacks.size();
    }

    /** Gold sparkles over a looter's head, so players can tell who to chase. */
    public static void sparkle(ServerLevel level, Mob looter) {
        level.sendParticles(ParticleTypes.WAX_ON, looter.getX(), looter.getY() + looter.getBbHeight() + 0.4,
                looter.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
    }

    private static void save(ServerLevel level, Mob looter, BlockPos source, List<ItemStack> stacks) {
        ListTag items = new ListTag();
        for (ItemStack stack : stacks) items.add(LegacyNbt.saveItem(stack, level.registryAccess()));
        CompoundTag tag = new CompoundTag();
        tag.putLong(TAG_SOURCE, source.asLong());
        tag.put(TAG_ITEMS, items);
        looter.getPersistentData().put(TAG, tag);
    }

    private static void clear(Mob looter) {
        looter.getPersistentData().remove(TAG);
        looter.setCustomName(null);
        looter.setCustomNameVisible(false);
    }

    private static void showCarrying(Mob looter, int stacks) {
        looter.setCustomName(Component.literal("Looter (" + stacks + (stacks == 1 ? " stack)" : " stacks)")));
        looter.setCustomNameVisible(true);
    }
}
