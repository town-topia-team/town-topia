package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.Tr;
import com.alex.test.village.WalkFeel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a schematic file into a {@link Blueprint}: vanilla structure files
 * (also Create's), WorldEdit/Sponge schematics v1 to v3, and Litematica files.
 * The file's content decides the format, not its extension, because people
 * rename files and WorldEdit uses {@code .schematic} for two different formats.
 *
 * <p>Every failure is a {@link BlueprintException} with a sentence the player
 * can read. Slow on the first old file (vanilla's DataFixer warms up), so call
 * it off the render and server threads.
 */
public final class BlueprintReader {
    private BlueprintReader() {
    }

    /** Block entity keys that hold contents or loot; a blueprint copies the block, never what is inside. */
    private static final String[] CONTENT_KEYS = {"Items", "LootTable", "LootTableSeed", "RecordItem", "Book", "item"};
    /** A beehive's bees and a furnace's stored experience: handed out again by every build (full review round 2). */
    private static final String[] MORE_CONTENT_KEYS = {"bees", "RecipesUsed"};
    /**
     * What ties a Sophisticated Storage block to the original (its contents' id, the storage it shares, its controller's
     * place): with the same id a village takes the copy and the original for one chest.
     */
    private static final Set<String> LINK_KEYS = Set.of("uuid", "linkedStorageEndpoint", "controllerPos", "isLinkedToController");
    /** Details that say something lies in the block, or somebody in the bed: the copy has neither. */
    private static final List<BooleanProperty> USED = List.of(BlockStateProperties.OCCUPIED, BlockStateProperties.HAS_BOOK,
            BlockStateProperties.HAS_RECORD,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_0_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_1_OCCUPIED,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_2_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_3_OCCUPIED,
            BlockStateProperties.CHISELED_BOOKSHELF_SLOT_4_OCCUPIED, BlockStateProperties.CHISELED_BOOKSHELF_SLOT_5_OCCUPIED);
    /** The same for what a block has filled up with: a composter's bone meal, a hive's honey. */
    private static final List<IntegerProperty> FILLED = List.of(BlockStateProperties.LEVEL_COMPOSTER, BlockStateProperties.LEVEL_HONEY);

    /** This mod's own tag in a copied building's file; other tools ignore it. */
    public static final String COPY_TAG = "dynamicvillages";
    /** In {@link #COPY_TAG}: the row of the floor under the copied building's door. */
    public static final String FLOOR_KEY = "floor";

    // =========================================================================
    // Entry points
    // =========================================================================

    /**
     * Reads a whole file as it was on disk (gzip or plain NBT).
     *
     * @param nameHint the file name; becomes the blueprint's name without its extension
     */
    public static Blueprint read(byte[] bytes, String nameHint) throws BlueprintException {
        return read(readNbt(bytes), nameHint);
    }

    /**
     * A file a player or a theme brings. WorldEdit, Litematica and structure blocks save a whole box, air too: with
     * {@code keepGround} the air in the open is left out ({@link OpenAir}), so it neither digs nor counts as size; else the
     * whole box is dug out. Either way {@link Blueprint#surroundings} says how much that is. In a file without any air
     * (Create's) the rooms are air all the same ({@link #emptyRooms}). Copies of this mod ({@link #COPY_TAG}) are read as ever.
     */
    public static Blueprint read(byte[] bytes, String nameHint, boolean keepGround) throws BlueprintException {
        return read(readNbt(bytes), nameHint, keepGround);
    }

    /** Reads an already unpacked file, e.g. one this mod saved itself. No file size check. */
    public static Blueprint read(CompoundTag root, String nameHint) throws BlueprintException {
        return read(root, nameHint, null);
    }

    /** {@code keepGround}: null for the files this mod writes; they are in the same format, and their air is meant. */
    private static Blueprint read(CompoundTag root, String nameHint, @Nullable Boolean keepGround) throws BlueprintException {
        Raw raw;
        try {
            raw = parse(root);
        } catch (BlueprintException e) {
            throw e;
        } catch (RuntimeException e) {
            // A hand-made or cut-off file can break any getter in surprising ways.
            throw new BlueprintException(BlueprintException.damaged(), e);
        }
        // A copy holds only what belongs to the building, and what air it has is meant.
        Blueprint blueprint = assemble(raw, cleanName(nameHint), floorRow(root, raw.sizeY),
                root.contains(COPY_TAG, Tag.TAG_COMPOUND) ? null : keepGround);
        return blueprint.withKind(BlueprintKind.read(root.getCompound(COPY_TAG), blueprint));
    }

    /** The floor row a copy of this mod wrote ({@link #FLOOR_KEY}); -1 when the file has none that fits. */
    private static int floorRow(CompoundTag root, int sizeY) {
        CompoundTag info = root.getCompound(COPY_TAG);
        if (!info.contains(FLOOR_KEY, Tag.TAG_INT)) return -1;
        int row = info.getInt(FLOOR_KEY);
        return row >= 0 && row < sizeY ? row : -1;
    }

    /** Unpacks the NBT with the size caps from {@link BlueprintLimits}. */
    public static CompoundTag readNbt(byte[] bytes) throws BlueprintException {
        BlueprintLimits.checkFileSize(bytes.length);
        if (bytes.length < 3) {
            throw new BlueprintException(Tr.c("screen.dynamicvillages.blueprint.empty_file", "This file is empty."));
        }
        NbtAccounter accounter = NbtAccounter.create(BlueprintLimits.MAX_NBT_BYTES);
        boolean gzip = (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
        try {
            if (gzip) {
                return NbtIo.readCompressed(new ByteArrayInputStream(bytes), accounter);
            }
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes)), accounter);
        } catch (IOException e) {
            throw new BlueprintException(Tr.c("screen.dynamicvillages.blueprint.not_a_blueprint", "This file is not a blueprint Minecraft can read, or it is damaged."), e);
        } catch (RuntimeException e) {
            // NbtAccounterException: the file unpacks to more than MAX_NBT_BYTES or nests too deep.
            throw new BlueprintException(Tr.c("screen.dynamicvillages.blueprint.too_much_data", "This file holds too much data to read safely."), e);
        }
    }

    /** Removes contents and loot from block entity data, in place. Also used when copying buildings. */
    public static void stripContents(CompoundTag blockEntity) {
        for (String key : CONTENT_KEYS) {
            blockEntity.remove(key);
        }
        if (WalkFeel.buildStripMore) {
            for (String key : MORE_CONTENT_KEYS) {
                blockEntity.remove(key);
            }
            stripStacks(blockEntity);
        }
    }

    /**
     * Takes out every item and fluid, however deep and under whatever name another mod keeps them (a chest's contents,
     * its upgrades), and {@link #LINK_KEYS}. The rest stays: wood, colours, name, settings.
     */
    private static void stripStacks(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            for (String key : List.copyOf(compound.getAllKeys())) {
                Tag inside = compound.get(key);
                if (LINK_KEYS.contains(key) || isStack(inside)) compound.remove(key);
                else stripStacks(inside);
            }
        } else if (tag instanceof ListTag list) {
            list.removeIf(BlueprintReader::isStack);
            list.forEach(BlueprintReader::stripStacks);
        }
    }

    /** Saved like an item or a fluid: an id with a count, or the id of an item alone (some mods leave a count of 1 out). */
    private static boolean isStack(Tag tag) {
        if (!(tag instanceof CompoundTag stack) || !stack.contains("id", Tag.TAG_STRING)) return false;
        if (stack.contains("count", Tag.TAG_ANY_NUMERIC) || stack.contains("Count", Tag.TAG_ANY_NUMERIC)
                || stack.contains("amount", Tag.TAG_ANY_NUMERIC)) return true;
        ResourceLocation id = ResourceLocation.tryParse(stack.getString("id"));
        return id != null && BuiltInRegistries.ITEM.containsKey(id);
    }

    /** The block as it is when new: bed free, lectern, jukebox and carved shelf empty, composter and hive not filled. */
    private static BlockState unused(BlockState state) {
        if (!WalkFeel.buildStripMore) return state;
        for (BooleanProperty used : USED) {
            if (state.hasProperty(used)) state = state.setValue(used, false);
        }
        for (IntegerProperty filled : FILLED) {
            if (state.hasProperty(filled)) state = state.setValue(filled, 0);
        }
        return state;
    }

    // =========================================================================
    // Format sniffing
    // =========================================================================

    private static Raw parse(CompoundTag root) throws BlueprintException {
        if (root.contains("Regions", Tag.TAG_COMPOUND)) {
            return LitematicaFormat.read(root);
        }
        if (root.contains("Schematic", Tag.TAG_COMPOUND)) {
            return SpongeSchemFormat.read(root.getCompound("Schematic"));
        }
        if (root.contains("Palette", Tag.TAG_COMPOUND) && root.contains("BlockData", Tag.TAG_BYTE_ARRAY)) {
            return SpongeSchemFormat.read(root);
        }
        if (root.contains("Blocks", Tag.TAG_BYTE_ARRAY)
                && (root.contains("Materials", Tag.TAG_STRING) || root.contains("Data", Tag.TAG_BYTE_ARRAY))) {
            // MCEdit / old WorldEdit: numeric block ids from before the 1.13 flattening.
            throw new BlueprintException(BlueprintException.tooOld());
        }
        if (root.contains("size", Tag.TAG_LIST) && root.contains("blocks", Tag.TAG_LIST)) {
            return VanillaStructureFormat.read(root);
        }
        throw new BlueprintException(Tr.c("screen.dynamicvillages.blueprint.not_ours", "This file is not a blueprint this mod can read."));
    }

    // =========================================================================
    // Shared last steps
    // =========================================================================

    /**
     * What a format hands back before ids are updated and looked up: the box,
     * palette entries as {@code {Name, Properties}} tags, a raw palette index
     * per cell ({@link Blueprint#VOID} where the file has nothing), and block
     * entity data by cell index with {@code id} set and no position keys.
     */
    static final class Raw {
        final Blueprint.SourceFormat format;
        final int sizeX, sizeY, sizeZ;
        final int[] cells;
        List<CompoundTag> palette;
        Map<Integer, CompoundTag> blockEntities = new HashMap<>();
        int dataVersion;

        Raw(Blueprint.SourceFormat format, int sizeX, int sizeY, int sizeZ, List<CompoundTag> palette, int dataVersion) {
            this.format = format;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.palette = palette;
            this.dataVersion = dataVersion;
            this.cells = new int[sizeX * sizeY * sizeZ];
            Arrays.fill(cells, Blueprint.VOID);
        }

        int index(int x, int y, int z) {
            return (y * sizeZ + z) * sizeX + x;
        }

        boolean contains(int x, int y, int z) {
            return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ;
        }
    }

    /** Says that the file is damaged; formats use it for impossible values. */
    static BlueprintException damaged() {
        return new BlueprintException(BlueprintException.damaged());
    }

    private static Blueprint assemble(Raw raw, String name, int floorRow, @Nullable Boolean keepGround) throws BlueprintException {
        BlueprintLimits.checkSize(raw.sizeX, raw.sizeY, raw.sizeZ);
        BlueprintLimits.checkPalette(raw.palette.size());

        // Contents go before the fixer (less to update) and again after (in case a fix moved them).
        raw.blockEntities.entrySet().removeIf(e -> raw.cells[e.getKey()] == Blueprint.VOID);
        raw.blockEntities.values().forEach(BlueprintReader::stripContents);
        BlueprintFixer.fix(raw);
        raw.blockEntities.values().forEach(BlueprintReader::stripContents);

        BlueprintPalette.Resolved resolved = BlueprintPalette.resolve(raw.palette);
        int rawSize = raw.palette.size();
        int[] remap = new int[rawSize];
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> seen = new HashMap<>();
        for (int i = 0; i < rawSize; i++) {
            BlockState state = resolved.states()[i];
            if (state == null) {
                remap[i] = Blueprint.VOID;
                continue;
            }
            state = AsNew.of(unused(state));
            Integer at = seen.get(state);
            if (at == null) {
                at = palette.size();
                palette.add(state);
                seen.put(state, at);
            }
            remap[i] = at;
        }

        int[] usedBy = new int[rawSize];
        int[] cells = new int[raw.cells.length];
        int nonVoid = 0;
        for (int i = 0; i < cells.length; i++) {
            int p = raw.cells[i];
            if (p == Blueprint.VOID) {
                cells[i] = Blueprint.VOID;
                continue;
            }
            usedBy[p]++;
            cells[i] = remap[p];
            if (cells[i] != Blueprint.VOID) {
                nonVoid++;
            }
        }
        // Before the tidying: water beside a room is another thing than water beside ground.
        if (keepGround != null && raw.format == Blueprint.SourceFormat.STRUCTURE) {
            nonVoid += emptyRooms(raw, resolved.states(), palette, cells, BlueprintLimits.MAX_NON_VOID - nonVoid);
        }
        AsNew.tidy(raw.sizeX, raw.sizeY, raw.sizeZ, palette, cells);
        Blueprint.Surroundings surroundings = null;
        if (keepGround != null) {
            BitSet open = openAir(raw.sizeX, raw.sizeY, raw.sizeZ, palette, cells);
            if (!open.isEmpty()) surroundings = new Blueprint.Surroundings(open.cardinality(), keepGround);
            if (keepGround) {
                for (int i = open.nextSetBit(0); i >= 0; i = open.nextSetBit(i + 1)) cells[i] = Blueprint.VOID;
                nonVoid -= open.cardinality();
            }
        }
        Map<String, Integer> unknown = new LinkedHashMap<>();
        for (int i = 0; i < rawSize; i++) {
            String id = resolved.unknownIds()[i];
            if (id != null && usedBy[i] > 0) {
                unknown.merge(id, usedBy[i], Integer::sum);
            }
        }
        if (nonVoid == 0) {
            throw new BlueprintException(unknown.isEmpty() ? BlueprintException.noBlocks()
                    : Tr.c("screen.dynamicvillages.blueprint.none_exist", "None of the blocks in this blueprint exist in this game."));
        }
        BlueprintLimits.checkNonVoid(nonVoid);

        // Only keep data a block can actually hold: stale data on a plain block would do nothing.
        Map<Integer, CompoundTag> blockEntities = new HashMap<>();
        for (Map.Entry<Integer, CompoundTag> e : raw.blockEntities.entrySet()) {
            int p = cells[e.getKey()];
            if (p != Blueprint.VOID && palette.get(p).hasBlockEntity()) {
                blockEntities.put(e.getKey(), e.getValue());
            }
        }
        Blueprint blueprint = new Blueprint(name, raw.sizeX, raw.sizeY, raw.sizeZ, palette, cells, blockEntities, unknown,
                raw.format, raw.dataVersion, floorRow);
        return surroundings == null ? blueprint : blueprint.withSurroundings(surroundings);
    }

    /** The empty cells round the building ({@link OpenAir}). */
    private static BitSet openAir(int sizeX, int sizeY, int sizeZ, List<BlockState> palette, int[] cells) {
        BitSet airs = new BitSet(cells.length);
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != Blueprint.VOID && palette.get(cells[i]).isAir()) airs.set(i);
        }
        return open(sizeX, sizeY, sizeZ, palette, cells, airs);
    }

    /** Those of {@code airs} that lie in the open. Leaves let the air through: under a tree is no room. */
    private static BitSet open(int sizeX, int sizeY, int sizeZ, List<BlockState> palette, int[] cells, BitSet airs) {
        int kinds = palette.size();
        boolean[] wall = new boolean[kinds], roof = new boolean[kinds];
        for (int p = 0; p < kinds; p++) {
            BlockState state = palette.get(p);
            wall[p] = state.blocksMotion() && !(state.getBlock() instanceof LeavesBlock);
            roof[p] = wall[p] && !state.is(BlockTags.LOGS);
        }
        BitSet walls = new BitSet(cells.length), roofs = new BitSet(cells.length);
        for (int i = 0; i < cells.length; i++) {
            int p = cells[i];
            if (p == Blueprint.VOID) continue;
            walls.set(i, wall[p]);
            roofs.set(i, roof[p]);
        }
        return OpenAir.find(sizeX, sizeY, sizeZ, airs, walls, roofs);
    }

    /**
     * Create saves no air at all, so its file says nothing about the rooms, and on a slope the hill would stay in them.
     * The cells it doesn't name are air where they lie inside the building; one it names as "leave alone", or by a block this
     * game lacks, stays as it is. Changes {@code cells}, may add to {@code palette}; returns how many. More than {@code most}
     * would be too much for one order: then the rooms stay as the land has them, better than no building at all.
     */
    private static int emptyRooms(Raw raw, BlockState[] states, List<BlockState> palette, int[] cells, int most) {
        BitSet rooms = new BitSet(cells.length);
        for (int i = 0; i < cells.length; i++) {
            int p = raw.cells[i];
            if (p == Blueprint.VOID) rooms.set(i);
            else if (states[p] != null && states[p].isAir()) return 0;
        }
        if (rooms.isEmpty()) return 0;
        rooms.andNot(open(raw.sizeX, raw.sizeY, raw.sizeZ, palette, cells, rooms));
        if (rooms.isEmpty() || rooms.cardinality() > most) return 0;
        BlockState air = Blocks.AIR.defaultBlockState();
        int at = palette.indexOf(air);
        if (at < 0) {
            at = palette.size();
            palette.add(air);
        }
        for (int i = rooms.nextSetBit(0); i >= 0; i = rooms.nextSetBit(i + 1)) cells[i] = at;
        return rooms.cardinality();
    }

    /** "C:/x/My House.schem" -> "My House". */
    static String cleanName(String nameHint) {
        if (nameHint == null) {
            return "Blueprint";
        }
        String s = nameHint.replace('\\', '/');
        s = s.substring(s.lastIndexOf('/') + 1);
        int dot = s.lastIndexOf('.');
        if (dot > 0) {
            s = s.substring(0, dot);
        }
        s = s.trim();
        return s.isEmpty() ? "Blueprint" : s;
    }
}
