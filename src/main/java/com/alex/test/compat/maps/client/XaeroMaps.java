package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.compat.maps.MapPayloads;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.common.minimap.waypoints.WaypointVisibilityType;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointPurpose;
import xaero.hud.minimap.waypoint.set.WaypointSet;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Xaero's Minimap (and the World Map, which shows the minimap's waypoints): village waypoints, building pins, server
 * markers and temporary pins. They are temporary Xaero waypoints, never written to the player's waypoint files, and
 * added again each session. Villages, buildings and markers only show on the World Map, not on screen in the world;
 * raid and locate pins, named village waypoints (when turned on) and markers that ask for it show on screen too.
 * Not a public Xaero API: checked against Xaero's Minimap 26.6.0.
 */
final class XaeroMaps {

    private static WaypointSet set;
    private static final Map<UUID, Waypoint> ours = new HashMap<>();
    private static final Map<UUID, Shown> shown = new HashMap<>();

    private XaeroMaps() {}

    static void sync(List<MapPayloads.Village> villages) {
        var session = BuiltInHudModules.MINIMAP.getCurrentSession();
        if (session == null) return;
        var world = session.getWorldManager().getCurrentWorld();
        if (world == null) return;
        WaypointSet now = world.getCurrentWaypointSet();
        if (now == null) return;
        if (now != set) {
            forget();
            set = now;
        }
        String dim = world.getDimId() == null ? null : world.getDimId().location().toString();
        Map<UUID, Shown> want = new LinkedHashMap<>();
        if (dim != null) {
            // on screen only when the player asked for named village waypoints
            boolean villagesOnScreen = ClientConfig.mapNamedWaypoints();
            if (ClientConfig.mapVillageIcons() || villagesOnScreen) {
                for (MapPoints.Point p : MapPoints.villages(villages).values()) if (p.dimension().equals(dim)) want.put(p.id(), new Shown(p, villagesOnScreen));
            }
            for (MapPoints.Point p : MapPoints.buildings(villages).values()) if (p.dimension().equals(dim)) want.put(p.id(), new Shown(p, false));
            // server markers with an icon and no area (places in a hub ...): a waypoint each, on screen only when asked for
            for (MapPayloads.Marker m : ClientMaps.markers()) {
                if (m.area() || !m.showIcon() || !m.dimension().equals(dim)) continue;
                UUID id = UUID.nameUUIDFromBytes(("ttmarker:" + m.id()).getBytes(StandardCharsets.UTF_8));
                String initials = m.title().length() >= 2 ? m.title().substring(0, 2) : m.title();
                want.put(id, new Shown(new MapPoints.Point(id, m.title(), initials, m.pos().getX(), m.pos().getY() + 1, m.pos().getZ(),
                        m.dimension(), m.color(), (byte) -1), m.waypoint()));
            }
        }

        for (var it = ours.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Shown s = want.get(e.getKey());
            // gone, changed, or dropped by Xaero when it saved (temporary waypoints are not kept): taken out, added again below
            if (s == null || !s.equals(shown.get(e.getKey())) || !contains(set, e.getValue())) {
                set.remove(e.getValue());
                shown.remove(e.getKey());
                it.remove();
            }
        }
        for (Shown s : want.values()) {
            MapPoints.Point p = s.point();
            if (ours.containsKey(p.id())) continue;
            Waypoint w = new Waypoint(p.x(), p.y(), p.z(), p.name(), p.initials(), color(p.rank()), WaypointPurpose.NORMAL, true, true);
            if (!s.onScreen()) mapOnly(w);
            set.add(w);
            ours.put(p.id(), w);
            shown.put(p.id(), s);
        }
    }

    /** A waypoint we add, and whether it also shows on the player's screen in the world. */
    private record Shown(MapPoints.Point point, boolean onScreen) {}

    /** False once this Xaero's Minimap turned out to have no world-map-only waypoints. */
    private static boolean mapOnlyWorks = true;

    /**
     * Only on Xaero's World Map: not in the world on screen, not on the minimap. An older Xaero's Minimap without it
     * shows the waypoint everywhere, as before.
     */
    private static void mapOnly(Waypoint w) {
        if (!mapOnlyWorks) return;
        try {
            w.setVisibility(WaypointVisibilityType.WORLD_MAP_LOCAL);
        } catch (LinkageError e) {
            mapOnlyWorks = false;
        }
    }

    private static boolean contains(WaypointSet s, Waypoint w) {
        for (Waypoint x : s.getWaypoints()) if (x == w) return true;
        return false;
    }

    /** Rank colours; buildings and markers (no rank) are white. */
    private static WaypointColor color(byte rank) {
        return switch (rank) {
            case 0 -> WaypointColor.GREEN;
            case 1 -> WaypointColor.AQUA;
            case 2 -> WaypointColor.BLUE;
            case 3 -> WaypointColor.YELLOW;
            case 4 -> WaypointColor.RED;
            default -> WaypointColor.WHITE;
        };
    }

    static Runnable pin(MapPayloads.Pin p, boolean alarm) {
        var session = BuiltInHudModules.MINIMAP.getCurrentSession();
        if (session == null) return null;
        var world = session.getWorldManager().getCurrentWorld();
        if (world == null || world.getDimId() == null || !world.getDimId().location().toString().equals(p.dimension())) return null;
        WaypointSet s = world.getCurrentWaypointSet();
        if (s == null) return null;
        Waypoint w = new Waypoint(p.pos().getX(), p.pos().getY() + 1, p.pos().getZ(), p.name(), alarm ? "!" : "?",
                alarm ? WaypointColor.RED : WaypointColor.GREEN, WaypointPurpose.NORMAL, true, true);
        s.add(w);
        return () -> s.remove(w);
    }

    private static void forget() {
        if (set != null) for (Waypoint w : ours.values()) set.remove(w);
        ours.clear();
        shown.clear();
        set = null;
    }

    static void clear() {
        try {
            forget();
        } catch (RuntimeException e) {
            ours.clear();
            shown.clear();
            set = null;
        }
    }
}
