package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What belongs on every plot of one field, as the {@link CropNotes} and the {@link FieldGuess} say together: which notes
 * count as clues, which ground was hoed later, and what to do when nobody planted anything.
 *
 * <p>Plants of a player always count, and so does what was harvested once or moved here. What only stood there counts in
 * beds the player planted nothing in. A farmer's own guess counts when there is nothing else, so a field the village
 * chose a crop for stays what it is. Game-independent, for plain JUnit tests.
 */
final class PlotPlan {
    /** The crops of the game as numbers from 1, in the order of their ids. */
    interface Crops {
        /** 0 for a crop that says nothing about its neighbours: unknown, or one that gives no seed back. */
        int number(String id);

        /** Whether it needs a free place beside it for its fruit. */
        boolean stem(int number);

        String id(int number);
    }

    private final long key;
    private final Map<Long, String> crops = new HashMap<>();
    private final Set<Long> free = new HashSet<>(), blank = new HashSet<>();

    private PlotPlan(long key) {
        this.key = key;
    }

    /** The crop for this plot or soil, also for one with a farmer's guess on it; null when nothing says so. */
    @Nullable
    String at(long spot) {
        return crops.get(spot);
    }

    /** Whether this plot stays bare: the fruit of the melon or pumpkin row beside it grows here. */
    boolean staysFree(long spot) {
        return free.contains(spot);
    }

    /** Whether nothing in this plot's field says what goes there. */
    boolean isBlank(long spot) {
        return blank.contains(spot);
    }

    Set<Long> blank() {
        return blank;
    }

    /**
     * @param plots      farmland, or soil that was farmland, a crop on it or not
     * @param soil       ground beside it that may be hoed
     * @param fruits     where a stem's fruit lies
     * @param before     the last answer, given again when no clue has changed: a farmer's own sowing is none
     */
    static PlotPlan read(Collection<Long> plots, Collection<Long> soil, Set<Long> fruits,
                         CropNotes notes, Crops crops, @Nullable PlotPlan before) {
        List<Level> levels = new ArrayList<>();
        long key = 0;
        for (List<Long> spots : levels(plots, notes)) {
            Level level = new Level(spots, clues(spots, notes, crops), later(spots, notes), new boolean[spots.size()]);
            levels.add(level);
            for (int i = 0; i < level.clues.length; i++) {
                long spot = spots.get(i);
                // The farmers' own ground says nothing about the shape the player gave the field.
                level.beside[i] = notes.hoedByFarmer(spot);
                if (level.clues[i] == 0 && fruits.contains(spot)) level.clues[i] = FieldGuess.FRUIT;
                key += mix(spot * 31 + (level.clues[i] + 1) * 4L + (level.later[i] ? 1 : 0) + (level.beside[i] ? 2 : 0));
            }
        }
        soil = withFruits(plots, soil, fruits);
        for (long spot : soil) key += mix(~spot);
        if (before != null && before.key == key) return before;

        PlotPlan plan = new PlotPlan(key);
        for (Level level : levels) plan.read(level, levelSoil(level.plots, soil), crops);
        return plan;
    }

    /** Soil a fruit lies on is still soil: a strip of grass full of melons is the free row it was before they grew. */
    private static Collection<Long> withFruits(Collection<Long> plots, Collection<Long> soil, Set<Long> fruits) {
        if (fruits.isEmpty()) return soil;
        Set<Long> all = new LinkedHashSet<>(fruits);
        all.removeAll(new HashSet<>(plots));
        all.addAll(soil);
        return all;
    }

    /** Plots at one height, or all of them when none lies above another, and what is known of each. */
    private record Level(List<Long> plots, int[] clues, boolean[] later, boolean[] beside) {}

    private static long mix(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    private static long column(long spot) {
        return FarmSoilMemory.key(FarmSoilMemory.x(spot), 0, FarmSoilMemory.z(spot));
    }

    /** All plots together, steps in the ground included; by height when some lie above others. */
    private static List<List<Long>> levels(Collection<Long> plots, CropNotes notes) {
        List<Long> all = new ArrayList<>(plots.size());
        Map<Integer, List<Long>> byHeight = new TreeMap<>();
        Set<Long> columns = new HashSet<>();
        boolean above = false;
        for (long spot : plots) {
            CropNotes.Note note = notes.get(spot);
            if (note != null && note.leavesEmpty()) continue;
            all.add(spot);
            byHeight.computeIfAbsent(FarmSoilMemory.y(spot), height -> new ArrayList<>()).add(spot);
            above |= !columns.add(column(spot));
        }
        return above ? new ArrayList<>(byHeight.values()) : List.of(all);
    }

    /** The soil one can ask this level about: no two spots in one column, and at its own height when it has only one. */
    private static List<Long> levelSoil(List<Long> level, Collection<Long> soil) {
        Set<Long> columns = new HashSet<>();
        Set<Integer> heights = new HashSet<>();
        for (long spot : level) {
            columns.add(column(spot));
            heights.add(FarmSoilMemory.y(spot));
        }
        List<Long> beside = new ArrayList<>();
        for (long spot : soil) if (heights.contains(FarmSoilMemory.y(spot)) && columns.add(column(spot))) beside.add(spot);
        return beside;
    }

    private void read(Level level, List<Long> soil, Crops crops) {
        List<Long> plots = level.plots;
        boolean any = false;
        for (int clue : level.clues) any |= clue > 0;
        if (!any) {
            blank.addAll(plots);
            return;
        }
        FieldGuess.Field field = new FieldGuess.Field();
        for (int i = 0; i < level.clues.length; i++) {
            long spot = plots.get(i);
            int clue = level.clues[i];
            field.add(FarmSoilMemory.x(spot), FarmSoilMemory.z(spot), clue, level.later[i], level.beside[i],
                    clue > 0 && crops.stem(clue));
        }
        for (long spot : soil) field.add(FarmSoilMemory.x(spot), FarmSoilMemory.z(spot), 0, false, true, false);
        int[] answer = FieldGuess.read(field);
        for (int i = 0; i < answer.length; i++) {
            long spot = i < plots.size() ? plots.get(i) : soil.get(i - plots.size());
            if (answer[i] > 0) this.crops.put(spot, crops.id(answer[i]));
            else if (answer[i] == FieldGuess.FRUIT) free.add(spot);
        }
    }

    private static int[] clues(List<Long> plots, CropNotes notes, Crops crops) {
        int[] clues = new int[plots.size()];
        boolean planted = false, found = false, any = false;
        for (int i = 0; i < clues.length; i++) {
            CropNotes.Note note = notes.get(plots.get(i));
            if (note == null || note.why() == CropNotes.Why.GUESS || notes.hoedByFarmer(plots.get(i))) continue;
            clues[i] = crops.number(note.crop());
            planted |= note.why() == CropNotes.Why.PLANTED;
            found |= note.why() == CropNotes.Why.FOUND;
        }
        if (planted && found) leaveOutFound(plots, notes, clues);
        for (int clue : clues) any |= clue != 0;
        if (any) return clues;
        for (int i = 0; i < clues.length; i++) {
            CropNotes.Note note = notes.get(plots.get(i));
            if (note == null) continue;
            clues[i] = crops.number(note.crop());
            any |= clues[i] != 0;
        }
        for (int i = 0; !any && i < clues.length; i++) {
            String chosen = notes.chosen(plots.get(i));
            if (chosen != null) clues[i] = crops.number(chosen);
        }
        return clues;
    }

    /** What only stood there says nothing in a bed the player has planted in. */
    private static void leaveOutFound(List<Long> plots, CropNotes notes, int[] clues) {
        Map<Long, Integer> places = new HashMap<>();
        for (int i = 0; i < clues.length; i++) places.put(column(plots.get(i)), i);
        ArrayDeque<Integer> next = new ArrayDeque<>();
        for (int i = 0; i < clues.length; i++) {
            CropNotes.Note note = notes.get(plots.get(i));
            if (note == null || note.why() != CropNotes.Why.PLANTED || places.remove(column(plots.get(i))) == null) continue;
            next.add(i);
            while (!next.isEmpty()) {
                int place = next.poll();
                long spot = plots.get(place);
                CropNotes.Note here = notes.get(spot);
                if (here != null && here.why() == CropNotes.Why.FOUND) clues[place] = 0;
                for (int around = 0; around < 9; around++) {
                    Integer beside = places.remove(FarmSoilMemory.key(FarmSoilMemory.x(spot) + around % 3 - 1, 0,
                            FarmSoilMemory.z(spot) + around / 3 - 1));
                    if (beside != null) next.add(beside);
                }
            }
        }
    }

    /** Ground hoed in a later visit than the oldest part, when something grows in that part. */
    private static boolean[] later(List<Long> plots, CropNotes notes) {
        boolean[] later = new boolean[plots.size()];
        long oldest = Long.MAX_VALUE, latest = Long.MIN_VALUE;
        for (long spot : plots) {
            oldest = Math.min(oldest, notes.hoedAt(spot));
            latest = Math.max(latest, notes.hoedAt(spot));
        }
        if (oldest == latest) return later;
        boolean grown = false;
        for (long spot : plots) {
            CropNotes.Note note = notes.get(spot);
            grown |= notes.hoedAt(spot) == oldest && note != null && note.why() != CropNotes.Why.GUESS;
        }
        for (int i = 0; grown && i < later.length; i++) later[i] = notes.hoedAt(plots.get(i)) > oldest;
        return later;
    }

    /**
     * The bare plots a player seems to come back for: hoed since this morning, every second row or all of the border
     * planted, and no farmer has begun there.
     */
    static Set<Long> unfinished(Collection<Long> plots, CropNotes notes, Crops crops, long morning) {
        List<Long> today = new ArrayList<>();
        for (long spot : plots) {
            if (notes.hoedAt(spot) == CropNotes.LONG_AGO || notes.hoedAt(spot) < morning) continue;
            CropNotes.Note note = notes.get(spot);
            if (note != null && note.why() != CropNotes.Why.PLANTED) return Set.of();
            if (note == null || !note.leavesEmpty()) today.add(spot);
        }
        if (today.isEmpty()) return Set.of();
        FieldGuess.Field field = new FieldGuess.Field();
        for (long spot : today) {
            CropNotes.Note note = notes.get(spot);
            int crop = note == null ? 0 : crops.number(note.crop());
            field.add(FarmSoilMemory.x(spot), FarmSoilMemory.z(spot), crop, false, false, crop > 0 && crops.stem(crop));
        }
        boolean[] waits = FieldGuess.unfinished(field);
        Set<Long> waiting = new HashSet<>();
        for (int i = 0; i < waits.length; i++) if (waits[i]) waiting.add(today.get(i));
        return waiting;
    }
}
