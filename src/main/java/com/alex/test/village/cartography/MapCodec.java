package com.alex.test.village.cartography;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A village's map and its old maps as bytes, for their files. Minecraft-free. */
public final class MapCodec {

    private static final int MAP_MARK = 0x54544D41; // "TTMA"
    private static final int PAGE_MARK = 0x54544D50; // "TTMP"
    private static final int FORMAT = 1;
    /** More chunks than any village has: a broken file is refused instead of filling the memory. */
    private static final int MOST_CHUNKS = 1 << 16;
    private static final int MOST_MARKS = 1 << 12;

    private MapCodec() {}

    public static byte[] write(VillageMap map) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024 + map.drawn.size() * 280);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAP_MARK);
            out.writeInt(FORMAT);
            writeSheets(out, map.drawn);
            writeSheets(out, map.noted);
            out.writeInt(map.stopsNoted);
            out.writeLong(map.firstFullDay);
            out.writeLong(map.pageDay);
            out.writeLong(map.pageSum);
            out.writeLong(map.trails.day);
            out.writeBoolean(map.trails.settled);
            out.writeInt(map.trails.chunks.size());
            for (Map.Entry<Long, Trails.Chunk> entry : map.trails.chunks.entrySet()) {
                out.writeLong(entry.getKey());
                for (short count : entry.getValue().usual) out.writeShort(count);
                for (short count : entry.getValue().today) out.writeShort(count);
            }
            out.writeInt(map.mapmakers.size());
            for (Map.Entry<UUID, VillageMap.Mapmaker> entry : map.mapmakers.entrySet()) {
                out.writeLong(entry.getKey().getMostSignificantBits());
                out.writeLong(entry.getKey().getLeastSignificantBits());
                out.writeUTF(entry.getValue().name());
                out.writeInt(entry.getValue().level());
            }
        } catch (IOException e) {
            throw new IllegalStateException("writing to memory failed", e);
        }
        return bytes.toByteArray();
    }

    public static VillageMap read(DataInputStream in) throws IOException {
        if (in.readInt() != MAP_MARK) throw new IOException("not a village map");
        int format = in.readInt();
        if (format != FORMAT) throw new IOException("a map from another version of the mod (" + format + ")");
        VillageMap map = new VillageMap();
        readSheets(in, map, map.drawn);
        readSheets(in, map, map.noted);
        map.stopsNoted = in.readInt();
        map.firstFullDay = in.readLong();
        map.pageDay = in.readLong();
        map.pageSum = in.readLong();
        map.trails.day = in.readLong();
        map.trails.settled = in.readBoolean();
        int trails = count(in, MOST_CHUNKS);
        for (int i = 0; i < trails; i++) {
            long key = in.readLong();
            Trails.Chunk chunk = new Trails.Chunk();
            for (int c = 0; c < VillageMap.CELLS; c++) chunk.usual[c] = in.readShort();
            for (int c = 0; c < VillageMap.CELLS; c++) chunk.today[c] = in.readShort();
            map.trails.chunks.put(key, chunk);
        }
        int makers = count(in, MOST_MARKS);
        for (int i = 0; i < makers; i++) {
            map.mapmakers.put(new UUID(in.readLong(), in.readLong()), new VillageMap.Mapmaker(in.readUTF(), in.readInt()));
        }
        map.loaded();
        return map;
    }

    private static void writeSheets(DataOutputStream out, Map<Long, VillageMap.Sheet> sheets) throws IOException {
        out.writeInt(sheets.size());
        for (Map.Entry<Long, VillageMap.Sheet> entry : sheets.entrySet()) {
            out.writeLong(entry.getKey());
            out.writeLong(entry.getValue().day());
            out.write(entry.getValue().ink());
        }
    }

    private static void readSheets(DataInputStream in, VillageMap map, Map<Long, VillageMap.Sheet> into) throws IOException {
        int count = count(in, MOST_CHUNKS);
        for (int i = 0; i < count; i++) {
            long key = in.readLong();
            long day = in.readLong();
            byte[] ink = new byte[VillageMap.CELLS];
            in.readFully(ink);
            map.put(into, key, ink, day);
        }
    }

    public static byte[] write(MapPage page) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256 + page.ink().length);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(PAGE_MARK);
            out.writeInt(FORMAT);
            out.writeLong(page.day());
            for (int edge : page.land()) out.writeInt(edge);
            out.write(page.ink());
            out.writeInt(page.marks().size());
            for (MapPage.Mark mark : page.marks()) {
                out.writeUTF(mark.name());
                out.writeUTF(mark.icon());
                out.writeInt(mark.minX());
                out.writeInt(mark.minZ());
                out.writeInt(mark.maxX());
                out.writeInt(mark.maxZ());
            }
        } catch (IOException e) {
            throw new IllegalStateException("writing to memory failed", e);
        }
        return bytes.toByteArray();
    }

    public static MapPage readPage(DataInputStream in) throws IOException {
        if (in.readInt() != PAGE_MARK) throw new IOException("not an old village map");
        int format = in.readInt();
        if (format != FORMAT) throw new IOException("a map from another version of the mod (" + format + ")");
        long day = in.readLong();
        int[] land = {in.readInt(), in.readInt(), in.readInt(), in.readInt()};
        long width = land[2] - (long) land[0] + 1, depth = land[3] - (long) land[1] + 1;
        if (width < 1 || depth < 1 || width * depth > MOST_CHUNKS) throw new IOException("land of " + width + " by " + depth);
        byte[] ink = new byte[(int) (width * depth) * VillageMap.CELLS];
        in.readFully(ink);
        int count = count(in, MOST_MARKS);
        List<MapPage.Mark> marks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            marks.add(new MapPage.Mark(in.readUTF(), in.readUTF(), in.readInt(), in.readInt(), in.readInt(), in.readInt()));
        }
        return new MapPage(day, land, ink, List.copyOf(marks));
    }

    private static int count(DataInputStream in, int most) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > most) throw new IOException("a count of " + count);
        return count;
    }
}
