package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What belongs on each plot of the village's fields, and why. What stands there now is read from the world; this is
 * only what no look at the world can tell. Saved with the village. Crops are kept by id, so a data pack loaded again
 * changes nothing. Spots are the block the crop stands in, packed like the game's own {@code BlockPos.asLong}.
 * Game-independent, for plain JUnit tests.
 */
final class CropNotes {
    /** Saved by number: add new ones at the end. */
    enum Why {
        /** A player planted it, or pulled the farmers' plant out. */
        PLANTED,
        /** A farmer filled it in. */
        GUESS,
        /** Filled in by a farmer, harvested once since, and nobody objected. */
        SETTLED,
        /** It stood there when the notes began, or came without a player's hand. */
        FOUND,
        /** It grew on this place of a field a player has moved here ({@link MovedFields}). */
        MOVED
    }

    /**
     * @param crop the crop's id; null: nothing goes here until a player plants something
     * @param side the side of a melon or pumpkin stem its fruit grows on (the game's number, 0 to 3), or {@link #NO_SIDE}
     */
    record Note(@Nullable String crop, Why why, int side) {
        boolean leavesEmpty() {
            return crop == null;
        }
    }

    /**
     * A field a player took away, and what grew where. Remembered for {@link #REMEMBERED_TICKS}.
     *
     * @param laidOn the plots of the new bed that got its crops, so that no second bed does; none so far: empty
     */
    record TakenAway(long at, Map<Long, String> crops, Set<Long> laidOn) {
        TakenAway(long at, Map<Long, String> crops) {
            this(at, crops, Set.of());
        }
    }

    static final int NO_SIDE = -1;
    /** Three days of the game. */
    static final long REMEMBERED_TICKS = 72_000;
    /** When no player hoed a spot in the last three days. */
    static final long LONG_AGO = Long.MIN_VALUE;

    private final Map<Long, Note> notes = new HashMap<>();
    /** The visit in which a player hoed each spot, by its first tick. Remembered as long as a field taken away. */
    private final Map<Long, Long> hoed = new HashMap<>();
    /** The crop the village chose for a field nobody planted. Not saved: once sown, the notes say it. */
    private final Map<Long, String> chosen = new HashMap<>();
    /** New ground the farmers hoed, until a player hoes or plants there. */
    private final Set<Long> farmersOwn = new HashSet<>();
    /** Where players are busy right now. Not saved. */
    final PlayersAtWork atWork = new PlayersAtWork();
    /** The tick the last morning began, as far as it was seen. Not saved. */
    long morning = LONG_AGO;
    /** Ground a player took out of a field: nobody hoes it until a player does. */
    private final Set<Long> leftAlone = new HashSet<>();
    /** Spots a player is still busy with ({@link PlayerVisits}). Not saved. */
    private final Set<Long> onHold = new HashSet<>();
    private final List<TakenAway> takenAway = new ArrayList<>();

    @Nullable
    Note get(long spot) {
        return notes.get(spot);
    }

    int size() {
        return notes.size();
    }

    /** A player put this crop here: it belongs here, whatever was written before. */
    void planted(long spot, String crop) {
        isFarmland(spot);
        farmersOwn.remove(spot);
        notes.put(spot, new Note(crop, Why.PLANTED, NO_SIDE));
    }

    /** A farmer sowed it. What is known already stays. */
    void sown(long spot, String crop) {
        notes.putIfAbsent(spot, new Note(crop, Why.GUESS, NO_SIDE));
    }

    /** It stands here and nothing says why. What is known already stays. */
    void found(long spot, String crop) {
        notes.putIfAbsent(spot, new Note(crop, Why.FOUND, NO_SIDE));
    }

    void harvested(long spot, String crop) {
        harvested(spot, crop, null);
    }

    /**
     * A farmer cut it ripe: a guess nobody objected to counts from now on.
     *
     * @param planned what the field's plan says about this spot today, or null: a guess follows the plants a player has
     *                put beside it since
     */
    void harvested(long spot, String crop, @Nullable String planned) {
        found(spot, crop);
        Note note = notes.get(spot);
        if (note.why() != Why.GUESS && note.why() != Why.MOVED || !crop.equals(note.crop())) return;
        boolean follows = note.why() == Why.GUESS && planned != null && !planned.equals(crop);
        notes.put(spot, new Note(follows ? planned : crop, Why.SETTLED, follows ? NO_SIDE : note.side()));
    }

    /** What grew here in the field a player has moved. A plant of the player's own stays, and so does a plot left empty. */
    boolean moved(long spot, String crop) {
        Note note = notes.get(spot);
        if (note != null && (note.why() == Why.PLANTED
                || (note.why() == Why.MOVED || note.why() == Why.SETTLED) && crop.equals(note.crop()))) return false;
        notes.put(spot, new Note(crop, Why.MOVED, NO_SIDE));
        return true;
    }

    /** One crop for a field nobody has planted anything in. */
    void choose(Collection<Long> spots, String crop) {
        for (long spot : spots) chosen.put(spot, crop);
    }

    @Nullable
    String chosen(long spot) {
        return chosen.get(spot);
    }

    /** The side its fruit grows on; only for spots with a crop. */
    void freeSide(long spot, int side) {
        Note note = notes.get(spot);
        if (note != null && !note.leavesEmpty() && note.side() != side) notes.put(spot, new Note(note.crop(), note.why(), side));
    }

    void forget(long spot) {
        notes.remove(spot);
    }

    void putBack(long spot, @Nullable Note note) {
        if (note == null) notes.remove(spot);
        else notes.put(spot, note);
    }

    /** Pulled out by a player: empty until a player plants here. */
    void leaveEmpty(long spot) {
        notes.put(spot, new Note(null, Why.PLANTED, NO_SIDE));
    }

    /** Taken out of its field by a player: not hoed again until a player does. */
    void leaveAlone(long spot) {
        notes.remove(spot);
        hoed.remove(spot);
        chosen.remove(spot);
        farmersOwn.remove(spot);
        leftAlone.add(spot);
    }

    /** A player hoed here in the visit that began at tick {@code visit}: the spot is the farmers' again. */
    void playerHoed(long spot, long visit) {
        isFarmland(spot);
        hoed.put(spot, visit);
        chosen.remove(spot);
        farmersOwn.remove(spot);
        Note note = notes.get(spot);
        if (note != null && note.leavesEmpty()) notes.remove(spot);
    }

    /** A farmer made new ground here: the field grows, but its shape is still the player's. */
    void farmerHoed(long spot) {
        farmersOwn.add(spot);
    }

    boolean hoedByFarmer(long spot) {
        return farmersOwn.contains(spot);
    }

    /** The first tick of the visit in which a player hoed this spot, or {@link #LONG_AGO}. */
    long hoedAt(long spot) {
        return hoed.getOrDefault(spot, LONG_AGO);
    }

    /** Every spot a player hoed in the last three days. */
    Set<Long> hoed(long now) {
        hoed.values().removeIf(at -> now - at > REMEMBERED_TICKS);
        return hoed.keySet();
    }

    /** Farmland lies here, whoever made it: there is nothing to leave alone any more. */
    void isFarmland(long spot) {
        if (leftAlone.isEmpty()) return;
        leftAlone.remove(spot);
        leftAlone.remove(above(spot));
    }

    /** Also the bottom of the hole when the player dug the ground out and left it open. */
    boolean leftAlone(long spot) {
        return !leftAlone.isEmpty() && (leftAlone.contains(spot) || leftAlone.contains(above(spot)));
    }

    private static long above(long spot) {
        return FarmSoilMemory.key(FarmSoilMemory.x(spot), FarmSoilMemory.y(spot) + 1, FarmSoilMemory.z(spot));
    }

    /** Whether farmers must neither hoe nor sow here. */
    boolean staysEmpty(long spot) {
        Note note = notes.get(spot);
        return note != null && note.leavesEmpty() || leftAlone(spot) || onHold.contains(spot) || atWork.isBusy(spot);
    }

    /** Whether this crop stood here by a player's hand, or before the farmers came: not an idea of theirs. */
    boolean stoodHere(long spot, String crop) {
        return stoodHere(spot) && crop.equals(notes.get(spot).crop());
    }

    /** The same for any crop. */
    boolean stoodHere(long spot) {
        Note note = notes.get(spot);
        return note != null && !note.leavesEmpty() && (note.why() == Why.PLANTED || note.why() == Why.FOUND);
    }

    /** How well a spot suits the fruit of a stem beside it: another plant has its place on {@code LAST} and {@code NONE}. */
    enum Room { FREE, LAST, NONE }

    Room roomForFruit(long spot) {
        Note note = notes.get(spot);
        if (note == null || note.leavesEmpty() || note.why() == Why.GUESS) return Room.FREE;
        return note.why() == Why.PLANTED ? Room.NONE : Room.LAST;
    }

    /** These spots and no others are the ones a player is busy with. */
    void hold(Collection<Long> spots) {
        onHold.clear();
        onHold.addAll(spots);
    }

    void holdToo(long spot) {
        onHold.add(spot);
    }

    /** The spots a player is busy with now. A copy. */
    Set<Long> held() {
        return Set.copyOf(onHold);
    }

    /** The spots of this chunk that a crop belongs on, standing there or not. */
    List<Long> cropsIn(int chunkX, int chunkZ) {
        List<Long> spots = new ArrayList<>();
        notes.forEach((spot, note) -> {
            if (!note.leavesEmpty() && FarmSoilMemory.x(spot) >> 4 == chunkX && FarmSoilMemory.z(spot) >> 4 == chunkZ) spots.add(spot);
        });
        return spots;
    }

    void remember(TakenAway field) {
        takenAway.removeIf(old -> field.at() - old.at() > REMEMBERED_TICKS);
        takenAway.add(field);
    }

    /** The crops of this field have been laid on a new bed. */
    void laid(TakenAway field, Set<Long> on) {
        takenAway.replaceAll(old -> old == field ? new TakenAway(field.at(), field.crops(), Set.copyOf(on)) : old);
    }

    void forget(TakenAway field) {
        takenAway.removeIf(old -> old == field);
    }

    /** The fields taken away in the last three days, the oldest first. */
    List<TakenAway> takenAway(long now) {
        return takenAway.stream().filter(field -> now - field.at() <= REMEMBERED_TICKS).toList();
    }

    void clear() {
        notes.clear();
        hoed.clear();
        chosen.clear();
        farmersOwn.clear();
        atWork.clear();
        morning = LONG_AGO;
        leftAlone.clear();
        onHold.clear();
        takenAway.clear();
    }

    /**
     * What goes into the save. The note of {@code spots[i]} is {@code says[i]}: three bits for the reason, three for
     * the side (0 = none), and above them the crop's place in {@code crops}, counted from 1 (0 = left empty).
     * {@code hoed[i]} was hoed by a player in the visit that began at {@code hoedAt[i]}, {@code farmersOwn} by farmers.
     */
    record Saved(List<String> crops, long[] spots, int[] says, long[] leftAlone, List<TakenAway> takenAway,
                 long[] hoed, long[] hoedAt, long[] farmersOwn) {}

    Saved save() {
        Map<String, Integer> places = new LinkedHashMap<>();
        long[] spots = new long[notes.size()];
        int[] says = new int[spots.length];
        int next = 0;
        for (Map.Entry<Long, Note> entry : notes.entrySet()) {
            Note note = entry.getValue();
            int crop = note.leavesEmpty() ? 0 : places.computeIfAbsent(note.crop(), any -> places.size() + 1);
            spots[next] = entry.getKey();
            says[next++] = crop << 6 | note.side() + 1 << 3 | note.why().ordinal();
        }
        long[] hoedSpots = hoed.keySet().stream().mapToLong(Long::longValue).toArray(), hoedAt = new long[hoedSpots.length];
        for (int i = 0; i < hoedSpots.length; i++) hoedAt[i] = hoed.get(hoedSpots[i]);
        return new Saved(List.copyOf(places.keySet()), spots, says,
                leftAlone.stream().mapToLong(Long::longValue).toArray(), List.copyOf(takenAway), hoedSpots, hoedAt,
                farmersOwn.stream().mapToLong(Long::longValue).toArray());
    }

    /** How many spots there are of each kind, for the test kit. */
    Map<String, Integer> count() {
        Map<String, Integer> counts = new TreeMap<>();
        for (Note note : notes.values()) counts.merge(note.leavesEmpty() ? "EMPTY" : note.why().name(), 1, Integer::sum);
        counts.put("LEFT_ALONE", leftAlone.size());
        counts.put("HOED", hoed.size());
        counts.put("ON_HOLD", onHold.size());
        return counts;
    }

    /** Takes over a save; whatever in it makes no sense is left out. */
    void load(Saved saved) {
        clear();
        for (int i = 0; i < Math.min(saved.spots().length, saved.says().length); i++) {
            int says = saved.says()[i], crop = says >> 6, side = (says >> 3 & 7) - 1, why = says & 7;
            if (says < 0 || crop > saved.crops().size() || side > 3 || why >= Why.values().length) continue;
            notes.put(saved.spots()[i], new Note(crop == 0 ? null : saved.crops().get(crop - 1), Why.values()[why], side));
        }
        for (long spot : saved.leftAlone()) leftAlone.add(spot);
        takenAway.addAll(saved.takenAway());
        for (int i = 0; i < Math.min(saved.hoed().length, saved.hoedAt().length); i++) hoed.put(saved.hoed()[i], saved.hoedAt()[i]);
        for (long spot : saved.farmersOwn()) farmersOwn.add(spot);
    }
}
