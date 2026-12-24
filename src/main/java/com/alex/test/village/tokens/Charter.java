package com.alex.test.village.tokens;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import javax.annotation.Nullable;
import java.util.UUID;
import com.alex.test.util.LegacyNbt;

/**
 * A Charter (realms, plan docs/features/economy/2026-12-19-linked-villages.plan.md): a Town Hall token with a
 * realm note, sold by a Mayor to its village's owner. Hung like a Town Hall it founds a new town whose realm is
 * the note's (VillageManagerRegistry.createFromTownHall checks the note before the village exists), so the new
 * town shares the realm's stamp on emeralds, tokens and goods. The note is taken off the moment it founds, and
 * the token becomes that town's own Town Hall token. Never bound: an unbound Town Hall token is the only kind
 * that founds a new village, and a bound one would name a village ({@link VillageTokenBinding#ofVillage}).
 */
public final class Charter {

    /** Saved on the item in worlds: never rename (our NBT keys keep the old mod id). */
    private static final String KEY = "dynamicvillages:charter";
    private static final String TAG_REALM = "realm";
    private static final String TAG_DIMENSION = "dimension";
    private static final String TAG_BUYER = "buyer";

    /** What a Charter says: which realm it founds into, in which dimension, and who bought it. */
    public record Note(UUID realmId, String dimension, UUID buyer) {}

    private Charter() {}

    /** An unbound Town Hall token carrying a Charter note, readable or not. */
    public static boolean hasNote(ItemStack stack) {
        if (!VillageTokenBinding.isTownHallToken(stack) || VillageTokenBinding.isBound(stack)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(KEY);
    }

    /** The note, or null for a plain Town Hall token, a bound one, or a note that cannot be read. */
    @Nullable
    public static Note read(ItemStack stack) {
        if (!hasNote(stack)) return null;
        CompoundTag tag = stack.get(DataComponents.CUSTOM_DATA).copyTag();
        if (!LegacyNbt.contains(tag, KEY, Tag.TAG_COMPOUND)) return null;
        CompoundTag note = tag.getCompoundOrEmpty(KEY);
        if (!LegacyNbt.hasUUID(note, TAG_REALM) || !LegacyNbt.hasUUID(note, TAG_BUYER)
                || !LegacyNbt.contains(note, TAG_DIMENSION, Tag.TAG_STRING)) return null;
        String dimension = note.getStringOr(TAG_DIMENSION, "");
        if (dimension.isBlank()) return null;
        return new Note(LegacyNbt.getUUID(note, TAG_REALM), dimension, LegacyNbt.getUUID(note, TAG_BUYER));
    }

    /** A new Charter for {@code village}'s realm, bought by {@code buyer}. Server only (the shop). */
    public static ItemStack make(VillageManager village, UUID buyer) {
        ItemStack stack = new ItemStack(ModItems.TOWN_HALL.get());
        CompoundTag note = new CompoundTag();
        LegacyNbt.putUUID(note, TAG_REALM, village.realmId());
        note.putString(TAG_DIMENSION, village.getLevel().dimension().identifier().toString());
        LegacyNbt.putUUID(note, TAG_BUYER, buyer);
        CompoundTag data = new CompoundTag();
        data.put(KEY, note);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        stack.set(DataComponents.ITEM_NAME,
                Tr.c("item.dynamicvillages.charter", "Charter").withStyle(ChatFormatting.GOLD));
        return stack;
    }

    /**
     * Takes the note and the Charter name off, leaving a plain Town Hall token: done on the copy that founds,
     * just before it is bound to its new town. The original (with its note) goes back in the frame if founding fails.
     */
    public static void strip(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.contains(KEY)) {
            CompoundTag copy = data.copyTag();
            copy.remove(KEY);
            if (copy.isEmpty()) stack.remove(DataComponents.CUSTOM_DATA);
            else stack.set(DataComponents.CUSTOM_DATA, CustomData.of(copy));
        }
        stack.remove(DataComponents.ITEM_NAME);
    }
}
