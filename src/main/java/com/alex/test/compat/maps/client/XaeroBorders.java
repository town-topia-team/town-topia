package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.compat.maps.MapPayloads;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;

/** Village borders on Xaero's maps: the lookups and colours shared by the World Map and Minimap chunk highlighters. */
final class XaeroBorders {

    private XaeroBorders() {}

    static MapPayloads.Village at(ResourceKey<Level> dim, int cx, int cz) {
        if (!ClientConfig.mapVillageBorders()) return null;
        return ClientMaps.at(dim.identifier().toString(), cx, cz);
    }

    /** A region is 32 x 32 chunks. */
    static boolean regionHas(ResourceKey<Level> dim, int rx, int rz) {
        if (!ClientConfig.mapVillageBorders()) return false;
        String d = dim.identifier().toString();
        int minX = rx << 5, minZ = rz << 5, maxX = minX + 31, maxZ = minZ + 31;
        for (MapPayloads.Village v : ClientMaps.current()) {
            if (v.dimension().equals(d) && v.maxCX() >= minX && v.minCX() <= maxX && v.maxCZ() >= minZ && v.minCZ() <= maxZ) return true;
        }
        return false;
    }

    static int regionHash(ResourceKey<Level> dim, int rx, int rz) {
        if (!ClientConfig.mapVillageBorders()) return 0;
        String d = dim.identifier().toString();
        int minX = rx << 5, minZ = rz << 5, maxX = minX + 31, maxZ = minZ + 31;
        int h = 1;
        for (MapPayloads.Village v : ClientMaps.current()) {
            if (v.dimension().equals(d) && v.maxCX() >= minX && v.minCX() <= maxX && v.maxCZ() >= minZ && v.minCZ() <= maxZ) {
                h = 31 * h + Objects.hash(v.id(), v.minCX(), v.minCZ(), v.maxCX(), v.maxCZ(), v.rank());
            }
        }
        return h;
    }

    /** Xaero's colours are RGBA. */
    private static int rgba(int rgb, int alpha) {
        return ((rgb >> 16) & 255) << 24 | ((rgb >> 8) & 255) << 16 | (rgb & 255) << 8 | alpha;
    }

    /** {fill, north side, east side, south side, west side}: a side is a border where the village's land ends. */
    static int[] colors(int[] out, ResourceKey<Level> dim, int cx, int cz) {
        MapPayloads.Village v = at(dim, cx, cz);
        if (v == null) return null;
        int rgb = ClientMaps.color(v.rank());
        int fill = rgba(rgb, 40), border = rgba(rgb, 200);
        out[0] = fill;
        out[1] = cz == v.minCZ() ? border : fill;
        out[2] = cx == v.maxCX() ? border : fill;
        out[3] = cz == v.maxCZ() ? border : fill;
        out[4] = cx == v.minCX() ? border : fill;
        return out;
    }

    static Component tooltip(ResourceKey<Level> dim, int cx, int cz) {
        MapPayloads.Village v = at(dim, cx, cz);
        if (v == null) return null;
        String more = v.info().size() > 2 ? " - " + v.info().get(0) + ", " + v.info().get(2) : "";
        return Component.literal(v.name() + " (" + ClientMaps.rankName(v.rank()) + ")" + more);
    }
}
