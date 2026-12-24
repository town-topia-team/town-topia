package com.alex.test.util;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.LenientJsonParser;
import net.minecraft.util.ProblemReporter;
import java.util.stream.Stream;
import net.minecraft.nbt.NbtOps;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * 1.21.1 {@code CompoundTag} reads that 26.3 dropped, with their old meaning, so every save written by 0.1.3 and
 * earlier still loads the same way.
 *
 * <ul>
 *   <li>UUIDs stay an int array of 4 ({@code NbtUtils.createUUID} in 1.21.1), the format already in every world.</li>
 *   <li>{@link #contains(CompoundTag, String, int)} checks the stored type; {@link #TAG_ANY_NUMERIC} (99) matches any
 *       number, as before.</li>
 *   <li>{@link #list(CompoundTag, String, int)} is empty when the list holds another type, as before (1.21.11 lists may
 *       mix types; ours never do).</li>
 * </ul>
 */
public final class LegacyNbt {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Minecraft 1.21.1's data version: every item stack the mod saved before the port was written at it. */
    public static final int DATA_VERSION_1_21_1 = 3955;
    /** 1.21.1 {@code LegacyNbt.TAG_ANY_NUMERIC}, gone from 26.3. */
    public static final int TAG_ANY_NUMERIC = 99;

    private LegacyNbt() {
    }

    public static boolean contains(CompoundTag tag, String key, int type) {
        Tag t = tag.get(key);
        if (t == null) {
            return false;
        }
        int id = t.getId();
        if (id == type) {
            return true;
        }
        return type == TAG_ANY_NUMERIC && id >= Tag.TAG_BYTE && id <= Tag.TAG_DOUBLE;
    }

    public static ListTag list(CompoundTag tag, String key, int elementType) {
        if (!(tag.get(key) instanceof ListTag list)) {
            return new ListTag();
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getId() != elementType) {
                return new ListTag();
            }
        }
        return list;
    }

    /**
     * A block state as this version's {@code NbtUtils.readBlockState} reads it: {@code {Name, Properties}}, as on 1.21.1
     * (saves, structure and schematic files). Minecraft 26.3 writes {@code {id, properties}}, which 1.21.11 reads as AIR
     * without a word: such a tag (a building file made on 26.3) is turned round (a copy); the usual one comes back as it is.
     */
    public static CompoundTag modernBlockState(CompoundTag tag) {
        if (tag.contains("Name") || !tag.contains("id")) return tag;
        CompoundTag out = new CompoundTag();
        out.putString("Name", tag.getStringOr("id", ""));
        tag.getCompound("properties").ifPresent(props -> out.put("Properties", props.copy()));
        return out;
    }

    /** {@code NbtUtils.readBlockState} that also reads the 1.21.11 {@code {id, properties}} form. */
    public static net.minecraft.world.level.block.state.BlockState readBlockState(
            net.minecraft.core.HolderGetter<net.minecraft.world.level.block.Block> blocks, CompoundTag tag) {
        return net.minecraft.nbt.NbtUtils.readBlockState(blocks, modernBlockState(tag));
    }

    public static boolean hasUUID(CompoundTag tag, String key) {
        return tag.get(key) instanceof IntArrayTag a && a.getAsIntArray().length == 4;
    }

    /** Like 1.21.1, a missing or malformed UUID throws: callers check {@link #hasUUID} first. */
    public static UUID getUUID(CompoundTag tag, String key) {
        if (!(tag.get(key) instanceof IntArrayTag a) || a.getAsIntArray().length != 4) {
            throw new IllegalArgumentException("Expected UUID-Tag to be of type int array of length 4 at " + key);
        }
        return UUIDUtil.uuidFromIntArray(a.getAsIntArray());
    }

    public static void putUUID(CompoundTag tag, String key, UUID uuid) {
        tag.put(key, new IntArrayTag(UUIDUtil.uuidToIntArray(uuid)));
    }

    /** 1.21.1 {@code NbtUtils.createUUID}. */
    public static IntArrayTag createUUID(UUID uuid) {
        return new IntArrayTag(UUIDUtil.uuidToIntArray(uuid));
    }

    /** 1.21.1 {@code NbtUtils.loadUUID}. */
    public static UUID loadUUID(Tag tag) {
        if (!(tag instanceof IntArrayTag a) || a.getAsIntArray().length != 4) {
            throw new IllegalArgumentException("Expected UUID-Tag to be of type int array of length 4");
        }
        return UUIDUtil.uuidFromIntArray(a.getAsIntArray());
    }

    /** 1.21.1 {@code NbtUtils.writeBlockPos}: an int array [x, y, z]. */
    public static IntArrayTag writeBlockPos(BlockPos pos) {
        return new IntArrayTag(new int[] {pos.getX(), pos.getY(), pos.getZ()});
    }

    /** 1.21.1 {@code LegacyNbt.readBlockPos(tag, key)}. */
    public static Optional<BlockPos> readBlockPos(CompoundTag tag, String key) {
        if (tag.get(key) instanceof IntArrayTag a && a.getAsIntArray().length == 3) {
            int[] v = a.getAsIntArray();
            return Optional.of(new BlockPos(v[0], v[1], v[2]));
        }
        return Optional.empty();
    }

    /**
     * Every field of an entity's save as one {@code CompoundTag}, both ways. 1.21.11 saves entities through
     * {@code ValueOutput}/{@code ValueInput}; storing a tag with this writes each key at the root, exactly where 1.21.1's
     * {@code addAdditionalSaveData(CompoundTag)} wrote it, so old worlds load unchanged and the mod's save code runs as
     * it was. Reading gives the whole root (vanilla's keys too); the mod's code reads only its own.
     */
    public static final MapCodec<CompoundTag> ROOT = new MapCodec<>() {
        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.empty();
        }

        @Override
        public <T> DataResult<CompoundTag> decode(DynamicOps<T> ops, MapLike<T> input) {
            CompoundTag tag = new CompoundTag();
            input.entries().forEach(entry -> ops.getStringValue(entry.getFirst()).result()
                    .ifPresent(key -> tag.put(key, ops.convertTo(NbtOps.INSTANCE, entry.getSecond()))));
            return DataResult.success(tag);
        }

        @Override
        public <T> RecordBuilder<T> encode(CompoundTag tag, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            for (String key : tag.keySet()) {
                prefix.add(key, NbtOps.INSTANCE.convertTo(ops, tag.get(key)));
            }
            return prefix;
        }
    };

    /**
     * Key of the Minecraft data version a stack was saved with, written next to {@code id}, {@code count} and
     * {@code components} by {@link #saveItem} (Minecraft's own reader skips a key it does not know), and by a block
     * entity of ours next to the stacks Minecraft writes for it. It tells {@link #parseItem} for certain which shape
     * a stack has. 0.1.6 and earlier on 1.21.1 and the 0.1.3 version for 26.3 wrote none.
     */
    public static final String SAVED_WITH = "towntopia:data_version";

    /** The data version of the Minecraft that is running. */
    public static int dataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    /** 1.21.1 {@code stack.save(registries)} (a non-empty stack; the same {id, count, components} shape). */
    public static Tag saveItem(ItemStack stack, HolderLookup.Provider registries) {
        Tag saved = ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
        if (saved instanceof CompoundTag tag) tag.putInt(SAVED_WITH, dataVersion());
        return saved;
    }

    /**
     * 1.21.1 {@code ItemStack.parse(registries, tag)}, for a stack from one of the mod's own stores (a villager's
     * inventory, raid loot, parcels, shops): only {@link #saveItem} writes those. A stack that carries the version it
     * was saved with is exact: read as it is, or upgraded first with Minecraft's own data fixer from that version. A
     * stack without one was saved by 0.1.6 or earlier on Minecraft 1.21.1 (or by the 0.1.3 version for 26.3, in
     * today's shape): if its components changed shape since (enchantments, tooltips...) it fails 1.21.11's codec, so it
     * is upgraded with the data fixer from 1.21.1's version and read again, as vanilla does for the stacks it stores.
     * Its texts (name, lore) do not fail, so they are upgraded first: see {@link #withOldTextUpgraded}.
     */
    public static Optional<ItemStack> parseItem(HolderLookup.Provider registries, Tag tag) {
        return parseItem(registries, tag, 0);
    }

    /**
     * {@link #parseItem(HolderLookup.Provider, Tag)} for a stack Minecraft itself wrote (a block entity's slots, an
     * item frame's item), which has no version of its own. {@code holderVersion} is the data version of what holds
     * it when that is known for certain, 0 when the holder was last saved by 0.1.6 or earlier. Such a stack must
     * never be taken for an old one on a guess: what a player typed into a name or a book would be read as
     * formatted text.
     */
    public static Optional<ItemStack> parseItem(HolderLookup.Provider registries, Tag tag, int holderVersion) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        int now = dataVersion();
        int own = tag instanceof CompoundTag stack ? stack.getIntOr(SAVED_WITH, 0) : 0;
        int savedWith = own > 0 ? own : holderVersion;
        if (savedWith > 0) {
            Tag current = tag;
            if (savedWith < now) {
                try {
                    current = DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, tag), savedWith, now).getValue();
                } catch (RuntimeException e) {
                    LOGGER.warn("TownTopia: could not upgrade an item saved with version {}: {}", savedWith, tag, e);
                }
            }
            return ItemStack.CODEC.parse(ops, current).resultOrPartial(e -> LOGGER.warn("TownTopia: dropped an item {}: {}", tag, e));
        }
        DataResult<ItemStack> direct = ItemStack.CODEC.parse(ops, withOldTextUpgraded(tag));
        if (direct.isSuccess()) {
            return direct.result();
        }
        try {
            Tag fixed = DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, tag),
                    DATA_VERSION_1_21_1, now).getValue();
            return ItemStack.CODEC.parse(ops, fixed).resultOrPartial(e -> LOGGER.warn("TownTopia: dropped an old item {}: {}", tag, e));
        } catch (RuntimeException e) {
            LOGGER.warn("TownTopia: could not read an old item {}", tag, e);
            return Optional.empty();
        }
    }

    private static final String[] NAME_KEYS = {"minecraft:custom_name", "minecraft:item_name"};
    /** Components that hold stacks: a shulker box's slots ({@code {slot, item}}), a bundle, a loaded crossbow. */
    private static final String[] NESTED_KEYS = {"minecraft:container", "minecraft:bundle_contents", "minecraft:charged_projectiles"};

    /**
     * Names, lore lines and written pages that 1.21.1 wrote as JSON text
     * ({@code '{"color":"green","translate":"..."}'}, {@code '"Bob"'}). 1.21.11 keeps text as NBT and takes such a
     * string for the text itself, so the stack read without an error and showed the JSON as its name: seen on 12-24
     * on every village item a villager carried over from a 1.21.1 world (what he wore was fine, Minecraft upgrades
     * that itself). Each such text is upgraded with Minecraft's own fixer and nothing else of the stack is touched,
     * so a stack in 26.3's shape comes to no harm; one the 0.1.3 version for 26.3 saved with such a name is mended
     * too. Only for a stack with no version to go by, which only 1.21.1 left in these stores: there a text a player
     * typed was itself saved as a quoted JSON string and comes back as the plain text it was. A click action is
     * dropped from an upgraded text all the same (only a command could have put one there), so nothing a player
     * typed can ever turn into a text that runs a command. The stack is copied only if it holds such a text.
     */
    private static Tag withOldTextUpgraded(Tag tag) {
        if (!(tag instanceof CompoundTag stack) || !oldTexts(stack, false)) return tag;
        CompoundTag copy = stack.copy();
        oldTexts(copy, true);
        return copy;
    }

    /** Whether the stack (or one inside it) holds a text 1.21.1 wrote as JSON; with {@code upgrade} each is replaced. */
    private static boolean oldTexts(CompoundTag stack, boolean upgrade) {
        if (!(stack.get("components") instanceof CompoundTag components)) return false;
        boolean found = false;
        for (String key : NAME_KEYS) {
            found |= oldText(components, key, upgrade);
        }
        if (components.get("minecraft:lore") instanceof ListTag lore) {
            for (int i = 0; i < lore.size(); i++) {
                if (!isJsonText(lore.get(i))) continue;
                found = true;
                if (upgrade) lore.set(i, upgradedText(lore.get(i)));
            }
        }
        if (components.get("minecraft:written_book_content") instanceof CompoundTag book && book.get("pages") instanceof ListTag pages) {
            for (Tag page : pages) {
                if (!(page instanceof CompoundTag sides)) continue;
                found |= oldText(sides, "raw", upgrade);
                found |= oldText(sides, "filtered", upgrade);
            }
        }
        for (String key : NESTED_KEYS) {
            if (!(components.get(key) instanceof ListTag held)) continue;
            for (Tag entry : held) {
                if (!(entry instanceof CompoundTag tag)) continue;
                found |= oldTexts(tag.get("item") instanceof CompoundTag item ? item : tag, upgrade);
            }
        }
        return found;
    }

    private static boolean oldText(CompoundTag in, String key, boolean upgrade) {
        Tag text = in.get(key);
        if (!isJsonText(text)) return false;
        if (upgrade) in.put(key, upgradedText(text));
        return true;
    }

    /**
     * A string that is a whole JSON object or a whole quoted JSON string: the two ways 1.21.1 wrote a text of a
     * stack (never a list). Asked of the parser Minecraft's fixer uses, so the fixer is only handed what it can read.
     */
    private static boolean isJsonText(Tag tag) {
        if (!(tag instanceof StringTag text)) return false;
        String s = text.value();
        int last = s.length() - 1;
        if (last < 1) return false;
        boolean quoted = s.charAt(0) == '"' && s.charAt(last) == '"';
        boolean object = s.startsWith("{\"") && s.charAt(last) == '}';
        if (!quoted && !object) return false;
        try {
            JsonElement json = LenientJsonParser.parse(s);
            return quoted ? json.isJsonPrimitive() : json.isJsonObject();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Tag upgradedText(Tag old) {
        try {
            Tag text = DataFixers.getDataFixer().update(References.TEXT_COMPONENT, new Dynamic<>(NbtOps.INSTANCE, old),
                    DATA_VERSION_1_21_1, dataVersion()).getValue();
            dropClickActions(text);
            return text;
        } catch (RuntimeException e) {
            LOGGER.warn("TownTopia: could not upgrade an old item text {}", old, e);
            return old;
        }
    }

    /** Takes {@code click_event} out of a text and out of every text inside it (its parts, what it shows on hover). */
    private static void dropClickActions(Tag text) {
        if (text instanceof CompoundTag part) {
            part.remove("click_event");
            for (String key : List.copyOf(part.keySet())) dropClickActions(part.get(key));
        } else if (text instanceof ListTag parts) {
            for (Tag part : parts) dropClickActions(part);
        }
    }

    /** 1.21.1 {@code ItemStack.parseOptional}: empty for an empty tag or one that does not read. */
    public static ItemStack parseItemOptional(HolderLookup.Provider registries, CompoundTag tag) {
        return tag.isEmpty() ? ItemStack.EMPTY : parseItem(registries, tag).orElse(ItemStack.EMPTY);
    }

    /** {@link #parseItemOptional(HolderLookup.Provider, CompoundTag)} for a stack Minecraft wrote: see {@link #parseItem(HolderLookup.Provider, Tag, int)}. */
    public static ItemStack parseItemOptional(HolderLookup.Provider registries, CompoundTag tag, int holderVersion) {
        return tag.isEmpty() ? ItemStack.EMPTY : parseItem(registries, tag, holderVersion).orElse(ItemStack.EMPTY);
    }

    /**
     * 1.21.1 {@code entity.saveWithoutId(new CompoundTag())}: the entity's whole save as one tag, written through
     * 1.21.11's {@code ValueOutput} (the same keys).
     */
    public static CompoundTag saveEntity(Entity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    /**
     * 1.21.1 {@code entity.saveAsPassenger(new CompoundTag())}: the save with the entity's id in it (what a chunk
     * keeps), or null for an entity that is not saved (removed, or a kind that never is).
     */
    public static @org.jspecify.annotations.Nullable CompoundTag saveEntityWithId(Entity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        return entity.saveAsPassenger(output) ? output.buildResult() : null;
    }

    /** 1.21.1 {@code entity.load(tag)}: reads a whole save back into the entity. */
    public static void loadEntity(Entity entity, CompoundTag tag) {
        entity.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), tag));
    }

    /** 1.21.1 {@code blockEntity.saveWithId(registries)}: its data plus its type id, no position. */
    public static CompoundTag saveBlockEntity(BlockEntity entity, HolderLookup.Provider registries) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        entity.saveWithId(output);
        return output.buildResult();
    }

    /** 1.21.1 {@code blockEntity.loadWithComponents(tag, registries)}. */
    public static void loadBlockEntity(BlockEntity entity, CompoundTag tag, HolderLookup.Provider registries) {
        entity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
    }
}
