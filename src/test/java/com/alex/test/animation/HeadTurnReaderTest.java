package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Somebody with its face in a book looks up at who comes near. */
class HeadTurnReaderTest {

    @Test
    void theFaceComesOutOfTheBookAndMeetsTheOther() {
        for (float up = -20; up <= 16; up += 2) {
            float lift = HeadTurn.lift(up);
            assertEquals(up, -26 + HeadTurn.overBook(lift, up, -26), 0.01, "up " + up);
        }
        // Turning the page the clip lifts the head by itself: not on top of that.
        assertEquals(0, HeadTurn.overBook(HeadTurn.lift(0), 0, 5), 0.01);
        assertEquals(8, HeadTurn.overBook(HeadTurn.lift(0), 0, -8), 0.01);
        // Never pressed further down than the clip has it.
        assertTrue(HeadTurn.lift(-60) >= 0);
    }

    @Test
    void theEyesLeaveTheLinesWithTheHead() {
        assertEquals(0, HeadTurn.eyesUp(0), 0);
        assertEquals(1, HeadTurn.eyesUp(HeadTurn.lift(0)), 0);
    }
}
