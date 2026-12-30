package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.PlayerVisits.Lies;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wart and cane on their own notes: one crop, on ground that is only a plot where a plant stands or a note says so
 * ({@code FarmerManager.plantGround}). A bed of ten in a row on a long beach.
 */
class PlantVisitsTest {
    private static final String CANE = "cane";
    private static final int ROW = 10;

    private final CropNotes notes = new CropNotes();
    private final PlayerVisits visits = new PlayerVisits(notes);
    private final Map<Long, String> stands = new HashMap<>();
    /** Ground that is gone. */
    private final Map<Long, Lies> holes = new HashMap<>();
    private long now = 5_000;

    private final PlayerVisits.Ground beach = new PlayerVisits.Ground() {
        @Override
        public Lies lies(long spot) {
            if (holes.containsKey(spot)) return holes.get(spot);
            return stands.containsKey(spot) || notes.get(spot) != null ? Lies.PLOT : Lies.OTHER;
        }

        @Override
        public String stands(long spot) {
            return stands.get(spot);
        }
    };

    private static long at(int x) {
        return FarmSoilMemory.key(x, 64, 0);
    }

    @BeforeEach
    void row() {
        for (int x = 0; x < ROW; x++) {
            stands.put(at(x), CANE);
            notes.found(at(x), CANE);
        }
    }

    private void cut(int x, boolean ripe) {
        visits.cut(at(x), CANE, ripe, beach, now);
        stands.remove(at(x));
    }

    private Set<Long> done() {
        now += PlayerVisits.QUIET_TICKS;
        Set<Long> changed = visits.judge(beach, now, false);
        assertTrue(visits.isEmpty());
        return changed;
    }

    private long kept() {
        return notes.cropsIn(0, 0).size();
    }

    @Test
    void harvestingEveryLastOneKeepsTheWholeBed() {
        for (int x = 0; x < ROW; x++) cut(x, true);
        assertTrue(notes.staysEmpty(at(3)), "nothing goes in while the player is busy");
        assertTrue(done().isEmpty());
        assertEquals(ROW, kept());
        assertFalse(notes.staysEmpty(at(3)));
    }

    @Test
    void pullingItAllOutYoungMeansNotThis() {
        for (int x = 0; x < ROW; x++) cut(x, false);
        assertEquals(ROW, done().size());
        assertEquals(0, kept());
        assertTrue(notes.staysEmpty(at(3)));
    }

    @Test
    void aCaneCutFromTheTopDownIsAHarvest() {
        for (int x = 0; x < ROW; x++) {
            // The upper piece first: the base still stands. Then the base, one high by now.
            visits.cut(at(x), CANE, true, beach, now);
            cut(x, false);
        }
        assertTrue(done().isEmpty());
        assertEquals(ROW, kept());
    }

    @Test
    void onlyTheTopsCutChangesNothing() {
        for (int x = 0; x < ROW; x++) visits.cut(at(x), CANE, true, beach, now);
        assertTrue(done().isEmpty());
        assertEquals(ROW, kept());
    }

    @Test
    void theBedEndsWhereNothingGrows() {
        // A quarter of the ten, not of the whole beach.
        for (int x = 0; x < 3; x++) cut(x, false);
        done();
        assertTrue(notes.staysEmpty(at(0)));
        assertEquals(ROW - 3, kept());
    }

    @Test
    void theGroundDugAwayIsLeftAloneUntilThePlayerPlantsThereAgain() {
        for (int x = 0; x < ROW; x++) {
            visits.tookGround(at(x), beach, now);
            stands.remove(at(x));
            holes.put(at(x), Lies.OTHER);
        }
        done();
        assertEquals(0, kept());
        assertTrue(notes.leftAlone(at(4)));
        holes.clear();
        notes.planted(at(4), CANE);
        assertFalse(notes.staysEmpty(at(4)));
    }

    @Test
    void theGroundPutBackInTimeCountsAsNeverTaken() {
        visits.tookGround(at(2), beach, now);
        stands.remove(at(2));
        done();
        assertEquals(ROW, kept());
        assertFalse(notes.staysEmpty(at(2)));
    }

    @Test
    void theNotesOfOneChunkAreFoundWithoutTheEmptyOnes() {
        CropNotes some = new CropNotes();
        some.found(FarmSoilMemory.key(-1, 64, 5), CANE);
        some.found(FarmSoilMemory.key(0, 70, 15), CANE);
        some.found(FarmSoilMemory.key(15, 64, 0), CANE);
        some.found(FarmSoilMemory.key(16, 64, 0), CANE);
        some.leaveEmpty(FarmSoilMemory.key(5, 64, 5));
        assertEquals(Set.of(FarmSoilMemory.key(0, 70, 15), FarmSoilMemory.key(15, 64, 0)), Set.copyOf(some.cropsIn(0, 0)));
        assertEquals(List.of(FarmSoilMemory.key(-1, 64, 5)), some.cropsIn(-1, 0));
    }

    @Test
    void whoIsHeldCanBeAsked() {
        cut(0, true);
        cut(1, true);
        assertEquals(Set.of(at(0), at(1)), notes.held());
        done();
        assertEquals(Set.of(), notes.held());
        assertNull(stands.get(at(0)));
    }
}
