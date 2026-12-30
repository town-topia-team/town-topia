package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * One discovered farm: the connected agricultural tiles that anchor it and the
 * latest classification of every tile around them.
 *
 * <p>{@link FarmerManager} creates sites during discovery and owns their
 * active jobs; {@link FarmSiteSurvey.Look} re-reads the world, some of it
 * each tick, and hands over the new tile sets all at once.
 */
final class FarmSite {
    final UUID id;
    /** What belongs on each plot of the whole village, and why. */
    final CropNotes notes;
    /** The same for sugar cane and nether wart, which need no farmland ({@link FarmerManager#plantNotes}). */
    final CropNotes plantNotes;
    /** True only for a recognisable non-cane crop field. */
    boolean cropField;
    final Set<BlockPos> anchors;
    final Set<BlockPos> water;
    // From here to farCrop: what the last check found. Whole new sets take their place with the next one (takeOver), so
    // never keep one of them for longer than a tick.
    Set<BlockPos> hydration = new LinkedHashSet<>();
    Set<BlockPos> tillable = new LinkedHashSet<>();
    Set<BlockPos> tilled = new LinkedHashSet<>();
    Set<BlockPos> planted = new LinkedHashSet<>();
    Set<BlockPos> mature = new LinkedHashSet<>();
    Set<BlockPos> blocked = new LinkedHashSet<>();
    Set<BlockPos> fruits = new LinkedHashSet<>();
    /** The melons and pumpkins the last redraw saw near the field, before a check drops those no stem grew. */
    final List<BlockPos> fruitsSeen = new ArrayList<>();
    /** Base tile of a stacked (near-water-planted) crop, e.g. sugar cane. */
    Map<BlockPos, CropDefinition> stackBases = new LinkedHashMap<>();
    /** Empty tiles a stacked crop belongs on: with the last cane gone they are all that is left of its row. */
    Set<BlockPos> stackNoted = new LinkedHashSet<>();
    /** Empty tiles where a stacked crop could be planted, and which definition applies. */
    Map<BlockPos, CropDefinition> stackPlantable = new LinkedHashMap<>();
    final Set<BlockPos> everFarmland;
    /** Stem tile (live or planned, tilled or not) to the empty tile its fruit grows into. */
    Map<BlockPos, BlockPos> fruitSpaces = new LinkedHashMap<>();
    /** Untilled soil beside pumpkin/melon stems that has no stem partner and must stay soil. */
    Set<BlockPos> heldSoil = new LinkedHashSet<>();
    /** Bare plots the player shut in behind something standing, or that are a floor now: his, no longer the field's. */
    Set<BlockPos> walledOff = new HashSet<>();
    Map<BlockPos, CropDefinition> inferredCrop = new HashMap<>();
    /** The crop for new ground that touches no plot, where the player's pattern reaches that far. */
    Map<BlockPos, CropDefinition> farCrop = new HashMap<>();
    /** Plots and soil the player's pattern keeps free for the fruit of the melon or pumpkin row beside them. */
    Set<BlockPos> freeRows = new HashSet<>();
    /** What belongs on each plot, as the last check worked it out; null when every plot had a crop of its own. */
    @Nullable PlotPlan plan;
    /** Whether a hoed plot has no crop and nothing in the field says which: the village chooses one. */
    boolean blank;
    /** Ground a player seems to come back for. Nobody hoes or sows it until {@link #lookAgainAt}. */
    Set<BlockPos> waiting = new HashSet<>();
    long lookAgainAt = Long.MAX_VALUE;
    /** The last check could not see all of it: some of its chunks were not loaded. */
    boolean partlyUnread;
    /** Never read, or it only now became a field: farmers who found no work ask again once it has been. */
    boolean unknown;
    /** Drawn on other ground since the last check: jobs that are not in it any more go once it has been read. */
    boolean redrawn;
    /**
     * The field crop last seen growing on each farmland tile. A harvested tile
     * is replanted with this, whatever its neighbours hold, so alternating
     * rows and mixed beds stay as the player laid them out. Kept while the
     * soil lies there as bare dirt ({@link FarmerPlanning#keepsItsCrop}), and
     * saved. Stems are not in it: the fruit-slot plan looks after those.
     */
    final Map<BlockPos, CropDefinition> lastGrown;
    /** What grows here most ({@link NewGround#mainCrop}); null for a field that never grew a crop. */
    @Nullable CropDefinition mainCrop;
    final Map<UUID, FarmerManager.Job> activeJobs = new LinkedHashMap<>();
    long lastScan;
    long lastValidation;
    long lastActivity;

    @Nullable private PlotWork<BlockPos, CropDefinition> work;
    private long workListedAt;

    private Box box = Box.NOWHERE;
    private int boxedAnchors;

    FarmSite(UUID id, CropNotes notes, CropNotes plantNotes) {
        this.id = id;
        this.notes = notes;
        this.plantNotes = plantNotes;
        anchors = new LinkedHashSet<>();
        water = new LinkedHashSet<>();
        everFarmland = new LinkedHashSet<>();
        lastGrown = new HashMap<>();
    }

    /**
     * An empty sheet for the next check of {@code field}: the same ground and the same memory of it, the rest still to
     * be found. What the check learns about the ground itself ({@link #everFarmland}, {@link #lastGrown}, the notes)
     * counts at once; the rest does with {@link #takeOver}.
     */
    private FarmSite(FarmSite field) {
        id = field.id;
        notes = field.notes;
        plantNotes = field.plantNotes;
        cropField = field.cropField;
        anchors = field.anchors;
        water = field.water;
        everFarmland = field.everFarmland;
        lastGrown = field.lastGrown;
        fruits.addAll(field.fruitsSeen);
        plan = field.plan;
    }

    FarmSite sheet() {
        return new FarmSite(this);
    }

    /** A check is through: from now on what it found counts. */
    void takeOver(FarmSite sheet) {
        hydration = sheet.hydration;
        tillable = sheet.tillable;
        tilled = sheet.tilled;
        planted = sheet.planted;
        mature = sheet.mature;
        blocked = sheet.blocked;
        fruits = sheet.fruits;
        stackBases = sheet.stackBases;
        stackNoted = sheet.stackNoted;
        stackPlantable = sheet.stackPlantable;
        fruitSpaces = sheet.fruitSpaces;
        heldSoil = sheet.heldSoil;
        walledOff = sheet.walledOff;
        inferredCrop = sheet.inferredCrop;
        farCrop = sheet.farCrop;
        freeRows = sheet.freeRows;
        waiting = sheet.waiting;
        plan = sheet.plan;
        blank = sheet.blank;
        mainCrop = sheet.mainCrop;
        lookAgainAt = sheet.lookAgainAt;
        partlyUnread = sheet.partlyUnread;
        workChanged();
    }

    /**
     * The plots that wait for a farmer, listed anew for every tick somebody asks in: notes and waits change without this
     * field being told. A change within the tick calls {@link #workChanged}.
     */
    PlotWork<BlockPos, CropDefinition> work(long now, BiPredicate<BlockPos, CropDefinition> room) {
        if (work != null && workListedAt == now) return work;
        PlotWork<BlockPos, CropDefinition> list = new PlotWork<>(room);
        Set<BlockPos> keptForFruit = new HashSet<>(fruitSpaces.values());
        for (BlockPos tile : tilled) {
            if (!keptForFruit.contains(tile) && canBeSown(tile) && !isLeftAlone(tile)) {
                list.add(PlotWork.Kind.SOW, tile, inferredCrop.get(tile));
            }
        }
        for (BlockPos tile : tillable) {
            if (!keptForFruit.contains(tile) && canBeSown(tile) && !isLeftAlone(tile)) {
                list.add(everFarmland.contains(tile) ? PlotWork.Kind.HOE_AGAIN : PlotWork.Kind.HOE_NEW, tile, cropFor(tile));
            }
        }
        work = list;
        workListedAt = now;
        return list;
    }

    void workChanged() {
        work = null;
    }

    /** The box around some positions: a quick "nowhere near" before any of them is looked at. */
    record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        static final Box NOWHERE = new Box(1, 1, 1, 0, 0, 0);

        static Box around(Collection<BlockPos> positions) {
            if (positions.isEmpty()) return NOWHERE;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos pos : positions) {
                minX = Math.min(minX, pos.getX());
                minY = Math.min(minY, pos.getY());
                minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX());
                maxY = Math.max(maxY, pos.getY());
                maxZ = Math.max(maxZ, pos.getZ());
            }
            return new Box(minX, minY, minZ, maxX, maxY, maxZ);
        }

        boolean meets(Box other) {
            return minX <= other.maxX && maxX >= other.minX && minY <= other.maxY && maxY >= other.minY
                    && minZ <= other.maxZ && maxZ >= other.minZ;
        }

        /** Whether {@code pos} lies in the box, or at most this far outside it. */
        boolean reaches(BlockPos pos, int side, int height) {
            return pos.getX() >= minX - side && pos.getX() <= maxX + side && pos.getZ() >= minZ - side
                    && pos.getZ() <= maxZ + side && pos.getY() >= minY - height && pos.getY() <= maxY + height;
        }
    }

    /** The cane of this field, standing or only cut: its row, its water and the bank beside it stay cane's. */
    Set<BlockPos> stackRow() {
        if (stackNoted.isEmpty()) return stackBases.keySet();
        Set<BlockPos> row = new LinkedHashSet<>(stackBases.keySet());
        row.addAll(stackNoted);
        return row;
    }

    /** The box around the anchors. They only change when the field is made, or taken over whole by {@link #drawnAgain}. */
    Box box() {
        if (boxedAnchors != anchors.size()) {
            box = Box.around(anchors);
            boxedAnchors = anchors.size();
        }
        return box;
    }

    /** Whether a redraw found this field just as it was. */
    boolean isStill(Set<BlockPos> ground, Set<BlockPos> itsWater, List<BlockPos> itsFruits, boolean itsCropField) {
        return cropField == itsCropField && anchors.equals(ground) && water.equals(itsWater)
                && fruitsSeen.size() == itsFruits.size() && new HashSet<>(fruitsSeen).containsAll(itsFruits);
    }

    /**
     * A redraw found this field again, on the same ground or with more or less of it: it goes on as it is until its next
     * check. The positions are taken over in the order they came this time, as a field made anew would have them.
     */
    void drawnAgain(Set<BlockPos> ground, Set<BlockPos> itsWater, List<BlockPos> itsFruits, boolean itsCropField, long now) {
        cropField = itsCropField;
        anchors.clear();
        anchors.addAll(ground);
        water.clear();
        water.addAll(itsWater);
        fruitsSeen.clear();
        fruitsSeen.addAll(itsFruits);
        boxedAnchors = -1;
        activeJobs.clear();
        lastScan = now;
    }

    /** What a field cut off from {@code other} remembers of it; the first check drops what lies in the other half. */
    void remember(FarmSite other) {
        everFarmland.addAll(other.everFarmland);
        fruitSpaces.putAll(other.fruitSpaces);
        inferredCrop.putAll(other.inferredCrop);
        lastGrown.putAll(other.lastGrown);
        lastActivity = other.lastActivity;
    }

    /** Whether {@code tile} must not be tilled or planted: kept for pumpkin/melon fruit, or a player wants it empty. */
    boolean staysEmpty(BlockPos tile) {
        return isLeftAlone(tile) || fruitSpaces.containsValue(tile);
    }

    private boolean isLeftAlone(BlockPos tile) {
        return heldSoil.contains(tile) || waiting.contains(tile) || notes.staysEmpty(tile.asLong());
    }

    /** What belongs on {@code tile} has changed: only its note counts now, not what grew there. */
    void forget(BlockPos tile) {
        lastGrown.remove(tile);
        inferredCrop.remove(tile);
        workChanged();
    }

    /**
     * Whether a crop may be put on {@code tile}: water reaches it, or one grew there before. A player's row often runs
     * past its water; the farmers cut that part like any other, so they sow it again too. New ground is never dry.
     * A melon's plot is known by its note only: without it, a dry one that was trampled was hoed, never sown, went back
     * to dirt and was hoed again.
     */
    boolean canBeSown(BlockPos tile) {
        if (hydration.contains(tile) || lastGrown.containsKey(tile)) return true;
        CropNotes.Note note = notes.get(tile.asLong());
        return note != null && !note.leavesEmpty();
    }

    /** Whether {@code crop} is what the player had on {@code tile}: it goes back there, room for its fruit or not. */
    boolean stoodHere(BlockPos tile, @Nullable CropDefinition crop) {
        return crop != null && notes.stoodHere(tile.asLong(), crop.id().toString());
    }

    /**
     * The crop that belongs on {@code tile}, or null when nothing says so and any may go there. Ground nobody hoed yet
     * with no plot beside it goes on with the player's pattern, else it takes the field's main crop, so a field grows
     * on as what it is.
     */
    @Nullable CropDefinition cropFor(BlockPos tile) {
        CropDefinition own = inferredCrop.get(tile);
        return own != null || !isNewGround(tile) ? own : farCrop.getOrDefault(tile, mainCrop);
    }

    /** Soil the farmers may hoe that was never farmland. */
    boolean isNewGround(BlockPos tile) {
        return tillable.contains(tile) && !everFarmland.contains(tile);
    }

    /** Whether a job on {@code pos} can belong to this field. */
    boolean covers(BlockPos pos) {
        return hydration.contains(pos) || anchors.contains(pos) || lastGrown.containsKey(pos) || fruits.contains(pos)
                || stackBases.containsKey(pos) || stackPlantable.containsKey(pos);
    }
}
