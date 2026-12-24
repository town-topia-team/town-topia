package com.alex.test.client;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Plain one-item stacks that layers only draw (a reader's book, a farmer's crop, the guard's shield), made on first
 * use and kept. 1.21.11: an {@code ItemStack} cannot be made before the item components are bound, which happens when a
 * world loads, so these must never be {@code static final} fields: renderers (and their layer classes) are built at
 * startup, and one such field made the client's resource load fail (it sat on the title screen).
 * Render thread only.
 */
final class DisplayStacks {
    private static final Map<Item, ItemStack> STACKS = new IdentityHashMap<>();

    private DisplayStacks() {}

    static ItemStack of(Item item) {
        return STACKS.computeIfAbsent(item, ItemStack::new);
    }
}
