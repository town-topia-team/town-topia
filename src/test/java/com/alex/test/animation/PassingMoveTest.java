package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PassingMoveTest {

    @Test
    void itIsLetGoOnceWhileTheArmComesDown() {
        PassingMove move = new PassingMove();
        assertTrue(move.idle());
        assertNull(move.clip());
        move.begins("notice_walk_nod", 32, 1f);
        assertTrue(move.takeAnew());
        assertFalse(move.takeAnew());
        for (int tick = 0; tick < PassingMove.BLEND + 32 - PassingMove.EARLY; tick++) {
            assertEquals("notice_walk_nod", move.clip());
            assertTrue(move.shows());
            assertFalse(move.takeDrop());
            move.tick(0.5, true);
        }
        assertEquals("notice_walk_nod", move.clip(), "still asked for on the picture it is let go with");
        assertFalse(move.shows());
        assertTrue(move.takeDrop());
        assertFalse(move.takeDrop());
        assertTrue(move.idle());
    }

    @Test
    void madeFasterItIsLetGoSooner() {
        PassingMove move = new PassingMove();
        move.begins("notice_walk_nod", 33, 1.25f);
        int ticks = 0;
        while (move.shows()) {
            move.tick(0.5, true);
            ticks++;
        }
        assertEquals((PassingMove.BLEND + 33 - PassingMove.EARLY) / 1.25, ticks, 0.01);
    }

    @Test
    void whoStopsEasesOutIntoTheStand() {
        PassingMove move = new PassingMove();
        move.begins("notice_walk_nod", 32, 1f);
        move.tick(Double.NaN, true);
        assertTrue(move.idle());
        move.begins("notice_walk_nod", 32, 1f);
        move.tick(0.2, false);
        assertTrue(move.idle());
    }

    @Test
    void notDrawnItIsLetGoAllTheSame() {
        PassingMove move = new PassingMove();
        move.begins("notice_walk_nod", 32, 1f);
        for (int tick = 0; tick < 100; tick++) move.tick(0.5, true);
        assertTrue(move.idle(), "let go, drawn or not");
    }
}
