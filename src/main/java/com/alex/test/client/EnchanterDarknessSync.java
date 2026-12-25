package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.network.EnchanterDarknessPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tells the server this player's own {@link ClientConfig#enchanterDarkness} setting: when they join,
 * and again whenever the client config changes (Mods > TownTopia > Config, or the file edited by hand).
 */
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class EnchanterDarknessSync {

    private EnchanterDarknessSync() {}

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        send();
    }

    @SubscribeEvent
    public static void onConfigChanged(ModConfigEvent.Reloading event) {
        if (event.getConfig().getType() != ModConfig.Type.CLIENT) return;
        // A hand edit is reloaded off the game thread.
        Minecraft.getInstance().execute(EnchanterDarknessSync::send);
    }

    private static void send() {
        var connection = Minecraft.getInstance().getConnection();
        // Not on a server without TownTopia.
        if (connection == null || !connection.hasChannel(EnchanterDarknessPayload.TYPE)) return;
        PacketDistributor.sendToServer(new EnchanterDarknessPayload(ClientConfig.enchanterDarkness()));
    }
}
