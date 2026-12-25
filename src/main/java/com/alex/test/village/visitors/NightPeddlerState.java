package com.alex.test.village.visitors;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What each village remembers of the Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md R2, R6, R8):
 * the last night he was looked for there, whether the next merchant has heard someone dealt with him, and what happened
 * the last time (for diaries). Kept with the world (the overworld's store), not in the village's own save.
 */
public final class NightPeddlerState extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_night_peddler";

    /** What happened on his last visit. */
    public enum Last { NONE, SEEN, CHASED, TRADED }

    private static final class Village {
        long lastRolledDay = -1;
        boolean rumour;
        Last last = Last.NONE;
        long lastDay = -1;
    }

    private final Map<UUID, Village> villages = new HashMap<>();

    public static NightPeddlerState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(NightPeddlerState::new, NightPeddlerState::load, null), DATA_NAME);
    }

    private Village of(UUID village) { return villages.computeIfAbsent(village, k -> new Village()); }

    /** True the first time it is asked for {@code day} (once a night per village). */
    public boolean firstLookTonight(UUID village, long day) {
        Village v = of(village);
        if (v.lastRolledDay == day) return false;
        v.lastRolledDay = day;
        setDirty();
        return true;
    }

    /**
     * He left; {@code dealt}: someone bought or sold; {@code rumour}: one of the village's own people did, so its next
     * merchant hears of it (a player from elsewhere cannot cost another village its merchant's prices).
     */
    public void visitEnded(UUID village, long day, boolean dealt, boolean rumour, boolean chased) {
        Village v = of(village);
        if (rumour) v.rumour = true;
        v.last = chased ? Last.CHASED : dealt ? Last.TRADED : Last.SEEN;
        v.lastDay = day;
        setDirty();
    }

    /** The next merchant takes the rumour (true once). */
    public boolean takeRumour(UUID village) {
        Village v = villages.get(village);
        if (v == null || !v.rumour) return false;
        v.rumour = false;
        setDirty();
        return true;
    }

    /** What happened last time and on which day ({@link Last#NONE}: never). */
    public Last last(UUID village) {
        Village v = villages.get(village);
        return v == null ? Last.NONE : v.last;
    }

    public long lastDay(UUID village) {
        Village v = villages.get(village);
        return v == null ? -1 : v.lastDay;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        for (var e : villages.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putLong("Rolled", e.getValue().lastRolledDay);
            t.putBoolean("Rumour", e.getValue().rumour);
            t.putString("Last", e.getValue().last.name());
            t.putLong("LastDay", e.getValue().lastDay);
            all.put(e.getKey().toString(), t);
        }
        tag.put("Villages", all);
        return tag;
    }

    private static NightPeddlerState load(CompoundTag tag, HolderLookup.Provider registries) {
        NightPeddlerState s = new NightPeddlerState();
        CompoundTag all = tag.getCompound("Villages");
        for (String k : all.getAllKeys()) {
            try {
                CompoundTag t = all.getCompound(k);
                Village v = new Village();
                v.lastRolledDay = t.getLong("Rolled");
                v.rumour = t.getBoolean("Rumour");
                try {
                    v.last = Last.valueOf(t.getString("Last"));
                } catch (IllegalArgumentException e) {
                    v.last = Last.NONE;
                }
                v.lastDay = t.getLong("LastDay");
                s.villages.put(UUID.fromString(k), v);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }
}
