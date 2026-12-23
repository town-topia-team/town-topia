package com.alex.test.compat.waystones;

import com.alex.test.DynamicVillages;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the village waystones remember, saved with the world ({@code data/towntopia_waystones.dat}). No Waystones
 * classes here: only ids.
 *
 * <p>A world that ran TownTopia Integrations' waystones keeps its villages' waystones: the first time this file is
 * missing, the same entries are read from {@code data/towntopia_integrations.dat}, so no second waystone is placed.
 */
public final class WaystoneData extends SavedData {

    private static final String DATA_NAME = "towntopia_waystones";
    /** Where TownTopia Integrations kept the same entries. */
    private static final String OLD_DATA_NAME = "towntopia_integrations";
    private static final com.alex.test.compat.Saved.Factory<WaystoneData> FACTORY =
            new com.alex.test.compat.Saved.Factory<>(WaystoneData::new, WaystoneData::load, null);

    /** A waystone a player placed that became a village's: what it was before, so it can be given back. */
    public record Original(UUID waystone, String name, @Nullable UUID owner) {}

    /** Village -> its waystone (kept after the waystone is broken, so it is not put back). */
    final Map<UUID, UUID> waystones = new HashMap<>();
    /** Village -> the waystones already on its land when its waystone was found gone (the next one besides these takes over). */
    final Map<UUID, Set<UUID>> before = new HashMap<>();
    /** Village -> its linked waystone's own name and owner (not for a waystone placed by the village itself). */
    final Map<UUID, Original> originals = new HashMap<>();
    /** Waystones given back to their placer: never a village's again. */
    final Set<UUID> released = new HashSet<>();

    static WaystoneData get(MinecraftServer server) {
        DimensionDataStorage storage = server.overworld().getDataStorage();
        WaystoneData data = com.alex.test.compat.Saved.get(storage, FACTORY, DATA_NAME);
        if (data != null) return data;
        data = fromOldFile(server);
        if (data == null) data = new WaystoneData();
        storage.set(DATA_NAME, data);
        data.setDirty();
        return data;
    }

    /** Forgets everything about villages that no longer exist. */
    void keepOnly(Set<UUID> villages) {
        boolean changed = waystones.keySet().retainAll(villages);
        changed |= before.keySet().retainAll(villages);
        changed |= originals.keySet().retainAll(villages);
        if (changed) setDirty();
    }

    @Nullable
    private static UUID id(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    private static WaystoneData fromOldFile(MinecraftServer server) {
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(OLD_DATA_NAME + ".dat");
        if (!Files.isRegularFile(file)) return null;
        try {
            CompoundTag root = NbtIo.readCompressed(file.toFile());
            WaystoneData data = read(root.getCompound("data"), "waystones", "waystones_before", "waystone_original", "waystones_released");
            if (data.waystones.isEmpty()) return null;
            DynamicVillages.LOGGER.info("[Waystones] Took over {} village waystones from TownTopia Integrations", data.waystones.size());
            return data;
        } catch (Exception e) {
            DynamicVillages.LOGGER.warn("[Waystones] Could not read TownTopia Integrations' waystones: {}", e.toString());
            return null;
        }
    }

    private static WaystoneData load(CompoundTag tag, HolderLookup.Provider registries) {
        return read(tag, "Waystones", "Before", "Originals", "Released");
    }

    private static WaystoneData read(CompoundTag tag, String waystonesKey, String beforeKey, String originalsKey, String releasedKey) {
        WaystoneData data = new WaystoneData();
        CompoundTag waystones = tag.getCompound(waystonesKey);
        for (String v : waystones.getAllKeys()) {
            UUID village = id(v);
            if (village != null && waystones.hasUUID(v)) data.waystones.put(village, waystones.getUUID(v));
        }
        CompoundTag before = tag.getCompound(beforeKey);
        for (String v : before.getAllKeys()) {
            UUID village = id(v);
            if (village == null) continue;
            Set<UUID> ids = new HashSet<>();
            for (Tag t : before.getList(v, Tag.TAG_STRING)) {
                UUID w = id(t.getAsString());
                if (w != null) ids.add(w);
            }
            data.before.put(village, ids);
        }
        CompoundTag originals = tag.getCompound(originalsKey);
        for (String v : originals.getAllKeys()) {
            UUID village = id(v);
            CompoundTag o = originals.getCompound(v);
            if (village == null || !o.hasUUID("waystone")) continue;
            data.originals.put(village, new Original(o.getUUID("waystone"), o.getString("name"),
                    o.hasUUID("owner") ? o.getUUID("owner") : null));
        }
        for (Tag t : tag.getList(releasedKey, Tag.TAG_STRING)) {
            UUID w = id(t.getAsString());
            if (w != null) data.released.add(w);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        net.minecraft.core.HolderLookup.Provider registries = com.alex.test.compat.Saved.registries();
        CompoundTag waystoneTag = new CompoundTag();
        waystones.forEach((v, w) -> waystoneTag.putUUID(v.toString(), w));
        tag.put("Waystones", waystoneTag);
        CompoundTag beforeTag = new CompoundTag();
        before.forEach((v, ids) -> {
            ListTag list = new ListTag();
            for (UUID w : ids) list.add(StringTag.valueOf(w.toString()));
            beforeTag.put(v.toString(), list);
        });
        tag.put("Before", beforeTag);
        CompoundTag originalsTag = new CompoundTag();
        originals.forEach((v, o) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("waystone", o.waystone());
            one.putString("name", o.name() == null ? "" : o.name());
            if (o.owner() != null) one.putUUID("owner", o.owner());
            originalsTag.put(v.toString(), one);
        });
        tag.put("Originals", originalsTag);
        ListTag releasedTag = new ListTag();
        for (UUID w : released) releasedTag.add(StringTag.valueOf(w.toString()));
        tag.put("Released", releasedTag);
        return tag;
    }
}
