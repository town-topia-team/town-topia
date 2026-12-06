package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.compat.maps.MapPayloads;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * The villages and markers the server sent for this player's map, passed on to every installed map mod.
 * Each map mod's own classes are only touched once {@link ModList} says that mod is installed.
 */
public final class ClientMaps {

    private static volatile List<MapPayloads.Village> villages = List.of();
    private static volatile List<MapPayloads.Marker> markers = List.of();
    private static final List<Pinned> pins = new ArrayList<>();
    /** waypoints that follow a villager until the server takes them down: key -> how to remove it from every map */
    private static int ticks;

    private record Pinned(long until, Runnable remove) {}

    private ClientMaps() {}

    public static boolean diorama() {
        return ModList.get().isLoaded("diorama") && ClientConfig.mapDiorama();
    }

    /** The Diorama Claims add-on's claim map. */
    public static boolean dioramaClaims() {
        return ModList.get().isLoaded("dioaddons_claims") && diorama();
    }

    public static boolean xaeroMinimap() {
        return ModList.get().isLoaded("xaerominimap") && ClientConfig.mapXaero();
    }

    public static boolean xaeroWorldMap() {
        return ModList.get().isLoaded("xaeroworldmap") && ClientConfig.mapXaero();
    }

    public static boolean journeyMap() {
        return ModList.get().isLoaded("journeymap") && ClientConfig.mapJourneyMap();
    }

    /** The villages this player's map shows. */
    public static List<MapPayloads.Village> current() {
        return villages;
    }

    /** The server's own markers (plots, places in a hub ...), when the player wants them. */
    public static List<MapPayloads.Marker> markers() {
        return ClientConfig.mapServerMarkers() ? markers : List.of();
    }

    /** The village whose land covers this chunk, or null. */
    public static MapPayloads.Village at(String dimension, int cx, int cz) {
        for (MapPayloads.Village v : villages) if (v.dimension().equals(dimension) && v.contains(cx, cz)) return v;
        return null;
    }

    public static void villages(List<MapPayloads.Village> list) {
        villages = List.copyOf(list);
        refresh();
    }

    /** Parts of the list being received; null between lists. Client thread only. */
    private static List<MapPayloads.Village> incoming;

    /** One part of the village list: {@code first} starts it over, {@code last} swaps it in for the map. */
    public static void villagesPart(List<MapPayloads.Village> part, boolean first, boolean last) {
        if (first || incoming == null) incoming = new java.util.ArrayList<>();
        incoming.addAll(part);
        if (!last) return;
        List<MapPayloads.Village> list = incoming;
        incoming = null;
        villages(list);
    }

    public static void markers(List<MapPayloads.Marker> list) {
        markers = List.copyOf(list);
        refresh();
    }

    static void refresh() {
        if (Minecraft.getInstance().level == null) return;
        List<MapPayloads.Village> list = villages;
        run("Diorama", () -> { if (diorama()) DioramaMaps.sync(list); });
        run("Xaero's Minimap", () -> { if (xaeroMinimap()) XaeroMaps.sync(list); });
        run("JourneyMap", () -> { if (journeyMap()) JourneyMapMaps.sync(list); });
    }

    public static void pin(MapPayloads.Pin p) {
        boolean raid = p.kind() == MapPayloads.PIN_RAID;
        if (raid ? !ClientConfig.mapRaidPins() : !ClientConfig.mapLocatePins()) return;
        long until = System.currentTimeMillis() + ClientConfig.mapPinSeconds() * 1000L;
        int color = raid ? 0xFF5555 : 0x55FF55;
        run("Diorama", () -> { if (diorama()) keep(until, DioramaMaps.pin(p)); });
        run("Xaero's Minimap", () -> { if (xaeroMinimap()) keep(until, XaeroMaps.pin(p, raid)); });
        run("JourneyMap", () -> { if (journeyMap()) keep(until, JourneyMapMaps.pin(p, color)); });
    }

    private static void keep(long until, Runnable remove) {
        if (remove != null) pins.add(new Pinned(until, remove));
    }

    private static void expirePins() {
        long now = System.currentTimeMillis();
        for (Iterator<Pinned> it = pins.iterator(); it.hasNext(); ) {
            Pinned p = it.next();
            if (p.until() > now) continue;
            it.remove();
            run("pin", p.remove());
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (++ticks % 40 == 0) refresh();
        if (ticks % 20 == 0) expirePins();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        villages = List.of();
        incoming = null;
        markers = List.of();
        for (Pinned p : pins) run("pin", p.remove());
        pins.clear();
        run("Diorama", () -> { if (ModList.get().isLoaded("diorama")) DioramaMaps.clear(); });
        run("Xaero's Minimap", () -> { if (ModList.get().isLoaded("xaerominimap")) XaeroMaps.clear(); });
        run("JourneyMap", () -> { if (ModList.get().isLoaded("journeymap")) JourneyMapMaps.clear(); });
    }

    /** Rank colours (RGB): green owner, aqua officer, blue friend, yellow visitor, red hostile. */
    public static int color(byte rank) {
        return switch (rank) {
            case 0 -> 0x55FF55;
            case 1 -> 0x55FFFF;
            case 2 -> 0x5599FF;
            case 4 -> 0xFF5555;
            default -> 0xFFDD55;
        };
    }

    public static String rankName(byte rank) {
        return switch (rank) {
            case 0 -> Tr.s("map.dynamicvillages.rank.owner", "Owner");
            case 1 -> Tr.s("map.dynamicvillages.rank.officer", "Officer");
            case 2 -> Tr.s("map.dynamicvillages.rank.friend", "Friend");
            case 4 -> Tr.s("map.dynamicvillages.rank.hostile", "Hostile");
            default -> Tr.s("map.dynamicvillages.rank.visitor", "Visitor");
        };
    }

    /** map mods that failed once: logged once each, then quiet */
    private static final Set<String> warned = new HashSet<>();

    /** A map mod changing its code never takes the game down: logged once per map mod, and the game carries on. */
    private static void run(String what, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError error) throw error;
            if (warned.add(what)) DynamicVillages.LOGGER.warn("[Maps] {} support failed (further errors hidden)", what, t);
        }
    }
}
