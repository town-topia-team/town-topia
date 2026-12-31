package com.alex.test.village.villagers.builder.blueprint;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes a {@link Blueprint} as a Sponge schematic (v3), the one form this mod sends and stores
 * orders in, whatever format they came from. WorldEdit can load the result too.
 *
 * <p>One or two bytes per cell. Until 12-28 it was a vanilla structure file, a small tag per
 * cell: a big blueprint then unpacked to more than {@link BlueprintLimits#MAX_NBT_BYTES} and could not
 * be read back. Those older files still read ({@link BlueprintReader} looks at the content).
 *
 * <p>This format lists every cell, so VOID ("leave the world block") is written as structure
 * void, which the reader turns back into VOID. Unknown block ids are already VOID, so they do
 * not survive a save.
 */
public final class BlueprintWriter {
    private BlueprintWriter() {
    }

    private static final String VOID_STATE = "minecraft:structure_void";

    public static CompoundTag toNbt(Blueprint blueprint) {
        List<String> states = new ArrayList<>();
        for (BlockState state : blueprint.palette()) {
            states.add(text(state));
        }
        int[] cells = new int[blueprint.volume()];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = blueprint.paletteIndex(i);
        }
        // By cell, so the same blueprint always gives the same file (it is stored by its hash).
        Map<Integer, CompoundTag> blockEntities = new TreeMap<>();
        for (int i : blueprint.blockEntityIndexes()) {
            CompoundTag nbt = blueprint.blockEntityAt(blueprint.xOf(i), blueprint.yOf(i), blueprint.zOf(i));
            if (nbt != null) {
                blockEntities.put(i, nbt);
            }
        }
        CompoundTag root = pack(blueprint.sizeX(), blueprint.sizeY(), blueprint.sizeZ(), states, cells, blockEntities,
                BlueprintFixer.currentVersion());
        CompoundTag info = new CompoundTag();
        blueprint.kind().write(info);
        // The server works out the foundation again from this file: without the row it would be a smaller one than shown.
        if (blueprint.floorRow() >= 0) info.putInt(BlueprintReader.FLOOR_KEY, blueprint.floorRow());
        if (!info.isEmpty()) {
            root.put(BlueprintReader.COPY_TAG, info);
        }
        return root;
    }

    /** {@link #toNbt} gzipped, as it is on disk. */
    public static byte[] toBytes(Blueprint blueprint) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(toNbt(blueprint), out);
        return out.toByteArray();
    }

    /**
     * An order's file as one of the player's own copies: with this mod's mark ({@link BlueprintReader#COPY_TAG}), so the
     * air in it is read as it is meant. The very same bytes when it has the mark already.
     */
    public static byte[] asCopy(byte[] file) throws BlueprintException, IOException {
        CompoundTag root = BlueprintReader.readNbt(file);
        if (root.contains(BlueprintReader.COPY_TAG, Tag.TAG_COMPOUND)) return file;
        root.put(BlueprintReader.COPY_TAG, new CompoundTag());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, out);
        return out.toByteArray();
    }

    /**
     * The file itself.
     *
     * @param states        the palette as text, e.g. {@code minecraft:oak_stairs[facing=north]}
     * @param cells         a palette index per cell, or {@link Blueprint#VOID}
     * @param blockEntities block entity data by cell
     */
    static CompoundTag pack(int sizeX, int sizeY, int sizeZ, List<String> states, int[] cells,
                            Map<Integer, CompoundTag> blockEntities, int dataVersion) {
        // The palette is a map by text here, so two entries that read the same share one number.
        CompoundTag palette = new CompoundTag();
        Map<String, Integer> numbers = new HashMap<>();
        int[] number = new int[states.size()];
        for (int i = 0; i < number.length; i++) {
            number[i] = numberOf(states.get(i), numbers, palette);
        }
        int[] data = new int[cells.length];
        for (int i = 0; i < cells.length; i++) {
            data[i] = cells[i] == Blueprint.VOID ? numberOf(VOID_STATE, numbers, palette) : number[cells[i]];
        }

        ListTag entities = new ListTag();
        blockEntities.forEach((cell, nbt) -> {
            CompoundTag saved = nbt.copy();
            String id = saved.getString("id");
            saved.remove("id");
            CompoundTag entry = new CompoundTag();
            entry.putIntArray("Pos", new int[]{cell % sizeX, cell / (sizeX * sizeZ), cell / sizeX % sizeZ});
            // The reader drops data without an id; the block it lies in says what it is for just as well.
            entry.putString("Id", id.isEmpty() ? BlockStateStrings.parse(states.get(cells[cell])).name() : id);
            entry.put("Data", saved);
            entities.add(entry);
        });

        CompoundTag blocks = new CompoundTag();
        blocks.put("Palette", palette);
        blocks.putByteArray("Data", VarInts.encode(data));
        blocks.put("BlockEntities", entities);
        CompoundTag schematic = new CompoundTag();
        schematic.putInt("Version", 3);
        schematic.putInt("DataVersion", dataVersion);
        schematic.putShort("Width", (short) sizeX);
        schematic.putShort("Height", (short) sizeY);
        schematic.putShort("Length", (short) sizeZ);
        schematic.put("Blocks", blocks);
        CompoundTag root = new CompoundTag();
        root.put("Schematic", schematic);
        return root;
    }

    private static int numberOf(String state, Map<String, Integer> numbers, CompoundTag palette) {
        Integer known = numbers.get(state);
        if (known != null) {
            return known;
        }
        int next = numbers.size();
        numbers.put(state, next);
        palette.putInt(state, next);
        return next;
    }

    /** {@code minecraft:oak_stairs[facing=north,half=bottom]}. */
    private static String text(BlockState state) {
        CompoundTag properties = NbtUtils.writeBlockState(state).getCompound("Properties");
        Map<String, String> values = new TreeMap<>();
        for (String key : properties.getAllKeys()) {
            values.put(key, properties.getString(key));
        }
        return BlockStateStrings.format(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), values);
    }
}
