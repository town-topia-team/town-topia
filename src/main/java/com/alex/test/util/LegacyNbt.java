package com.alex.test.util;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.Optional;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.nbt.Tag;

/**
 * 1.21.1 {@code CompoundTag} reads that 26.3 dropped, with their old meaning, so every save written by 0.1.3 and
 * earlier still loads the same way.
 *
 * <ul>
 *   <li>UUIDs stay an int array of 4 ({@code NbtUtils.createUUID} in 1.21.1), the format already in every world.</li>
 *   <li>{@link #contains(CompoundTag, String, int)} checks the stored type; {@link #TAG_ANY_NUMERIC} (99) matches any
 *       number, as before.</li>
 *   <li>{@link #list(CompoundTag, String, int)} is empty when the list holds another type, as before (26.3 lists may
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
     * A block state as 26.3's {@code NbtUtils.readBlockState} reads it. 26.3 writes {@code {id, properties}}; 1.21.1
     * (saves, structure and schematic files) wrote {@code {Name, Properties}}, which 26.3 reads as AIR without a word.
     * An old-style tag is turned into the new one (a copy); a new-style tag comes back as it is.
     */
    public static CompoundTag modernBlockState(CompoundTag tag) {
        if (tag.contains("id") || !tag.contains("Name")) return tag;
        CompoundTag out = new CompoundTag();
        out.putString("id", tag.getStringOr("Name", ""));
        tag.getCompound("Properties").ifPresent(props -> out.put("properties", props.copy()));
        return out;
    }

    /** {@code NbtUtils.readBlockState} that also reads the 1.21.1 {@code {Name, Properties}} form. */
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
     * Every field of an entity's save as one {@code CompoundTag}, both ways. 26.3 saves entities through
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

    /** 1.21.1 {@code stack.save(registries)} (a non-empty stack; the same {id, count, components} shape). */
    public static Tag saveItem(ItemStack stack, HolderLookup.Provider registries) {
        return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).getOrThrow();
    }

    /**
     * 1.21.1 {@code ItemStack.parse(registries, tag)}. A stack saved by 0.1.3 or earlier (Minecraft 1.21.1) whose
     * components changed shape since (enchantments, food, tooltips...) fails 26.3's codec, so it is upgraded with
     * Minecraft's own data fixer from 1.21.1's version and read again, as vanilla does for the stacks it stores.
     */
    public static Optional<ItemStack> parseItem(HolderLookup.Provider registries, Tag tag) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        DataResult<ItemStack> direct = ItemStack.CODEC.parse(ops, tag);
        if (direct.isSuccess()) {
            return direct.result();
        }
        try {
            Tag fixed = DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, tag),
                    DATA_VERSION_1_21_1, SharedConstants.getCurrentVersion().dataVersion().version()).getValue();
            return ItemStack.CODEC.parse(ops, fixed).resultOrPartial(e -> LOGGER.warn("TownTopia: dropped an old item {}: {}", tag, e));
        } catch (RuntimeException e) {
            LOGGER.warn("TownTopia: could not read an old item {}", tag, e);
            return Optional.empty();
        }
    }

    /** 1.21.1 {@code ItemStack.parseOptional}: empty for an empty tag or one that does not read. */
    public static ItemStack parseItemOptional(HolderLookup.Provider registries, CompoundTag tag) {
        return tag.isEmpty() ? ItemStack.EMPTY : parseItem(registries, tag).orElse(ItemStack.EMPTY);
    }

    /**
     * 1.21.1 {@code entity.saveWithoutId(new CompoundTag())}: the entity's whole save as one tag, written through
     * 26.3's {@code ValueOutput} (the same keys).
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
