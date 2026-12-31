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
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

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
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(MerchantParcels::new, MerchantParcels::load, null), DATA_NAME);
    }

    /**
     * Keeps {@code stack} for {@code player} (a copy), topping up a kept stack of the same item first, so a player
     * outbid many times while away is owed a few full stacks, not one entry per bid. Nothing kept ever expires: the
     * only way to shorten the list would be to throw away what a player is owed.
     */
    public static void keep(MinecraftServer server, UUID player, ItemStack stack) {
        if (stack.isEmpty()) return;
        MerchantParcels p = get(server);
        List<ItemStack> list = p.owed.computeIfAbsent(player, k -> new ArrayList<>());
        ItemStack rest = stack.copy();
        for (ItemStack kept : list) {
            if (rest.isEmpty()) break;
            if (!ItemStack.isSameItemSameComponents(kept, rest)) continue;
            int room = kept.getMaxStackSize() - kept.getCount();
            if (room <= 0) continue;
            int moved = Math.min(room, rest.getCount());
            kept.grow(moved);
            rest.shrink(moved);
        }
        if (!rest.isEmpty()) list.add(rest);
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

    /** Plain emeralds as stacks of at most 64. For a payment that goes back, use {@link #giveBack}. */
    public static void giveEmeralds(MinecraftServer server, UUID player, int emeralds) {
        while (emeralds > 0) {
            int n = Math.min(64, emeralds);
            give(server, player, new ItemStack(net.minecraft.world.item.Items.EMERALD, n));
            emeralds -= n;
        }
    }

    /**
     * Gives back {@code emeralds} a player paid, as the very ones they paid with ({@code paid}, copies kept when they were
     * taken): a village's own emeralds come back as that village's, which its Mayor takes, not as plain ones. Never more
     * than {@code emeralds}; any that {@code paid} does not cover (kept by an older version) come back plain.
     */
    public static void giveBack(MinecraftServer server, UUID player, int emeralds, List<ItemStack> paid) {
        int owed = emeralds;
        for (ItemStack s : paid) {
            int n = Math.min(owed, s.getCount());
            if (n <= 0) continue;
            give(server, player, s.copyWithCount(n));
            owed -= n;
        }
        giveEmeralds(server, player, owed);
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
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag all = new ListTag();
        for (var e : owed.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putUUID("Player", e.getKey());
            ListTag items = new ListTag();
            for (ItemStack s : e.getValue()) items.add(s.save(registries));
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
            for (Tag i : one.getList("Items", Tag.TAG_COMPOUND))
                ItemStack.parse(registries, i).ifPresent(items::add);
            if (!items.isEmpty()) p.owed.put(one.getUUID("Player"), items);
        }
        return p;
    }
}
