package com.alex.test.client;

import com.alex.test.village.names.VillageNameSync;
import net.minecraft.network.chat.Component;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * This game's copy of every village's name, as the server last sent it ({@link VillageNameSync}). For the
 * Mayor's title and rename panel, and for other mods' screens that name a village.
 */
public final class ClientVillageNames {

    private static Map<UUID, VillageNameSync.Entry> names = Map.of();
    /** The list being received, part by part; becomes {@link #names} with the last part. */
    private static Map<UUID, VillageNameSync.Entry> incoming = new HashMap<>();

    private ClientVillageNames() {}

    /** One part of the list from the server ({@link VillageNameSync.Names}). */
    public static void receive(List<VillageNameSync.Entry> entries, boolean first, boolean last) {
        if (first) incoming = new HashMap<>();
        for (VillageNameSync.Entry entry : entries) incoming.put(entry.villageId(), entry);
        if (last) {
            names = Map.copyOf(incoming);
            incoming = new HashMap<>();
        }
    }

    public static void set(List<VillageNameSync.Entry> entries) {
        receive(entries, true, true);
    }

    /** The village's entry, or null when the server has not said (yet). */
    @Nullable
    public static VillageNameSync.Entry get(@Nullable UUID villageId) {
        return villageId == null ? null : names.get(villageId);
    }

    /** The village's name as a title, or null when not known. */
    @Nullable
    public static Component title(@Nullable UUID villageId) {
        VillageNameSync.Entry entry = get(villageId);
        return entry == null ? null : entry.title();
    }

    /** When a player first claimed or founded the village (real-life ms since 1970); 0 for not yet or unknown. */
    public static long foundedAt(@Nullable UUID villageId) {
        VillageNameSync.Entry entry = get(villageId);
        return entry == null ? 0L : entry.foundedAt();
    }

    /** Whether the founding date is a calendar day an operator set (false when not known). */
    public static boolean foundedDateOnly(@Nullable UUID villageId) {
        VillageNameSync.Entry entry = get(villageId);
        return entry != null && entry.foundedDateOnly();
    }

    /** The name the owner gave the village, "" for none or not known. */
    public static String customName(@Nullable UUID villageId) {
        VillageNameSync.Entry entry = get(villageId);
        return entry == null ? "" : entry.name();
    }

    /** Whether the village has a name of its own (false when not known). */
    public static boolean hasCustomName(@Nullable UUID villageId) {
        VillageNameSync.Entry entry = get(villageId);
        return entry != null && entry.custom();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        names = Map.of();
        incoming = new HashMap<>();
    }
}
