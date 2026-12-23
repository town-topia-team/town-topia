package com.alex.test.compat;

import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 1.21's {@code ItemEnchantments} (enchantment holders to levels) read from and written to 1.20.1's NBT lists:
 * {@code Enchantments} on a tool, {@code StoredEnchantments} on an enchanted book. Value equality, as the 1.21 record.
 */
public final class ItemEnchantments {

    public static final ItemEnchantments EMPTY = new ItemEnchantments(new Object2IntLinkedOpenHashMap<>());

    private final Object2IntLinkedOpenHashMap<Holder<Enchantment>> levels;

    private ItemEnchantments(Object2IntLinkedOpenHashMap<Holder<Enchantment>> levels) {
        this.levels = levels;
    }

    /** A tool's enchantments, or a book's stored ones (1.21: ENCHANTMENTS / STORED_ENCHANTMENTS). */
    public static ItemEnchantments of(ItemStack stack) {
        if (stack.isEmpty()) return EMPTY;
        Map<Enchantment, Integer> map = EnchantmentHelper.getEnchantments(stack);
        if (map.isEmpty()) return EMPTY;
        Object2IntLinkedOpenHashMap<Holder<Enchantment>> levels = new Object2IntLinkedOpenHashMap<>();
        map.forEach((enchantment, level) -> levels.put(EnchantmentKeys.holder(enchantment), (int) level));
        return new ItemEnchantments(levels);
    }

    /** Puts {@code enchantments} on the stack, replacing what it had (a book stores them). */
    public static void set(ItemStack stack, ItemEnchantments enchantments) {
        Map<Enchantment, Integer> map = new LinkedHashMap<>();
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
            map.put(entry.getKey().value(), entry.getIntValue());
        }
        // On a book vanilla 1.20.1 adds to StoredEnchantments (keeping a higher level already there) instead of
        // replacing; the mod only writes books it has just made, so that never differs here.
        EnchantmentHelper.setEnchantments(map, stack);
    }

    /** 1.21's {@code EnchantmentHelper.updateEnchantments}: edit a copy, write it back. */
    public static void update(ItemStack stack, Consumer<Mutable> edit) {
        Mutable mutable = new Mutable(of(stack));
        edit.accept(mutable);
        set(stack, mutable.toImmutable());
    }

    public Set<Object2IntMap.Entry<Holder<Enchantment>>> entrySet() {
        return levels.object2IntEntrySet();
    }

    public Set<Holder<Enchantment>> keySet() {
        return levels.keySet();
    }

    public int getLevel(Holder<Enchantment> enchantment) {
        return levels.getInt(enchantment);
    }

    public boolean isEmpty() {
        return levels.isEmpty();
    }

    public int size() {
        return levels.size();
    }

    /**
     * 1.21's {@code EnchantmentHelper.processDurabilityChange} for Unbreaking: each point of wear is skipped by
     * 1.20.1's own rule ({@code DigDurabilityEnchantment.shouldIgnoreDurabilityDrop}), as {@code ItemStack.hurt} does.
     */
    public static int afterUnbreaking(ItemStack stack, int amount, net.minecraft.util.RandomSource random) {
        int unbreaking = EnchantmentHelper.getItemEnchantmentLevel(
                net.minecraft.world.item.enchantment.Enchantments.UNBREAKING, stack);
        if (unbreaking <= 0 || amount <= 0) return amount;
        int skipped = 0;
        for (int i = 0; i < amount; i++) {
            if (net.minecraft.world.item.enchantment.DigDurabilityEnchantment.shouldIgnoreDurabilityDrop(
                    stack, unbreaking, random)) skipped++;
        }
        return amount - skipped;
    }

    /** 1.21's {@code EnchantmentHelper.isEnchantmentCompatible(Collection<Holder>, Holder)}. */
    public static boolean compatible(Collection<Holder<Enchantment>> have, Holder<Enchantment> candidate) {
        for (Holder<Enchantment> h : have) {
            if (!h.value().isCompatibleWith(candidate.value())) return false;
        }
        return true;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ItemEnchantments e && e.levels.equals(levels);
    }

    @Override
    public int hashCode() {
        return levels.hashCode();
    }

    public static final class Mutable {
        private final Object2IntLinkedOpenHashMap<Holder<Enchantment>> levels;

        public Mutable(ItemEnchantments from) {
            this.levels = new Object2IntLinkedOpenHashMap<>(from.levels);
        }

        /** A level of 0 or less removes it, as 1.21's. */
        public void set(Holder<Enchantment> enchantment, int level) {
            if (level <= 0) levels.removeInt(enchantment);
            else levels.put(enchantment, Math.min(level, 255));
        }

        public void upgrade(Holder<Enchantment> enchantment, int level) {
            if (level > 0) levels.merge(enchantment, Math.min(level, 255), Integer::max);
        }

        public int getLevel(Holder<Enchantment> enchantment) {
            return levels.getInt(enchantment);
        }

        public void removeIf(java.util.function.Predicate<Holder<Enchantment>> test) {
            levels.keySet().removeIf(test);
        }

        public Set<Holder<Enchantment>> keySet() {
            return levels.keySet();
        }

        public ItemEnchantments toImmutable() {
            return levels.isEmpty() ? EMPTY : new ItemEnchantments(new Object2IntLinkedOpenHashMap<>(levels));
        }
    }
}
