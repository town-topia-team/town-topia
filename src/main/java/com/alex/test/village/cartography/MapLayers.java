package com.alex.test.village.cartography;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.FarmerManager;
import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.alex.test.util.Legacy;

/**
 * What stands on the village map besides the ground: buildings, fields and trees as they are right now.
 * Sent while the window is open, whenever it changed.
 */
public record MapLayers(List<MapPage.Mark> buildings, List<Field> fields, int[] trees, List<Worker> farmers) {

    public static final MapLayers EMPTY = new MapLayers(List.of(), List.of(), new int[0], List.of());

    /** A farmer of the village, for the list of who can have a field of its own. */
    public record Worker(UUID id, String name) {}

    /** What a block of a field is doing. */
    public static final byte NOTHING = 0, GROWING = 1, RIPE = 2, EMPTY_SOIL = 3, DRY = 4;
    /** A field this long or wide is only outlined. */
    private static final int MOST_ACROSS = 256;

    /**
     * A field: its crop's block id ("" when nothing ever grew), its box in blocks with both ends included, a byte per
     * block of the box row by row (empty for a field too big to draw), who works there now, and the farmers who work
     * it first.
     */
    public record Field(UUID id, String crop, int minX, int minZ, int maxX, int maxZ, byte[] cells, List<String> workers,
                        List<UUID> mains) {
        public int width() { return maxX - minX + 1; }

        public byte at(int x, int z) {
            if (x < minX || z < minZ || x > maxX || z > maxZ || cells.length == 0) return NOTHING;
            return cells[(z - minZ) * width() + x - minX];
        }

        public int count(byte kind) {
            int count = 0;
            for (byte cell : cells) if (cell == kind) count++;
            return count;
        }

        /** Every block that is part of the field. */
        public int size() {
            int count = 0;
            for (byte cell : cells) if (cell != NOTHING) count++;
            return count;
        }
    }

    // =========================================================================
    // Looking (server)
    // =========================================================================

    public static MapLayers look(VillageManager village) {
        Map<UUID, String> names = new HashMap<>();
        for (VillagerModel model : village.getVillagers()) names.put(model.npcId, model.name());
        List<Field> fields = new ArrayList<>();
        Map<UUID, List<UUID>> mains = new HashMap<>();
        village.mapOrders().mainFields().forEach((farmer, soil) -> {
            UUID field = village.farmers().fieldAt(soil);
            if (field != null) mains.computeIfAbsent(field, f -> new ArrayList<>()).add(farmer);
        });
        village.farmers().lookAtFields(look -> {
            Field field = field(look, names, mains.getOrDefault(look.id(), List.of()));
            if (field != null) fields.add(field);
        });
        // Always in the same order, so an unchanged village sends nothing.
        fields.sort(java.util.Comparator.comparingInt(Field::minX).thenComparingInt(Field::minZ).thenComparing(Field::id));
        Collection<BlockPos> known = village.knownTrees();
        int[] trees = new int[known.size() * 2];
        int i = 0;
        for (BlockPos tree : known) {
            trees[i++] = tree.getX();
            trees[i++] = tree.getZ();
        }
        List<Worker> farmers = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain().profession() == Profession.FARMER) farmers.add(new Worker(model.npcId, model.name() == null ? "" : model.name()));
        }
        farmers.sort(java.util.Comparator.comparing(Worker::name).thenComparing(Worker::id));
        return new MapLayers(VillageMaps.marks(village), List.copyOf(fields), trees, List.copyOf(farmers));
    }

    /** The worn trails for the window: chunk key and 256 crossings a day (255 = that or more), packed. */
    public static byte[] packTrails(VillageMap map, int[] land) {
        return MapPack.pack(buf -> {
            List<Map.Entry<Long, int[]>> chunks = new ArrayList<>();
            map.trails().eachChunk((key, counts) -> {
                int x = VillageMap.keyX(key), z = VillageMap.keyZ(key);
                if (x >= land[0] && z >= land[1] && x <= land[2] && z <= land[3]) chunks.add(Map.entry(key, counts));
            });
            buf.writeVarInt(chunks.size());
            for (Map.Entry<Long, int[]> chunk : chunks) {
                buf.writeLong(chunk.getKey());
                for (int count : chunk.getValue()) buf.writeByte(Math.min(255, count));
            }
        });
    }

    public static Map<Long, byte[]> unpackTrails(byte[] packed) {
        FriendlyByteBuf buf = MapPack.unpack(packed);
        int count = buf.readVarInt();
        Map<Long, byte[]> chunks = new HashMap<>();
        for (int i = 0; i < count; i++) {
            long key = buf.readLong();
            byte[] counts = new byte[VillageMap.CELLS];
            buf.readBytes(counts);
            chunks.put(key, counts);
        }
        return chunks;
    }

    private static Field field(FarmerManager.FieldLook look, Map<UUID, String> names, List<UUID> mains) {
        List<Set<BlockPos>> parts = List.of(look.tilled(), look.planted());
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Set<BlockPos> part : parts) {
            for (BlockPos pos : part) {
                minX = Math.min(minX, pos.getX());
                minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX());
                maxZ = Math.max(maxZ, pos.getZ());
            }
        }
        if (minX > maxX) return null; // soil nobody tilled yet: not a field on the map
        int width = maxX - minX + 1, depth = maxZ - minZ + 1;
        byte[] cells = new byte[width <= MOST_ACROSS && depth <= MOST_ACROSS ? width * depth : 0];
        if (cells.length > 0) {
            for (BlockPos pos : look.tilled()) {
                cells[(pos.getZ() - minZ) * width + pos.getX() - minX] = look.watered().contains(pos) ? EMPTY_SOIL : DRY;
            }
            for (BlockPos pos : look.planted()) {
                cells[(pos.getZ() - minZ) * width + pos.getX() - minX] = look.mature().contains(pos) ? RIPE
                        : look.watered().contains(pos) || look.stacks().contains(pos) ? GROWING : DRY;
            }
        }
        List<String> workers = new ArrayList<>();
        for (UUID worker : look.workers()) {
            String name = names.get(worker);
            if (name != null && !name.isBlank()) workers.add(name);
        }
        Collections.sort(workers);
        return new Field(look.id(), crop(look), minX, minZ, maxX, maxZ, cells, List.copyOf(workers),
                mains.stream().sorted().toList());
    }

    /** What most of the field grows. */
    private static String crop(FarmerManager.FieldLook look) {
        Map<CropDefinition, Integer> votes = new HashMap<>();
        for (CropDefinition crop : look.grown().values()) votes.merge(crop, 1, Integer::sum);
        if (votes.isEmpty()) for (CropDefinition crop : look.meant().values()) votes.merge(crop, 1, Integer::sum);
        CropDefinition best = null;
        int most = 0;
        for (Map.Entry<CropDefinition, Integer> vote : votes.entrySet()) {
            if (vote.getValue() > most || vote.getValue() == most && best != null && vote.getKey().id().compareTo(best.id()) < 0) {
                most = vote.getValue();
                best = vote.getKey();
            }
        }
        if (best == null) return "";
        return best.representativeCropBlock().map(block -> BuiltInRegistries.BLOCK.getKey(block).toString()).orElse("");
    }

    /** What a visitor sees: the buildings' outlines without their names, the fields without who works there. */
    public MapLayers forStrangers() {
        List<MapPage.Mark> plain = new ArrayList<>();
        for (MapPage.Mark mark : buildings) plain.add(new MapPage.Mark("", "", mark.minX(), mark.minZ(), mark.maxX(), mark.maxZ()));
        List<Field> fieldsOnly = new ArrayList<>();
        for (Field field : fields) {
            fieldsOnly.add(new Field(field.id(), field.crop(), field.minX(), field.minZ(), field.maxX(), field.maxZ(), field.cells(),
                    List.of(), List.of()));
        }
        return new MapLayers(List.copyOf(plain), List.copyOf(fieldsOnly), trees, List.of());
    }

    // =========================================================================
    // Sending
    // =========================================================================

    public void write(FriendlyByteBuf buf) {
        writeMarks(buf, buildings);
        buf.writeVarInt(fields.size());
        for (Field field : fields) {
            buf.writeUUID(field.id());
            buf.writeUtf(field.crop());
            buf.writeInt(field.minX());
            buf.writeInt(field.minZ());
            buf.writeInt(field.maxX());
            buf.writeInt(field.maxZ());
            buf.writeByteArray(field.cells());
            Legacy.writeCollection(buf, field.workers(), FriendlyByteBuf::writeUtf);
            Legacy.writeCollection(buf, field.mains(), (b, id) -> b.writeUUID(id));
        }
        buf.writeVarIntArray(trees);
        Legacy.writeCollection(buf, farmers, (b, worker) -> {
            b.writeUUID(worker.id());
            b.writeUtf(worker.name());
        });
    }

    public static MapLayers read(FriendlyByteBuf buf) {
        List<MapPage.Mark> buildings = readMarks(buf);
        int count = buf.readVarInt();
        List<Field> fields = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            fields.add(new Field(buf.readUUID(), buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(),
                    buf.readByteArray(), Legacy.readList(buf, FriendlyByteBuf::readUtf), Legacy.readList(buf, b -> b.readUUID())));
        }
        return new MapLayers(buildings, List.copyOf(fields), buf.readVarIntArray(),
                Legacy.readList(buf, b -> new Worker(b.readUUID(), b.readUtf())));
    }

    public static void writeMarks(FriendlyByteBuf buf, List<MapPage.Mark> marks) {
        buf.writeVarInt(marks.size());
        for (MapPage.Mark mark : marks) {
            buf.writeUtf(mark.name());
            buf.writeUtf(mark.icon());
            buf.writeInt(mark.minX());
            buf.writeInt(mark.minZ());
            buf.writeInt(mark.maxX());
            buf.writeInt(mark.maxZ());
        }
    }

    public static List<MapPage.Mark> readMarks(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<MapPage.Mark> marks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            marks.add(new MapPage.Mark(buf.readUtf(), buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()));
        }
        return List.copyOf(marks);
    }
}
