package com.alex.test.compat;

import com.mojang.datafixers.util.Pair;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * Stand-ins for the 1.21 item components the mod sets per stack, kept in the stack's NBT under {@link #PREFIX}
 * keys. {@code mixin.ItemStackDataMixin} makes the game honour them: food values, stack size, the glint and the
 * default name. Lore and unbreakable use vanilla 1.20.1's own NBT.
 */
public final class ItemData {

    /** Every key this class writes starts with this; {@link CustomData} leaves them alone. */
    public static final String PREFIX = "towntopia:";
    private static final String FOOD = PREFIX + "food";
    private static final String MAX_STACK = PREFIX + "max_stack_size";
    private static final String GLINT = PREFIX + "glint";
    private static final String ITEM_NAME = PREFIX + "item_name";

    private ItemData() {}

    // --- food (1.21 DataComponents.FOOD) ---

    /** The stack's own food values, or null when it uses its item's. */
    @Nullable
    public static FoodProperties foodOverride(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(FOOD, Tag.TAG_COMPOUND)) return null;
        CompoundTag tag = root.getCompound(FOOD);
        if (tag.getBoolean("none")) return null;
        FoodProperties.Builder builder = new FoodProperties.Builder()
                .nutrition(tag.getInt("nutrition"))
                .saturationMod(tag.getFloat("saturation"));
        if (tag.getBoolean("meat")) builder.meat();
        if (tag.getBoolean("always")) builder.alwaysEat();
        if (tag.getBoolean("fast")) builder.fast();
        ListTag effects = tag.getList("effects", Tag.TAG_COMPOUND);
        for (int i = 0; i < effects.size(); i++) {
            CompoundTag e = effects.getCompound(i);
            MobEffectInstance effect = MobEffectInstance.load(e.getCompound("effect"));
            if (effect != null) builder.effect(() -> new MobEffectInstance(effect), e.getFloat("probability"));
        }
        return builder.build();
    }

    /** The food values the stack has: its own, else its item's (1.21: {@code stack.get(FOOD)}). */
    @Nullable
    public static FoodProperties food(ItemStack stack) {
        FoodProperties own = foodOverride(stack);
        if (own != null) return own;
        if (foodRemoved(stack)) return null;
        // raw food data: this is the per-stack food lookup itself.
        return stack.getItem().getFoodProperties();
    }

    private static boolean foodRemoved(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root != null && root.getCompound(FOOD).getBoolean("none");
    }

    /** Gives the stack its own food values; null puts back its item's (1.21: {@code stack.set(FOOD, food)}). */
    public static void setFood(ItemStack stack, @Nullable FoodProperties food) {
        // raw food data: compares against the item's own values to keep untouched stacks plain.
        FoodProperties vanilla = stack.getItem().getFoodProperties();
        if (food == null || sameFood(food, vanilla)) {
            removeKey(stack, FOOD);
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("nutrition", food.getNutrition());
        tag.putFloat("saturation", food.getSaturationModifier());
        if (food.isMeat()) tag.putBoolean("meat", true);
        if (food.canAlwaysEat()) tag.putBoolean("always", true);
        if (food.isFastFood()) tag.putBoolean("fast", true);
        ListTag effects = new ListTag();
        for (Pair<MobEffectInstance, Float> pair : food.getEffects()) {
            CompoundTag e = new CompoundTag();
            e.put("effect", pair.getFirst().save(new CompoundTag()));
            e.putFloat("probability", pair.getSecond());
            effects.add(e);
        }
        if (!effects.isEmpty()) tag.put("effects", effects);
        stack.getOrCreateTag().put(FOOD, tag);
    }

    /** 1.21's FoodProperties is a record and compares by value; 1.20.1's is a plain class. */
    public static boolean sameFood(@Nullable FoodProperties a, @Nullable FoodProperties b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.getNutrition() != b.getNutrition() || a.getSaturationModifier() != b.getSaturationModifier()
                || a.isMeat() != b.isMeat() || a.canAlwaysEat() != b.canAlwaysEat()
                || a.isFastFood() != b.isFastFood() || a.getEffects().size() != b.getEffects().size()) {
            return false;
        }
        for (int i = 0; i < a.getEffects().size(); i++) {
            Pair<MobEffectInstance, Float> x = a.getEffects().get(i);
            Pair<MobEffectInstance, Float> y = b.getEffects().get(i);
            if (!Objects.equals(x.getSecond(), y.getSecond()) || !x.getFirst().equals(y.getFirst())) return false;
        }
        return true;
    }

    // --- max stack size (1.21 DataComponents.MAX_STACK_SIZE) ---

    public static OptionalInt maxStackOverride(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(MAX_STACK, Tag.TAG_INT)) return OptionalInt.empty();
        return OptionalInt.of(Math.max(1, Math.min(99, root.getInt(MAX_STACK))));
    }

    /** Null puts back the item's own stack size. */
    public static void setMaxStackSize(ItemStack stack, @Nullable Integer size) {
        if (size == null || size == stack.getItem().getMaxStackSize()) {
            removeKey(stack, MAX_STACK);
        } else {
            stack.getOrCreateTag().putInt(MAX_STACK, size);
        }
    }

    // --- glint (1.21 DataComponents.ENCHANTMENT_GLINT_OVERRIDE) ---

    @Nullable
    public static Boolean glint(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(GLINT, Tag.TAG_BYTE)) return null;
        return root.getBoolean(GLINT);
    }

    public static boolean hasGlint(ItemStack stack) {
        return glint(stack) != null;
    }

    /** Null removes the override. */
    public static void setGlint(ItemStack stack, @Nullable Boolean glint) {
        if (glint == null) {
            removeKey(stack, GLINT);
        } else {
            stack.getOrCreateTag().putBoolean(GLINT, glint);
        }
    }

    // --- default name (1.21 DataComponents.ITEM_NAME: not italic, below a player's own name) ---

    @Nullable
    public static Component itemName(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(ITEM_NAME, Tag.TAG_STRING)) return null;
        try {
            return Component.Serializer.fromJson(root.getString(ITEM_NAME));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void setItemName(ItemStack stack, @Nullable Component name) {
        if (name == null) {
            removeKey(stack, ITEM_NAME);
        } else {
            stack.getOrCreateTag().putString(ITEM_NAME, Component.Serializer.toJson(name));
        }
    }

    /** 1.21's {@code stack.get(CUSTOM_NAME)}: only a name a player (or the mod) set, never the default. */
    @Nullable
    public static Component customName(ItemStack stack) {
        return stack.hasCustomHoverName() ? stack.getHoverName() : null;
    }

    // --- lore and unbreakable: vanilla 1.20.1 NBT ---

    public static List<Component> lore(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        CompoundTag display = stack.getTagElement("display");
        if (display == null || !display.contains("Lore", Tag.TAG_LIST)) return lines;
        ListTag lore = display.getList("Lore", Tag.TAG_STRING);
        for (int i = 0; i < lore.size(); i++) {
            try {
                Component line = Component.Serializer.fromJson(lore.getString(i));
                if (line != null) lines.add(line);
            } catch (RuntimeException ignored) {
                // A line another mod wrote badly: skipped, as vanilla's tooltip does.
            }
        }
        return lines;
    }

    public static void setLore(ItemStack stack, List<Component> lines) {
        ListTag lore = new ListTag();
        for (Component line : lines) lore.add(StringTag.valueOf(Component.Serializer.toJson(line)));
        stack.getOrCreateTagElement("display").put("Lore", lore);
    }

    public static void setUnbreakable(ItemStack stack) {
        stack.getOrCreateTag().putBoolean("Unbreakable", true);
    }

    /** 1.21's {@code transmuteCopy}: another item, keeping the stack's data (a bucket keeps its village binding). */
    public static ItemStack transmuteCopy(ItemStack stack, net.minecraft.world.level.ItemLike item, int count) {
        ItemStack out = new ItemStack(item, count);
        if (stack.getTag() != null) out.setTag(stack.getTag().copy());
        return out;
    }

    // --- whole-stack checks (1.21: the stack's component patch) ---

    /** No data of its own at all (1.21: {@code getComponentsPatch().isEmpty()}). */
    public static boolean plain(ItemStack stack) {
        CompoundTag root = stack.getTag();
        return root == null || root.isEmpty();
    }

    /** Nothing but custom data and a default name: the village's binding and the green name it gives. */
    public static boolean onlyCustomDataAndName(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null) return true;
        for (String key : root.getAllKeys()) {
            if (key.equals(ITEM_NAME)) continue;
            if (CustomData.owned(key)) return false;
        }
        return true;
    }

    private static void removeKey(ItemStack stack, String key) {
        CompoundTag root = stack.getTag();
        if (root == null) return;
        root.remove(key);
        if (root.isEmpty()) stack.setTag(null);
    }
}
