package com.alex.test.village.cartography;

import java.util.Arrays;
import java.util.List;

/**
 * One old map of a village: the land {minX, minZ, maxX, maxZ} in chunks, a byte per block of it row by row
 * (0 = blank), and the buildings that stood.
 */
public record MapPage(long day, int[] land, byte[] ink, List<Mark> marks) {

    /** A building on the map: its name, the item shown for it, and its room's outline in blocks, both ends included. */
    public record Mark(String name, String icon, int minX, int minZ, int maxX, int maxZ) {}

    public int width() { return (land[2] - land[0] + 1) * 16; }
    public int depth() { return (land[3] - land[1] + 1) * 16; }

    /** One chunk's 256 bytes, or null where it was blank that day. */
    @javax.annotation.Nullable
    public byte[] chunk(int chunkX, int chunkZ) {
        if (chunkX < land[0] || chunkZ < land[1] || chunkX > land[2] || chunkZ > land[3]) return null;
        byte[] part = new byte[256];
        boolean blank = true;
        int from = (chunkZ - land[1]) * 16 * width() + (chunkX - land[0]) * 16;
        for (int row = 0; row < 16; row++) {
            System.arraycopy(ink, from + row * width(), part, row * 16, 16);
            for (int x = 0; blank && x < 16; x++) blank = part[row * 16 + x] == 0;
        }
        return blank ? null : part;
    }

    /** The land of the map as it is drawn now. */
    static byte[] inkOf(VillageMap map, int[] land) {
        int width = (land[2] - land[0] + 1) * 16;
        byte[] ink = new byte[width * (land[3] - land[1] + 1) * 16];
        for (VillageMap.Placed placed : map.drawnSince(0, land)) {
            int left = (placed.x() - land[0]) * 16, top = (placed.z() - land[1]) * 16;
            for (int row = 0; row < 16; row++) {
                System.arraycopy(placed.sheet().ink(), row * 16, ink, (top + row) * width + left, 16);
            }
        }
        return ink;
    }

    public byte[] pack() {
        return MapPack.pack(buf -> {
            buf.writeVarLong(day);
            for (int edge : land) buf.writeInt(edge);
            buf.writeByteArray(ink);
            MapLayers.writeMarks(buf, marks);
        });
    }

    public static MapPage unpack(byte[] packed) {
        var buf = MapPack.unpack(packed);
        return new MapPage(buf.readVarLong(), new int[] {buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()},
                buf.readByteArray(), MapLayers.readMarks(buf));
    }

    /** The same map without the buildings' names, for who may not use the village. */
    public MapPage forStrangers() {
        return new MapPage(day, land, ink, marks.stream()
                .map(mark -> new Mark("", "", mark.minX(), mark.minZ(), mark.maxX(), mark.maxZ())).toList());
    }

    /** The same for two days on which nothing changed. */
    long sum() {
        long sum = 31L * Arrays.hashCode(land) + marks.hashCode();
        for (byte b : ink) sum = sum * 1_099_511_628_211L + b;
        return sum;
    }
}
