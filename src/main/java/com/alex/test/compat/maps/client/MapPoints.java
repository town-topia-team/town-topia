package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.compat.maps.MapPayloads;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The waypoints every map mod shows, worked out once from the village list. */
final class MapPoints {

    /** One waypoint. Its id is fixed per village or building, so each map mod can update it in place. */
    record Point(UUID id, String name, String initials, int x, int y, int z, String dimension, int color, byte rank) {}

    /** Top halves of our ids ("ttvillwp" for villages, "ttvillbp" for buildings), so the player's own waypoints are never touched. */
    static final long VILLAGE_ID = 0x747476696C6C7770L, BUILDING_ID = 0x747476696C6C6270L;

    private MapPoints() {}

    static Map<UUID, Point> villages(List<MapPayloads.Village> villages) {
        Map<UUID, Point> out = new LinkedHashMap<>();
        for (MapPayloads.Village v : villages) {
            UUID id = new UUID(VILLAGE_ID, v.id().getMostSignificantBits() ^ v.id().getLeastSignificantBits());
            out.put(id, new Point(id, v.name(), "V", v.bell().getX(), v.bell().getY() + 1, v.bell().getZ(), v.dimension(),
                    ClientMaps.color(v.rank()), v.rank()));
        }
        return out;
    }

    static Map<UUID, Point> buildings(List<MapPayloads.Village> villages) {
        Map<UUID, Point> out = new LinkedHashMap<>();
        if (!ClientConfig.mapBuildingIcons()) return out;
        for (MapPayloads.Village v : villages) {
            for (MapPayloads.Building b : v.buildings()) {
                UUID id = new UUID(BUILDING_ID, v.id().getMostSignificantBits() ^ v.id().getLeastSignificantBits() ^ b.pos().asLong() * 31);
                String initials = b.name().length() >= 2 ? b.name().substring(0, 2) : b.name();
                out.put(id, new Point(id, b.name() + " (" + v.name() + ")", initials, b.pos().getX(), b.pos().getY(), b.pos().getZ(),
                        v.dimension(), 0xFFFFFF, (byte) -1));
            }
        }
        return out;
    }
}
