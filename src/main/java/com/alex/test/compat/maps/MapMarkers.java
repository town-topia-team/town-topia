package com.alex.test.compat.maps;

import com.alex.test.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server map markers: any server-side mod can put icons and outlined areas on the maps of players (Diorama, Xaero's
 * Minimap and World Map, JourneyMap), with hover text. Markers are grouped by an owner key you choose ("mymod:shops");
 * setting a group replaces it, an empty list removes it. Players get the changes within 2 seconds.
 * <p>
 * Markers only show on the maps. For a player's own places (a party's waypoints, say) use {@link #waypoint}: on Xaero's
 * Minimap that one is also a waypoint on the player's screen in the world.
 *
 * <pre>
 * MapMarkers.set("mymod:spawn", List.of(MapMarkers.icon("spawn", "minecraft:overworld", pos, "minecraft:compass",
 *         "Spawn", 0xFFAA00, List.of("Where new players arrive"))));
 * </pre>
 */
public final class MapMarkers {

    private static final Map<String, List<MapPayloads.Marker>> groups = new LinkedHashMap<>();
    /** Groups only some players see (missing = everyone). */
    private static final Map<String, Set<UUID>> audience = new HashMap<>();
    private static int version;
    private static final Map<UUID, Integer> sent = new HashMap<>();

    private MapMarkers() {}

    /** An icon: item is an item id ("minecraft:bell"); colour (RGB) tints the hover title. */
    public static MapPayloads.Marker icon(String id, String dimension, BlockPos pos, String item, String title, int colour, List<String> lines) {
        return new MapPayloads.Marker(id, dimension, pos, item, title, colour, List.copyOf(lines), false, 0, 0, 0, 0, true);
    }

    /** Like {@link #icon}, and on Xaero's Minimap also a waypoint on the player's screen in the world. */
    public static MapPayloads.Marker waypoint(String id, String dimension, BlockPos pos, String item, String title, int colour, List<String> lines) {
        return icon(id, dimension, pos, item, title, colour, lines).withWaypoint(true);
    }

    /** An outlined area (blocks, inclusive) at height y; with an item, an icon in its middle too (null = outline only). */
    public static MapPayloads.Marker area(String id, String dimension, int x1, int z1, int x2, int z2, int y, String item,
                                          String title, int colour, List<String> lines) {
        BlockPos mid = new BlockPos((x1 + x2) / 2, y, (z1 + z2) / 2);
        return new MapPayloads.Marker(id, dimension, mid, item == null ? "" : item, title, colour, List.copyOf(lines), true,
                Math.min(x1, x2), Math.min(z1, z2), Math.max(x1, x2), Math.max(z1, z2), item != null);
    }

    /** Replaces this group's markers (empty = remove the group). */
    public static synchronized void set(String group, List<MapPayloads.Marker> markers) {
        if (audience.remove(group) != null) version++;
        List<MapPayloads.Marker> old = groups.get(group);
        if (markers.isEmpty()) {
            if (groups.remove(group) != null) version++;
            return;
        }
        if (old != null && old.equals(markers)) return;
        groups.put(group, List.copyOf(markers));
        version++;
    }

    /**
     * Like {@link #set}, but only these players see the group (a party's shared waypoints, say). An empty list of
     * markers or of viewers removes the group.
     */
    public static synchronized void setFor(String group, Collection<UUID> viewers, List<MapPayloads.Marker> markers) {
        Set<UUID> who = Set.copyOf(viewers);
        if (markers.isEmpty() || who.isEmpty()) {
            boolean had = groups.remove(group) != null;
            audience.remove(group);
            if (had) version++;
            return;
        }
        List<MapPayloads.Marker> old = groups.get(group);
        if (old != null && old.equals(markers) && who.equals(audience.get(group))) return;
        groups.put(group, List.copyOf(markers));
        audience.put(group, who);
        version++;
    }

    /** The markers this player sees. */
    static synchronized List<MapPayloads.Marker> forPlayer(UUID id) {
        List<MapPayloads.Marker> out = new ArrayList<>();
        for (Map.Entry<String, List<MapPayloads.Marker>> e : groups.entrySet()) {
            Set<UUID> who = audience.get(e.getKey());
            if (who == null || who.contains(id)) out.addAll(e.getValue());
        }
        return out;
    }

    /** Every 2 seconds: players who haven't got the latest markers are sent them. */
    static void tick(MinecraftServer server) {
        if (!Config.mapVillages()) return;
        int v;
        synchronized (MapMarkers.class) {
            v = version;
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (sent.getOrDefault(p.getUUID(), -1) == v) continue;
            if (MapPayloads.canReceive(p)) MapPayloads.send(p, new MapPayloads.Markers(forPlayer(p.getUUID())));
            sent.put(p.getUUID(), v);
        }
    }

    static void forget(ServerPlayer player) {
        sent.remove(player.getUUID());
    }

    static synchronized void clear() {
        groups.clear();
        audience.clear();
        sent.clear();
        version++;
    }
}
