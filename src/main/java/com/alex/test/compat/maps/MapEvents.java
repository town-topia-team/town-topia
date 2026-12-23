package com.alex.test.compat.maps;

import com.alex.test.DynamicVillages;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Keeps players' maps in step with the villages: visits every second, villages, pins and markers every 2 seconds. */
public final class MapEvents {

    private static int ticks;
    /** when each part last logged a failure */
    private static final Map<String, Long> lastFailure = new HashMap<>();

    private MapEvents() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        ticks++;
        if (ticks % 20 == 0) {
            safe("map visits", server, MapSync::trackVisits);
            safe("raid pins", server, MapPins::raids);
        }
        if (ticks % 40 == 0) {
            safe("map villages", server, MapSync::tick);
            safe("map markers", server, MapMarkers::tick);
        }
    }

    /** One part failing (a bug, or a village in a strange state) never stops the others; logged once a minute at most. */
    private static void safe(String what, MinecraftServer server, Consumer<MinecraftServer> part) {
        try {
            part.accept(server);
        } catch (RuntimeException e) {
            long now = System.currentTimeMillis();
            Long last = lastFailure.get(what);
            if (last != null && now - last < 60_000) return;
            lastFailure.put(what, now);
            DynamicVillages.LOGGER.warn("[Maps] {} failed (shown once a minute at most)", what, e);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) forget(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) forget(p);
    }

    private static void forget(ServerPlayer player) {
        MapSync.forget(player);
        MapMarkers.forget(player);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        MapSync.clear();
        MapPins.clear();
        MapMarkers.clear();
        ticks = 0;
    }
}
