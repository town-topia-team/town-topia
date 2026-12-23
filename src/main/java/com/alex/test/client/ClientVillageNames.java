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

    private ClientVillageNames() {}

    public static void set(List<VillageNameSync.Entry> entries) {
        Map<UUID, VillageNameSync.Entry> fresh = new HashMap<>();
        for (VillageNameSync.Entry entry : entries) fresh.put(entry.villageId(), entry);
        names = Map.copyOf(fresh);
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
    }
}
