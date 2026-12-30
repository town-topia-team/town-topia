package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.CropNotes.TakenAway;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * A field a player took away and made again somewhere else, or on the same spot, within three days: what grew there is
 * laid on the new bed. A bed counts only when a player hoed all of it in those days and no farmer has harvested there
 * yet; plants of the player in it that do not fit the old field make it a new field.
 *
 * <p>The rules were tried out in {@code tools/field-sim} ({@code Moves}). Game-independent, for plain JUnit tests.
 */
final class MovedFields {
    private MovedFields() {}

    /** Touching plots a player hoed; {@code whole} false when the bed goes on over older ground. */
    private record Bed(Set<Long> plots, boolean whole) {
        /** Big enough to be the whole field made again; a few plots are only the beginning, or a slip. */
        boolean isLike(TakenAway field) {
            return 4 * plots.size() >= field.crops().size();
        }

        /** Whether a farmer cut something here that did not stand here in the old field: it has its crops already. */
        boolean isInUse(TakenAway field, CropNotes notes) {
            for (long spot : plots) {
                CropNotes.Note note = notes.get(spot);
                if (note != null && note.why() == CropNotes.Why.SETTLED && !note.crop().equals(field.crops().get(spot))) return true;
            }
            return false;
        }
    }

    /**
     * @param back whether the field lies on its own spot again: then it has not gone to another bed
     * @param off  how far the bed is from the size of what was dug up
     */
    private record Match(TakenAway field, Bed bed, boolean back, int off) {
        static Match of(TakenAway field, Bed bed, int dug) {
            int again = 0;
            for (long spot : bed.plots) if (field.crops().containsKey(spot)) again++;
            return new Match(field, bed, 4 * again >= 3 * dug, Math.abs(dug - bed.plots.size()));
        }
    }

    /** How many plots of the field a player took away: the others still lie there and were not hoed again. */
    private static int dug(TakenAway field, CropNotes notes, PlayerVisits.Ground ground) {
        int dug = 0;
        for (long spot : field.crops().keySet()) {
            if (notes.hoedAt(spot) != CropNotes.LONG_AGO || ground.lies(spot) != PlayerVisits.Lies.PLOT) dug++;
        }
        return dug;
    }

    /** @return the spots whose note changed */
    static Set<Long> lay(CropNotes notes, PlayerVisits.Ground ground, long now) {
        List<TakenAway> fields = new ArrayList<>(notes.takenAway(now));
        if (fields.isEmpty()) return Set.of();
        List<Bed> beds = new ArrayList<>();
        Set<Long> left = new TreeSet<>(notes.hoed(now));
        while (!left.isEmpty()) {
            Set<Long> plots = new LinkedHashSet<>();
            boolean whole = takeBed(left, plots, notes, ground);
            if (!plots.isEmpty()) beds.add(new Bed(plots, whole));
        }
        Set<Long> changed = new LinkedHashSet<>();
        // A field already laid somewhere stays there, also when the player makes that bed bigger.
        for (TakenAway field : List.copyOf(fields)) {
            if (field.laidOn().isEmpty()) continue;
            fields.remove(field);
            for (Bed bed : beds) {
                if (Collections.disjoint(field.laidOn(), bed.plots)) continue;
                if (bed.isInUse(field, notes)) notes.forget(field);
                else lay(field, bed, notes, changed);
                beds.remove(bed);
                break;
            }
        }
        // The others go back to their own spot, or else where the size fits best, the newest first on a tie.
        Collections.reverse(fields);
        List<Match> matches = new ArrayList<>();
        for (TakenAway field : fields) {
            int dug = dug(field, notes, ground);
            for (Bed bed : beds) if (!bed.isInUse(field, notes)) matches.add(Match.of(field, bed, dug));
        }
        matches.sort(Comparator.comparing((Match match) -> !match.back).thenComparingInt(Match::off));
        while (!matches.isEmpty()) {
            Match match = matches.remove(0);
            if (!lay(match.field, match.bed, notes, changed)) continue;
            matches.removeIf(other -> other.bed == match.bed || other.field == match.field && match.bed.isLike(match.field));
        }
        return changed;
    }

    /** Takes one bed of touching plots a player hoed out of {@code left}; false when it goes on over older ground. */
    private static boolean takeBed(Set<Long> left, Set<Long> bed, CropNotes notes, PlayerVisits.Ground ground) {
        ArrayDeque<Long> next = new ArrayDeque<>();
        long first = left.iterator().next();
        left.remove(first);
        if (ground.lies(first) != PlayerVisits.Lies.PLOT) return false;
        bed.add(first);
        next.add(first);
        boolean whole = true;
        while (!next.isEmpty()) {
            long spot = next.poll();
            for (int around = 0; around < 9; around++) {
                long beside = FarmSoilMemory.key(FarmSoilMemory.x(spot) + around % 3 - 1, FarmSoilMemory.y(spot),
                        FarmSoilMemory.z(spot) + around / 3 - 1);
                if (bed.contains(beside) || ground.lies(beside) != PlayerVisits.Lies.PLOT) continue;
                if (left.remove(beside)) {
                    bed.add(beside);
                    next.add(beside);
                } else if (!notes.hoedByFarmer(beside)) whole = false;
            }
        }
        return whole;
    }

    /** @return whether the bed got something from the field: a part of the field that was never dug up does not */
    private static boolean lay(TakenAway field, Bed bed, CropNotes notes, Set<Long> changed) {
        Map<Long, String> own = new HashMap<>();
        for (long spot : bed.plots) {
            CropNotes.Note note = notes.get(spot);
            if (note != null && note.why() == CropNotes.Why.PLANTED && !note.leavesEmpty()) own.put(spot, note.crop());
        }
        Map<Long, String> laid = fit(field.crops(), bed.plots, own, bed.whole && bed.isLike(field));
        if (laid == null) return false;
        boolean given = false;
        for (long spot : bed.plots) {
            String crop = laid.get(spot);
            CropNotes.Note note = notes.get(spot);
            if (crop != null) {
                if (!notes.moved(spot, crop)) continue;
                changed.add(spot);
                given |= note == null || !crop.equals(note.crop()) || !crop.equals(field.crops().get(spot));
            } else if (note != null && note.why() == CropNotes.Why.MOVED) {
                notes.forget(spot);
                changed.add(spot);
            }
        }
        if (bed.isLike(field) && (given || !field.laidOn().isEmpty())) notes.laid(field, bed.plots);
        return given;
    }

    /**
     * The old crops on the new bed: each on its own spot when it is the same ground, else corner on corner, turned a
     * quarter or shifted up to two blocks where that fits the player's plants better. Null when fewer than 8 in 10 of
     * those fit, or when the bed is neither new as a whole nor the old ground.
     */
    @Nullable
    private static Map<Long, String> fit(Map<Long, String> old, Set<Long> bed, Map<Long, String> own, boolean whole) {
        Map<Long, String> back = new HashMap<>();
        for (Map.Entry<Long, String> plot : old.entrySet()) if (bed.contains(plot.getKey())) back.put(plot.getKey(), plot.getValue());
        boolean stays = 2 * back.size() >= bed.size();
        if (!whole && !stays) return null;
        Box from = Box.around(old.keySet()), to = Box.around(bed);
        // In doubt the rows run as they did: turned only when the new bed has that shape, or the plants say so.
        boolean turnedShape = 2 * (Math.abs(to.width - from.depth) + Math.abs(to.depth - from.width))
                < Math.abs(to.width - from.width) + Math.abs(to.depth - from.depth);
        int height = FarmSoilMemory.y(bed.iterator().next());
        Map<Long, String> best = null;
        double most = -1;
        for (int turned = 0; turned < 2; turned++) for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) {
            boolean same = stays && turned + dx + dz == 0;
            if (!whole && !same) continue;
            Map<Long, String> laid = same ? back : new HashMap<>();
            if (!same) for (Map.Entry<Long, String> plot : old.entrySet()) {
                int x = FarmSoilMemory.x(plot.getKey()) - from.x, z = FarmSoilMemory.z(plot.getKey()) - from.z;
                long spot = FarmSoilMemory.key(to.x - dx + (turned == 0 ? x : z), height, to.z - dz + (turned == 0 ? z : x));
                if (bed.contains(spot)) laid.put(spot, plot.getValue());
            }
            int asked = 0, right = 0;
            for (Map.Entry<Long, String> plant : own.entrySet()) {
                String crop = laid.get(plant.getKey());
                if (crop == null) continue;
                asked++;
                if (crop.equals(plant.getValue())) right++;
            }
            if (!own.isEmpty() && (asked == 0 || right < .8 * asked)) continue;
            double score = (asked == 0 ? 1 : (double) right / asked) + (same ? .5 : 0)
                    + (turned == 1 == turnedShape ? .2 : 0) - .01 * (dx + dz);
            if (score > most) {
                most = score;
                best = laid;
            }
        }
        return best;
    }

    private record Box(int x, int z, int width, int depth) {
        static Box around(Collection<Long> spots) {
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (long spot : spots) {
                minX = Math.min(minX, FarmSoilMemory.x(spot));
                maxX = Math.max(maxX, FarmSoilMemory.x(spot));
                minZ = Math.min(minZ, FarmSoilMemory.z(spot));
                maxZ = Math.max(maxZ, FarmSoilMemory.z(spot));
            }
            return new Box(minX, minZ, maxX - minX + 1, maxZ - minZ + 1);
        }
    }
}
