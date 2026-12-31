package com.alex.test.village.letters;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardPathTest {

    @Test
    void everybodyStandsOnOnePath() {
        List<Newcomer> all = new ArrayList<>();
        List<String> starts = new ArrayList<>();
        for (BoardPath path : BoardPath.values()) {
            all.addAll(path.people());
            starts.addAll(path.starts());
            for (Newcomer who : path.people()) assertEquals(path, BoardPath.of(who));
            for (String job : path.starts()) assertEquals(path, BoardPath.ofJob(job));
            assertEquals(path, BoardPath.byName(path.name()));
        }
        assertEquals(Newcomer.values().length, all.size());
        assertEquals(EnumSet.allOf(Newcomer.class), new HashSet<>(all));
        assertEquals(7, new HashSet<>(starts).size());
        assertEquals(7, starts.size());
        assertNull(BoardPath.ofJob("NONE"));
        assertNull(BoardPath.byName("SOMETHING"));
    }

    @Test
    void completeWhenEverybodyIsOpen() {
        assertFalse(BoardPath.LAND.isComplete(EnumSet.of(Newcomer.RANCHER, Newcomer.BUTCHER)));
        assertTrue(BoardPath.LAND.isComplete(EnumSet.of(Newcomer.RANCHER, Newcomer.BUTCHER, Newcomer.DRUID, Newcomer.MAGE)));
    }
}
