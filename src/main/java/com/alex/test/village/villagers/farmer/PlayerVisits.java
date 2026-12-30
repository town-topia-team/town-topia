package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a player's own hand did to a field, and what it means: a harvest, "not this plant", another plant, or the field
 * taken away. Written down as it happens and judged when the player has not touched that bed for {@link #QUIET_TICKS},
 * by what lies there then, so a mistake mended in time does not count. The verdict goes into the {@link CropNotes}.
 * Only for what a player did: blasts, mobs, machines and the farmers themselves never come here.
 *
 * <p>The rules were tried out in {@code tools/field-sim} ({@code Life}, {@code Moves}). Game-independent, for plain
 * JUnit tests.
 */
final class PlayerVisits {
    /** Twenty seconds. */
    static final int QUIET_TICKS = 400;
    /** Plots of one bed looked at, at most. */
    static final int LARGEST_BED = 4096;

    /** What lies on a spot now. */
    enum Lies {
        /** Farmland with nothing on it but a crop, its fruit or grass. */
        PLOT,
        /** Dirt or grass, open the same way. */
        BARE_SOIL,
        /** A hole, a path, something built. */
        OTHER,
        /** Not loaded. */
        UNKNOWN
    }

    /** The world as a visit sees it. */
    interface Ground {
        Lies lies(long spot);

        /** The id of the field crop that stands here, or null. */
        @Nullable
        String stands(long spot);
    }

    /** @param before what belonged here when the visit began */
    private record Cut(String crop, boolean ripe, CropNotes.Note before) {}

    private static final class Visit {
        /** The touching plots as they were before the first touch, and what belonged on each (null: not known). */
        final Map<Long, String> bed = new HashMap<>();
        final Map<Long, Cut> cuts = new LinkedHashMap<>();
        final Set<Long> dug = new LinkedHashSet<>();
        /** What the player put into the bed since. */
        final Map<Long, String> planted = new LinkedHashMap<>();
        long lastTouch;

        boolean nextTo(long spot) {
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (bed.containsKey(step(spot, x, z))) return true;
            return false;
        }
    }

    private final CropNotes notes;
    private final List<Visit> visits = new ArrayList<>();

    PlayerVisits(CropNotes notes) {
        this.notes = notes;
    }

    private static long step(long spot, int x, int z) {
        return FarmSoilMemory.key(FarmSoilMemory.x(spot) + x, FarmSoilMemory.y(spot), FarmSoilMemory.z(spot) + z);
    }

    /** A player broke this crop off. Asked before it is gone. */
    void cut(long spot, String crop, boolean ripe, Ground ground, long now) {
        Visit visit = visitAt(spot, ground, now);
        notes.found(spot, crop);
        Cut first = visit.cuts.get(spot);
        String own = null;
        if (first == null) visit.cuts.put(spot, new Cut(crop, ripe, notes.get(spot)));
        else {
            own = visit.planted.remove(spot);
            // Their own new plant pulled out again: as if it had never been there.
            if (own != null) notes.putBack(spot, first.before());
        }
        // What they did last counts: pulled out young after the ground was made anew is "not this" again. Only a wrong
        // seed taken back says nothing about the plant that belongs here.
        if (!ripe && (own == null || own.equals(first.crop()))) visit.dug.remove(spot);
    }

    /** A player takes the ground of this plot away: digs it out, makes it a path or puts something on it. */
    void tookGround(long spot, Ground ground, long now) {
        Visit visit = visitAt(spot, ground, now);
        String crop = ground.stands(spot);
        if (crop != null) notes.found(spot, crop);
        visit.dug.add(spot);
    }

    /** A player planted here; the note is written by the caller. */
    void planted(long spot, String crop, long now) {
        for (Visit visit : visits) if (visit.nextTo(spot)) {
            visit.planted.put(spot, crop);
            visit.lastTouch = now;
        }
    }

    /** A player did something else at this spot: they are not done yet. */
    void touched(long spot, long now) {
        for (Visit visit : visits) if (visit.nextTo(spot)) visit.lastTouch = now;
    }

    /** The visit under way in the bed of this spot, or a new one; the spot waits for its verdict from now on. */
    private Visit visitAt(long spot, Ground ground, long now) {
        Visit found = null;
        for (Visit visit : visits) if (visit.bed.containsKey(spot)) found = visit;
        if (found == null) for (Visit visit : visits) if (visit.nextTo(spot)) found = visit;
        if (found == null) {
            found = new Visit();
            readBed(found.bed, spot, ground);
            visits.add(found);
        }
        found.bed.putIfAbsent(spot, belongs(spot, ground));
        found.lastTouch = now;
        notes.holdToo(spot);
        return found;
    }

    /** All plots that touch each other, corners too, at one height; one lying as bare dirt counts when we know it. */
    private void readBed(Map<Long, String> bed, long from, Ground ground) {
        ArrayDeque<Long> next = new ArrayDeque<>();
        bed.put(from, belongs(from, ground));
        next.add(from);
        while (!next.isEmpty() && bed.size() < LARGEST_BED) {
            long spot = next.poll();
            for (int around = 0; around < 9; around++) {
                long beside = step(spot, around % 3 - 1, around / 3 - 1);
                if (bed.containsKey(beside)) continue;
                Lies lies = ground.lies(beside);
                if (lies != Lies.PLOT && (lies != Lies.BARE_SOIL || notes.get(beside) == null)) continue;
                bed.put(beside, belongs(beside, ground));
                next.add(beside);
            }
        }
    }

    @Nullable
    private String belongs(long spot, Ground ground) {
        CropNotes.Note note = notes.get(spot);
        return note != null ? note.crop() : ground.stands(spot);
    }

    /**
     * Judges every bed the player has left alone long enough, or all of them ({@code atOnce}, when the game ends).
     *
     * @return the spots whose note changed
     */
    Set<Long> judge(Ground ground, long now, boolean atOnce) {
        if (visits.isEmpty()) return Set.of();
        Set<Long> changed = new LinkedHashSet<>();
        boolean closed = false;
        for (Iterator<Visit> all = visits.iterator(); all.hasNext(); ) {
            Visit visit = all.next();
            if (!atOnce && now - visit.lastTouch < QUIET_TICKS) continue;
            boolean seen = canBeSeen(visit, ground);
            if (!seen && !atOnce) continue;
            if (seen) judge(visit, ground, now, changed);
            all.remove();
            closed = true;
        }
        if (closed) {
            List<Long> waiting = new ArrayList<>();
            for (Visit visit : visits) {
                waiting.addAll(visit.cuts.keySet());
                waiting.addAll(visit.dug);
            }
            notes.hold(waiting);
        }
        return changed;
    }

    private static boolean canBeSeen(Visit visit, Ground ground) {
        for (long spot : visit.cuts.keySet()) if (ground.lies(spot) == Lies.UNKNOWN) return false;
        for (long spot : visit.dug) if (ground.lies(spot) == Lies.UNKNOWN) return false;
        return true;
    }

    private void judge(Visit visit, Ground ground, long now, Set<Long> changed) {
        int bed = visit.bed.size();
        Set<Long> gone = new LinkedHashSet<>();
        for (long spot : visit.dug) if (ground.lies(spot) != Lies.PLOT) gone.add(spot);
        for (long spot : gone) {
            // Under a quarter with the dirt back in the hole is a slip: hoed again, same crop.
            if (4 * gone.size() < bed && ground.lies(spot) == Lies.BARE_SOIL) continue;
            notes.leaveAlone(spot);
            changed.add(spot);
        }
        visit.cuts.keySet().removeIf(notes::leftAlone);
        if (2 * gone.size() >= bed) {
            // The field is taken away: what was cut on the way and not sown again stays bare.
            Map<Long, String> crops = new HashMap<>(visit.bed);
            crops.values().removeIf(crop -> crop == null);
            if (!crops.isEmpty()) notes.remember(new CropNotes.TakenAway(now, crops));
            for (long spot : visit.cuts.keySet()) if (ground.stands(spot) == null && !hoedAgain(visit, spot, ground)) leaveEmpty(spot, changed);
        } else if (!visit.cuts.isEmpty()) {
            judgeCuts(visit, bed, ground, changed);
        }
    }

    private void judgeCuts(Visit visit, int bed, Ground ground, Set<Long> changed) {
        int ripe = 0, same = 0, other = 0;
        for (Map.Entry<Long, Cut> cut : visit.cuts.entrySet()) {
            if (cut.getValue().ripe()) ripe++;
            String now = visit.planted.get(cut.getKey());
            if (now != null && now.equals(cut.getValue().crop())) same++;
            else if (now != null) other++;
        }
        int cuts = visit.cuts.size();
        if (other >= 2 && other > same) {
            // Another plant instead: what was only emptied follows the nearest of the new ones.
            for (long spot : visit.cuts.keySet()) if (ground.stands(spot) == null) {
                notes.forget(spot);
                notes.sown(spot, nearest(visit.planted, spot));
                changed.add(spot);
            }
        } else if (2 * ripe < cuts) {
            // Mostly young: "not this". A few seedlings of the player's own are only a mistake put right.
            boolean cleared = 4 * cuts >= bed;
            for (long spot : visit.cuts.keySet()) if (ground.stands(spot) == null && !hoedAgain(visit, spot, ground)) {
                CropNotes.Note note = notes.get(spot);
                if (cleared || note == null || note.why() != CropNotes.Why.PLANTED) leaveEmpty(spot, changed);
                else {
                    notes.forget(spot);
                    changed.add(spot);
                }
            }
        }
    }

    /** Dug out and hoed anew since the last young plant was pulled out: the player wants this bed to grow, not "leave it bare". */
    private static boolean hoedAgain(Visit visit, long spot, Ground ground) {
        return visit.dug.contains(spot) && ground.lies(spot) == Lies.PLOT;
    }

    private void leaveEmpty(long spot, Set<Long> changed) {
        notes.leaveEmpty(spot);
        changed.add(spot);
    }

    private static String nearest(Map<Long, String> plants, long spot) {
        String crop = null;
        long best = Long.MAX_VALUE;
        for (Map.Entry<Long, String> plant : plants.entrySet()) {
            long x = FarmSoilMemory.x(plant.getKey()) - FarmSoilMemory.x(spot), z = FarmSoilMemory.z(plant.getKey()) - FarmSoilMemory.z(spot);
            if (x * x + z * z >= best) continue;
            best = x * x + z * z;
            crop = plant.getValue();
        }
        return crop;
    }

    boolean isEmpty() {
        return visits.isEmpty();
    }

    /** How many beds a player is busy in. */
    int size() {
        return visits.size();
    }

    void clear() {
        visits.clear();
        notes.hold(List.of());
    }
}
