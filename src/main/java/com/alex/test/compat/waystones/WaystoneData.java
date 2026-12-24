package com.alex.test.compat.waystones;

import com.alex.test.DynamicVillages;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.alex.test.util.LegacyNbt;
import com.alex.test.util.LegacySavedData;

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
    private static final SavedDataType<WaystoneData> FACTORY =
            LegacySavedData.type(DATA_NAME, WaystoneData::new, WaystoneData::load, WaystoneData::save);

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
        WaystoneData data = LegacySavedData.getIfPresent(server.overworld(), FACTORY);
        if (data != null) return data;
        data = fromOldFile(server);
        if (data == null) data = new WaystoneData();
        server.overworld().getDataStorage().set(FACTORY, data);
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
        // Where 1.21.1 kept the overworld's saved data. 1.21.11 moves only Minecraft's own files out of that folder,
        // so TownTopia Integrations' file is still there in a world that came from 1.21.1.
        // Seen on 12-24 with a 1.21.1 world opened in 26.3: every file Minecraft does not know was still in that
        // folder afterwards (that world had no TownTopia Integrations file of its own).
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(OLD_DATA_NAME + ".dat");
        if (!Files.isRegularFile(file)) return null;
        try {
            CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            WaystoneData data = read(root.getCompoundOrEmpty("data"), "waystones", "waystones_before", "waystone_original", "waystones_released");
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
        CompoundTag waystones = tag.getCompoundOrEmpty(waystonesKey);
        for (String v : waystones.keySet()) {
            UUID village = id(v);
            if (village != null && LegacyNbt.hasUUID(waystones, v)) data.waystones.put(village, LegacyNbt.getUUID(waystones, v));
        }
        CompoundTag before = tag.getCompoundOrEmpty(beforeKey);
        for (String v : before.keySet()) {
            UUID village = id(v);
            if (village == null) continue;
            Set<UUID> ids = new HashSet<>();
            for (Tag t : LegacyNbt.list(before, v, Tag.TAG_STRING)) {
                UUID w = id(t.asString().orElse(""));
                if (w != null) ids.add(w);
            }
            data.before.put(village, ids);
        }
        CompoundTag originals = tag.getCompoundOrEmpty(originalsKey);
        for (String v : originals.keySet()) {
            UUID village = id(v);
            CompoundTag o = originals.getCompoundOrEmpty(v);
            if (village == null || !LegacyNbt.hasUUID(o, "waystone")) continue;
            data.originals.put(village, new Original(LegacyNbt.getUUID(o, "waystone"), o.getStringOr("name", ""),
                    LegacyNbt.hasUUID(o, "owner") ? LegacyNbt.getUUID(o, "owner") : null));
        }
        for (Tag t : LegacyNbt.list(tag, releasedKey, Tag.TAG_STRING)) {
            UUID w = id(t.asString().orElse(""));
            if (w != null) data.released.add(w);
        }
        return data;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag waystoneTag = new CompoundTag();
        waystones.forEach((v, w) -> LegacyNbt.putUUID(waystoneTag, v.toString(), w));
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
            LegacyNbt.putUUID(one, "waystone", o.waystone());
            one.putString("name", o.name() == null ? "" : o.name());
            if (o.owner() != null) LegacyNbt.putUUID(one, "owner", o.owner());
            originalsTag.put(v.toString(), one);
        });
        tag.put("Originals", originalsTag);
        ListTag releasedTag = new ListTag();
        for (UUID w : released) releasedTag.add(StringTag.valueOf(w.toString()));
        tag.put("Released", releasedTag);
        return tag;
    }
}
