package com.alex.test.compat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 1.21's {@code custom_data} component on 1.20.1: the keys of the stack's NBT that neither vanilla nor
 * {@link ItemData} owns. Reading copies those keys out; writing replaces them and leaves the owned ones
 * (damage, enchantments, names, and the stand-ins for other 1.21 components) alone, as 1.21 did.
 */
public final class CustomData {

    /** NBT keys vanilla 1.20.1 and Forge give meaning to on an item stack. */
    private static final Set<String> OWNED = Set.of(
            "Damage", "Unbreakable", "CanDestroy", "CanPlaceOn", "HideFlags", "Enchantments", "StoredEnchantments",
            "RepairCost", "AttributeModifiers", "display", "CustomModelData", "BlockEntityTag", "BlockStateTag",
            "EntityTag", "Potion", "CustomPotionEffects", "CustomPotionColor", "Trim", "Fireworks", "Explosion",
            "pages", "filtered_pages", "author", "title", "filtered_title", "generation", "resolved", "SkullOwner",
            "Items", "ChargedProjectiles", "Charged", "Decorations", "map", "map_scale_direction", "map_to_lock",
            "LodestonePos", "LodestoneDimension", "LodestoneTracked", "BucketVariantTag", "effects",
            "DebugProperty", "Recipes", "instrument", "ForgeCaps");

    private final CompoundTag tag;

    private CustomData(CompoundTag tag) {
        this.tag = tag;
    }

    static boolean owned(String key) {
        return OWNED.contains(key) || key.startsWith(ItemData.PREFIX);
    }

    public static CustomData of(CompoundTag tag) {
        return new CustomData(tag.copy());
    }

    /** The stack's custom data, or null when it has none (1.21: {@code stack.get(CUSTOM_DATA)}). */
    @Nullable
    public static CustomData get(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return null;
        // Shares the stack's own child tags: copyTag() copies, getUnsafe() is read-only, as in 1.21.
        CompoundTag custom = new CompoundTag();
        for (String key : root.getAllKeys()) {
            if (!owned(key)) custom.put(key, root.get(key));
        }
        return custom.isEmpty() ? null : new CustomData(custom);
    }

    public static boolean has(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return false;
        for (String key : root.getAllKeys()) {
            if (!owned(key)) return true;
        }
        return false;
    }

    /** Replaces the stack's custom data with {@code data} (1.21: {@code stack.set(CUSTOM_DATA, CustomData.of(data))}). */
    public static void set(ItemStack stack, CompoundTag data) {
        CompoundTag root = stack.getTag();
        if (root != null) {
            for (String key : Set.copyOf(root.getAllKeys())) {
                if (!owned(key)) root.remove(key);
            }
        }
        if (!data.isEmpty()) {
            CompoundTag target = stack.getOrCreateTag();
            for (String key : data.getAllKeys()) {
                if (!owned(key)) target.put(key, data.get(key).copy());
            }
        }
        if (stack.getTag() != null && stack.getTag().isEmpty()) stack.setTag(null);
    }

    /** Edits the custom data in place (1.21: {@code CustomData.update(CUSTOM_DATA, stack, edit)}). */
    public static void update(ItemStack stack, Consumer<CompoundTag> edit) {
        CustomData current = get(stack);
        CompoundTag data = current == null ? new CompoundTag() : current.tag;
        edit.accept(data);
        set(stack, data);
    }

    public static void remove(ItemStack stack) {
        set(stack, new CompoundTag());
    }

    public CompoundTag copyTag() {
        return tag.copy();
    }

    /** The data without a copy, for reading only (1.21's {@code getUnsafe}). */
    public CompoundTag getUnsafe() {
        return tag;
    }

    public boolean contains(String key) {
        return tag.contains(key);
    }

    public boolean isEmpty() {
        return tag.isEmpty();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CustomData data && data.tag.equals(tag);
    }

    @Override
    public int hashCode() {
        return tag.hashCode();
    }
}
