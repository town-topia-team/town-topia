package com.alex.test.village.tokens;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import com.alex.test.compat.CustomData;

import javax.annotation.Nullable;
import java.util.UUID;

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
        CustomData data = com.alex.test.compat.CustomData.get(stack);
        return data != null && data.getUnsafe().contains(KEY);
    }

    /** The note, or null for a plain Town Hall token, a bound one, or a note that cannot be read. */
    @Nullable
    public static Note read(ItemStack stack) {
        if (!hasNote(stack)) return null;
        CompoundTag tag = com.alex.test.compat.CustomData.get(stack).getUnsafe();
        if (!tag.contains(KEY, Tag.TAG_COMPOUND)) return null;
        CompoundTag note = tag.getCompound(KEY);
        if (!note.hasUUID(TAG_REALM) || !note.hasUUID(TAG_BUYER)
                || !note.contains(TAG_DIMENSION, Tag.TAG_STRING)) return null;
        String dimension = note.getString(TAG_DIMENSION);
        if (dimension.isBlank()) return null;
        return new Note(note.getUUID(TAG_REALM), dimension, note.getUUID(TAG_BUYER));
    }

    /** A new Charter for {@code village}'s realm, bought by {@code buyer}. Server only (the shop). */
    public static ItemStack make(VillageManager village, UUID buyer) {
        ItemStack stack = new ItemStack(ModItems.TOWN_HALL.get());
        CompoundTag note = new CompoundTag();
        note.putUUID(TAG_REALM, village.realmId());
        note.putString(TAG_DIMENSION, village.getLevel().dimension().location().toString());
        note.putUUID(TAG_BUYER, buyer);
        CompoundTag data = new CompoundTag();
        data.put(KEY, note);
        com.alex.test.compat.CustomData.set(stack, data);
        com.alex.test.compat.ItemData.setItemName(stack, Tr.c("item.dynamicvillages.charter", "Charter").withStyle(ChatFormatting.GOLD));
        return stack;
    }

    /**
     * Takes the note and the Charter name off, leaving a plain Town Hall token: done on the copy that founds,
     * just before it is bound to its new town. The original (with its note) goes back in the frame if founding fails.
     */
    public static void strip(ItemStack stack) {
        CustomData data = com.alex.test.compat.CustomData.get(stack);
        if (data != null && data.getUnsafe().contains(KEY)) {
            CompoundTag copy = data.copyTag();
            copy.remove(KEY);
            if (copy.isEmpty()) com.alex.test.compat.CustomData.remove(stack);
            else com.alex.test.compat.CustomData.set(stack, copy);
        }
        com.alex.test.compat.ItemData.setItemName(stack, null);
    }
}
