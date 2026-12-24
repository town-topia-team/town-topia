package com.alex.test.village.visitors;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.alex.test.util.LegacySavedData;

/**
 * What each village remembers of the Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md R2, R6, R8):
 * the last night he was looked for there, whether the next merchant has heard someone dealt with him, and what happened
 * the last time (for diaries). Kept with the world (the overworld's store), not in the village's own save.
 */
public final class NightPeddlerState extends SavedData {

    private static final String DATA_NAME = "dynamicvillages_night_peddler";
    private static final SavedDataType<NightPeddlerState> FACTORY =
            LegacySavedData.type(DATA_NAME, NightPeddlerState::new, NightPeddlerState::load, NightPeddlerState::save);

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
        return LegacySavedData.get(server.overworld(), FACTORY);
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

    /** He left; {@code dealt}: someone bought or sold. */
    public void visitEnded(UUID village, long day, boolean dealt, boolean chased) {
        Village v = of(village);
        if (dealt) v.rumour = true;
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
        CompoundTag all = tag.getCompoundOrEmpty("Villages");
        for (String k : all.keySet()) {
            try {
                CompoundTag t = all.getCompoundOrEmpty(k);
                Village v = new Village();
                v.lastRolledDay = t.getLongOr("Rolled", 0L);
                v.rumour = t.getBooleanOr("Rumour", false);
                try {
                    v.last = Last.valueOf(t.getStringOr("Last", ""));
                } catch (IllegalArgumentException e) {
                    v.last = Last.NONE;
                }
                v.lastDay = t.getLongOr("LastDay", 0L);
                s.villages.put(UUID.fromString(k), v);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }
}
