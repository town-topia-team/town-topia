package com.alex.test.village.visitors;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the merchants owe a player who was not there to take it (docs/features/visitors/2026-12-19-merchant-auction.plan.md
 * R4): an outbid's held emeralds, an auction prize, a coin flip's winnings. Kept with the world (one store, the overworld's)
 * and handed over when the player next logs in or opens any merchant's screen. Never lost when the merchant leaves.
 */
public final class MerchantParcels extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_merchant_parcels";

    private final Map<UUID, List<ItemStack>> owed = new HashMap<>();

    public static MerchantParcels get(MinecraftServer server) {
        return com.alex.test.compat.Saved.computeIfAbsent(server.overworld().getDataStorage(), 
                new com.alex.test.compat.Saved.Factory<>(MerchantParcels::new, MerchantParcels::load, null), DATA_NAME);
    }

    /** Keeps {@code stack} for {@code player} (a copy). */
    public static void keep(MinecraftServer server, UUID player, ItemStack stack) {
        if (stack.isEmpty()) return;
        MerchantParcels p = get(server);
        p.owed.computeIfAbsent(player, k -> new ArrayList<>()).add(stack.copy());
        p.setDirty();
    }

    /**
     * Gives {@code stack} to the player now if online (inventory, else dropped at their feet), else keeps it for them.
     */
    public static void give(MinecraftServer server, UUID player, ItemStack stack) {
        if (stack.isEmpty()) return;
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online == null || !online.isAlive()) {
            keep(server, player, stack);
            return;
        }
        ItemStack copy = stack.copy();
        if (!online.getInventory().add(copy)) online.drop(copy, false);
        // a full resend: a merchant's slotless screen sends no inventory changes while open
        online.inventoryMenu.sendAllDataToRemote();
    }

    /** Emeralds as stacks of at most 64. */
    public static void giveEmeralds(MinecraftServer server, UUID player, int emeralds) {
        while (emeralds > 0) {
            int n = Math.min(64, emeralds);
            give(server, player, new ItemStack(net.minecraft.world.item.Items.EMERALD, n));
            emeralds -= n;
        }
    }

    /**
     * Hands over everything kept for {@code player}; true if there was anything. Never to a dead player (logged in on
     * the death screen): respawning throws their inventory away, so it waits for {@link #onRespawn}.
     */
    public static boolean deliver(ServerPlayer player) {
        if (!player.isAlive()) return false;
        MerchantParcels p = get(player.server);
        List<ItemStack> list = p.owed.remove(player.getUUID());
        if (list == null || list.isEmpty()) return false;
        p.setDirty();
        for (ItemStack s : list) {
            ItemStack copy = s.copy();
            if (!player.getInventory().add(copy)) player.drop(copy, false);
        }
        player.inventoryMenu.sendAllDataToRemote();      // his screen may open right after: it sends no inventory changes
        player.sendSystemMessage(com.alex.test.Tr.c("chat.dynamicvillages.merchant.parcel",
                "A merchant kept something for you. Here it is.")
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        return true;
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) deliver(player);
    }

    /** Logged in dead, or died while a parcel was on its way: handed over once they are back on their feet. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) deliver(player);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        net.minecraft.core.HolderLookup.Provider registries = com.alex.test.compat.Saved.registries();
        ListTag all = new ListTag();
        for (var e : owed.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putUUID("Player", e.getKey());
            ListTag items = new ListTag();
            for (ItemStack s : e.getValue()) items.add(s.save(new net.minecraft.nbt.CompoundTag()));
            one.put("Items", items);
            all.add(one);
        }
        tag.put("Owed", all);
        return tag;
    }

    private static MerchantParcels load(CompoundTag tag, HolderLookup.Provider registries) {
        MerchantParcels p = new MerchantParcels();
        for (Tag t : tag.getList("Owed", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            List<ItemStack> items = new ArrayList<>();
            for (Tag i : one.getList("Items", Tag.TAG_COMPOUND)) {
                ItemStack item = ItemStack.of((CompoundTag) i);
                if (!item.isEmpty()) items.add(item);
            }
            if (!items.isEmpty()) p.owed.put(one.getUUID("Player"), items);
        }
        return p;
    }
}
