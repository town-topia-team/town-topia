package com.alex.test.village.brain;

import com.alex.test.village.brain.WakeTimes.Kind;
import com.alex.test.village.villagers.core.Profession;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WakeTimes#kindOf} goes by the name of the job, so that {@code WakeTimes} needs no game
 * types. This holds those names against the game's own list of jobs: a name spelt wrong in
 * {@code WakeTimes}, or a job renamed later, would quietly make its villagers ordinary risers.
 */
class WakeKindsTest {

    @Test
    void everyJobInTheGameHasItsMorning() {
        int early = 0, late = 0;
        for (Profession job : Profession.values()) {
            Kind expected = switch (job) {
                case FARMER, RANCHER, COOK, LUMBERJACK -> Kind.EARLY;
                case CHILD -> Kind.LATE;
                default -> Kind.ORDINARY;
            };
            assertEquals(expected, WakeTimes.kindOf(job.name(), false), job.name());
            if (expected == Kind.EARLY) early++;
            if (expected == Kind.LATE) late++;
        }
        // Every name WakeTimes knows is a job that exists.
        assertEquals(4, early);
        assertEquals(1, late);
    }

    @Test
    void whoeverDefendsTheVillageKeepsTodaysClock() {
        UUID id = new UUID(0x5EEDL, 0xBEDL);
        int defenders = 0;
        for (Profession job : Profession.values()) {
            // The brain asks the job itself (isDefender), or the cleric's Night Shift switch: never a list of names.
            boolean onWatch = job.isDefender();
            Kind kind = WakeTimes.kindOf(job.name(), onWatch);
            if (!onWatch) {
                assertTrue(kind != Kind.ON_WATCH, job.name());
                continue;
            }
            defenders++;
            assertEquals(Kind.ON_WATCH, kind, job.name());
            for (long day = 0; day < 20; day++) {
                assertEquals(0, WakeTimes.extra(id, day, kind, false), job.name());
                assertEquals(0, WakeTimes.extra(id, day, kind, true), job.name() + " after a late night");
            }
        }
        assertEquals(4, defenders, "guard, captain, archer, mage");
        assertEquals(Kind.ON_WATCH, WakeTimes.kindOf(Profession.CLERIC.name(), true), "a cleric on the night shift");
        assertEquals(Kind.ORDINARY, WakeTimes.kindOf(Profession.CLERIC.name(), false), "a cleric by day");
    }
}
