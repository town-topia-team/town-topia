package com.alex.test.compat.maps;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The villages each player has walked into, so their map keeps showing them: data/towntopia_map_visits.dat */
final class MapVisits extends SavedData {

    private static final String NAME = "towntopia_map_visits";

    /** player -> villages they have walked into */
    final Map<UUID, Set<UUID>> visited = new HashMap<>();

    static MapVisits get(MinecraftServer server) {
        return com.alex.test.compat.Saved.computeIfAbsent(server.overworld().getDataStorage(), new com.alex.test.compat.Saved.Factory<>(MapVisits::new, MapVisits::load, null), NAME);
    }

    Set<UUID> of(UUID player) {
        return visited.getOrDefault(player, Set.of());
    }

    /** Notes the visit; true the first time. */
    boolean add(UUID player, UUID village) {
        if (!visited.computeIfAbsent(player, k -> new HashSet<>()).add(village)) return false;
        setDirty();
        return true;
    }

    /** A UUID from the file, or null when the entry is damaged (skipped instead of stopping the whole file). */
    private static UUID id(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static MapVisits load(CompoundTag tag, HolderLookup.Provider lookup) {
        MapVisits data = new MapVisits();
        CompoundTag players = tag.getCompound("visited");
        for (String p : players.getAllKeys()) {
            UUID player = id(p);
            if (player == null) continue;
            Set<UUID> villages = new HashSet<>();
            for (Tag t : players.getList(p, Tag.TAG_STRING)) {
                UUID village = id(t.getAsString());
                if (village != null) villages.add(village);
            }
            data.visited.put(player, villages);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        net.minecraft.core.HolderLookup.Provider lookup = com.alex.test.compat.Saved.registries();
        CompoundTag players = new CompoundTag();
        visited.forEach((player, villages) -> {
            ListTag list = new ListTag();
            for (UUID v : villages) list.add(StringTag.valueOf(v.toString()));
            players.put(player.toString(), list);
        });
        tag.put("visited", players);
        return tag;
    }
}
