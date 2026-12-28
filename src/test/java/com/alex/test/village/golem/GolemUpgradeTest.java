package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static com.alex.test.village.golem.GolemUpgrade.*;
import static org.junit.jupiter.api.Assertions.*;

class GolemUpgradeTest {

    @Test
    void aGolemWearsTwoOfThemAtMost() {
        assertTrue(BELL.fits(0));
        assertTrue(SHIELD.fits(BELL.bit()));
        assertFalse(BELL.fits(BELL.bit()));
        assertFalse(RUNES.fits(BELL.bit() | SHIELD.bit()));
    }

    @Test
    void aColossusNeedsTwoAndIsTheLast() {
        assertFalse(COLOSSUS.fits(0));
        assertFalse(COLOSSUS.fits(BELL.bit()));
        assertTrue(COLOSSUS.fits(BELL.bit() | SHIELD.bit()));
        int all = BELL.bit() | SHIELD.bit() | COLOSSUS.bit();
        assertEquals(2, parts(all));
        for (GolemUpgrade one : values()) assertFalse(one.fits(all), one.name());
    }

    @Test
    void theSecondTakesABetterSculptor() {
        assertEquals(20, GARDEN.levelFor(0));
        assertEquals(60, GARDEN.levelFor(BELL.bit()));
        assertEquals(90, COLOSSUS.levelFor(BELL.bit() | GARDEN.bit()));
    }

    @Test
    void bitsAndNamesComeBack() {
        for (GolemUpgrade one : values()) {
            assertEquals(one, byName(one.name()));
            assertEquals(one, byNumber(one.ordinal()));
            assertEquals(EnumSet.of(one), of(one.bit()));
        }
        assertNull(byName("WINGS"));
        assertNull(byNumber(-1));
        assertEquals(EnumSet.of(BELL, SEAT), of(bits(EnumSet.of(BELL, SEAT))));
    }

    /** Five days of work, and only then the ceremony; every other one is done with its last day. */
    @Test
    void aColossusHasACeremonyAfterItsDays() {
        java.util.UUID who = new java.util.UUID(1, 2);
        assertEquals(5, COLOSSUS.sittings());
        assertFalse(new GolemProject(who, COLOSSUS, 4, -1).isCeremony());
        assertTrue(new GolemProject(who, COLOSSUS, 5, -1).isCeremony());
        assertFalse(new GolemProject(who, COLOSSUS, 5, -1).isDone());
        assertTrue(new GolemProject(who, COLOSSUS, 6, -1).isDone());
        for (GolemUpgrade one : values()) if (one != COLOSSUS) {
            assertEquals(one.sittings(), one.steps(), one.name());
            assertFalse(new GolemProject(who, one, one.sittings() - 1, -1).isCeremony(), one.name());
            assertTrue(new GolemProject(who, one, one.sittings(), -1).isDone(), one.name());
        }
    }

    /** Saved worlds hold these names and the clients' message these numbers. */
    @Test
    void theOrderStays() {
        assertArrayEquals(new String[]{"BELL", "SHIELD", "RUNES", "SEAT", "STRIDERS", "GARDEN", "COLOSSUS"},
                java.util.Arrays.stream(values()).map(Enum::name).toArray());
    }
}
