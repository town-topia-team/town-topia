package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who shares a villager's house, and which of them its diary has not named yet (honest diary round 4,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md). Plain Java; {@link DiaryFamily} asks it when the villager
 * lies down in its bed.
 */
final class DiaryHousemates {

    /** Names one line gives; the others are only counted. */
    static final int NAMED = 2;
    /** Moved again within so many pages: the new house is learned, but not told. */
    static final int QUIET_PAGES = 3;

    /**
     * @param line  {@code SHARE count names...} (a house it has not written about) or {@code JOINED count names...} (new ones
     *              in the same house); empty: nothing to tell
     * @param known everybody of this house it knows about now
     */
    record Look(List<String> line, Set<String> known) {}

    private DiaryHousemates() {}

    /** It told about a new house only just before ({@code pages} ago). */
    static boolean quiet(long pages) {
        return pages >= 0 && pages < QUIET_PAGES;
    }

    /**
     * @param sameHouse the house is the one {@code known} is about
     * @param known     who was named, or was there, before
     * @param here      id and name of everybody else with a bed in this house, those to be named first in front
     * @param family    ids whose coming the diary tells in other words (its own children)
     * @param pages     pages since it last told about a new house
     */
    static Look look(boolean sameHouse, Set<String> known, Map<String, String> here, Set<String> family, long pages) {
        Set<String> all = new LinkedHashSet<>(sameHouse ? known : Set.of());
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, String> mate : here.entrySet()) {
            if (!all.add(mate.getKey())) continue;
            if (!sameHouse || !family.contains(mate.getKey())) names.add(mate.getValue());
        }
        if (names.isEmpty() || !sameHouse && quiet(pages)) return new Look(List.of(), all);
        List<String> line = new ArrayList<>();
        line.add(sameHouse ? "JOINED" : "SHARE");
        line.add(Integer.toString(names.size()));
        line.addAll(names.subList(0, Math.min(NAMED, names.size())));
        return new Look(line, all);
    }
}
