package com.alex.test.village.villagers.enchanter;

import com.alex.test.Config;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Who gets the trance's Darkness ({@code EnchanterActivity.darkenNearby}). The server's
 * {@code enchanterDarkness} setting turns it off for everyone; each player can also turn it off for
 * themselves (their own {@code darknessFromEnchanter} client setting, which their game sends on joining
 * and when it changes: {@code EnchanterDarknessPayload}). Creative and spectator players never get it.
 */
public final class EnchanterDarkness {

    /** Players whose own setting is off. Not saved: their game tells the server again on every join. */
    private static final Set<UUID> OPTED_OUT = new HashSet<>();

    private EnchanterDarkness() {}

    /** Whether a writing enchanter's trance may darken this player's screen. */
    public static boolean darkens(ServerPlayer player) {
        return Config.enchanterDarkness() && !player.isCreative() && !player.isSpectator()
                && !OPTED_OUT.contains(player.getUUID());
    }

    /** The player's own setting, as their game sent it. */
    public static void setWanted(ServerPlayer player, boolean on) {
        if (on) OPTED_OUT.remove(player.getUUID());
        else OPTED_OUT.add(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        OPTED_OUT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        OPTED_OUT.clear();
    }
}
