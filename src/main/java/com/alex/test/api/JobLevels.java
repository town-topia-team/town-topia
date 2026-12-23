package com.alex.test.api;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A villager's level in a job as other mods keep it. TownTopia keeps a level for every job, but an add-on can keep
 * its own for some of them (the Tradesman or Builder, or jobs the add-on adds). Such an add-on registers a
 * {@link Source} here once, at start-up, so the look-at tooltips (Jade, WTHIT, The One Probe) show the same level
 * as its villager screen.
 */
public final class JobLevels {

    /** One add-on's levels. */
    @FunctionalInterface
    public interface Source {
        /** The level this add-on keeps for the villager's job, or -1 to use TownTopia's own level. */
        int level(NpcEntity npc, Profession job);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private JobLevels() {}

    /** Adds a source. Sources are asked in the order they were registered. */
    public static void register(Source source) {
        if (source != null) SOURCES.add(source);
    }

    /**
     * The first level a registered source gives for this job (0 or more), or -1 when none keeps one and TownTopia's
     * own level applies. A source that throws is skipped.
     */
    public static int of(NpcEntity npc, Profession job) {
        if (npc == null || job == null) return -1;
        for (Source source : SOURCES) {
            try {
                int level = source.level(npc, job);
                if (level >= 0) return level;
            } catch (RuntimeException | LinkageError ignored) {
                // a broken or half-loaded add-on: ask the next one
            }
        }
        return -1;
    }
}
