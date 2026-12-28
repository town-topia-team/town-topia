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

/**
 * One discovered farm: the connected agricultural tiles that anchor it and the
 * latest classification of every tile around them.
 *
 * <p>{@link FarmerManager} creates sites during discovery and owns their
 * active jobs; {@link FarmSiteSurvey#refreshSite} re-reads the world and
 * refills the tile sets in place.
 */
final class FarmSite {
    final UUID id;
    /** What belongs on each plot of the whole village, and why. */
    final CropNotes notes;
    /** True only for a recognisable non-cane crop field. */
    boolean cropField;
    final Set<BlockPos> anchors = new LinkedHashSet<>();
    final Set<BlockPos> water = new LinkedHashSet<>();
    final Set<BlockPos> hydration = new LinkedHashSet<>();
    final Set<BlockPos> tillable = new LinkedHashSet<>();
    final Set<BlockPos> tilled = new LinkedHashSet<>();
    final Set<BlockPos> planted = new LinkedHashSet<>();
    final Set<BlockPos> mature = new LinkedHashSet<>();
    final Set<BlockPos> blocked = new LinkedHashSet<>();
    final Set<BlockPos> fruits = new LinkedHashSet<>();
    /** The melons and pumpkins the last redraw saw near the field, before a check drops those no stem grew. */
    final List<BlockPos> fruitsSeen = new ArrayList<>();
    /** Base tile of a stacked (near-water-planted) crop, e.g. sugar cane. */
    final Map<BlockPos, CropDefinition> stackBases = new LinkedHashMap<>();
    /** Empty tiles where a stacked crop could be planted, and which definition applies. */
    final Map<BlockPos, CropDefinition> stackPlantable = new LinkedHashMap<>();
    final Set<BlockPos> everFarmland = new LinkedHashSet<>();
    /** Stem tile (live or planned, tilled or not) to the empty tile its fruit grows into. */
    final Map<BlockPos, BlockPos> fruitSpaces = new LinkedHashMap<>();
    /** Untilled soil beside pumpkin/melon stems that has no stem partner and must stay soil. */
    final Set<BlockPos> heldSoil = new LinkedHashSet<>();
    final Map<BlockPos, CropDefinition> inferredCrop = new HashMap<>();
    /** The crop for new ground that touches no plot, where the player's pattern reaches that far. */
    final Map<BlockPos, CropDefinition> farCrop = new HashMap<>();
    /** Plots and soil the player's pattern keeps free for the fruit of the melon or pumpkin row beside them. */
    final Set<BlockPos> freeRows = new HashSet<>();
    /** What belongs on each plot, as the last check worked it out; null when every plot had a crop of its own. */
    @Nullable PlotPlan plan;
    /** Whether a hoed plot has no crop and nothing in the field says which: the village chooses one. */
    boolean blank;
    /** Ground a player seems to come back for. Nobody hoes or sows it until {@link #lookAgainAt}. */
    final Set<BlockPos> waiting = new HashSet<>();
    long lookAgainAt = Long.MAX_VALUE;
    /**
     * The field crop last seen growing on each farmland tile. A harvested tile
     * is replanted with this, whatever its neighbours hold, so alternating
     * rows and mixed beds stay as the player laid them out. Kept while the
     * soil lies there as bare dirt ({@link FarmerPlanning#keepsItsCrop}), and
     * saved. Stems are not in it: the fruit-slot plan looks after those.
     */
    final Map<BlockPos, CropDefinition> lastGrown = new HashMap<>();
    /** What grows here most ({@link NewGround#mainCrop}); null for a field that never grew a crop. */
    @Nullable CropDefinition mainCrop;
    final Map<UUID, FarmerManager.Job> activeJobs = new LinkedHashMap<>();
    long lastScan;
    long lastValidation;
    long lastActivity;

    private Box box = Box.NOWHERE;
    private int boxedAnchors;

    FarmSite(UUID id, CropNotes notes) {
        this.id = id;
        this.notes = notes;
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

    /** The box around the anchors. They only change when the field is made, or taken over whole by {@link #seenAgain}. */
    Box box() {
        if (boxedAnchors != anchors.size()) {
            box = Box.around(anchors);
            boxedAnchors = anchors.size();
        }
        return box;
    }

    /**
     * A redraw found this field again with the same ground, water and fruit: it goes on as it is. The positions are
     * taken over in the order they came this time, as a field made anew would have them.
     */
    void seenAgain(Set<BlockPos> ground, Set<BlockPos> water, long now) {
        anchors.clear();
        anchors.addAll(ground);
        this.water.clear();
        this.water.addAll(water);
        activeJobs.clear();
        lastScan = now;
    }

    /** Whether {@code tile} must not be tilled or planted: kept for pumpkin/melon fruit, or a player wants it empty. */
    boolean staysEmpty(BlockPos tile) {
        return heldSoil.contains(tile) || waiting.contains(tile) || notes.staysEmpty(tile.asLong())
                || fruitSpaces.containsValue(tile);
    }

    /** What belongs on {@code tile} has changed: only its note counts now, not what grew there. */
    void forget(BlockPos tile) {
        lastGrown.remove(tile);
        inferredCrop.remove(tile);
    }

    /**
     * Whether a crop may be put on {@code tile}: water reaches it, or one grew there before. A player's row often runs
     * past its water; the farmers cut that part like any other, so they sow it again too. New ground is never dry.
     */
    boolean canBeSown(BlockPos tile) {
        return hydration.contains(tile) || lastGrown.containsKey(tile);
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
