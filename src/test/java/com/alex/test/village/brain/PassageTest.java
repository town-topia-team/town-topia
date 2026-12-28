package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Yaw 0 faces +z; its right is -x. */
class PassageTest {

    private static final double WALK = 0.216, SPRINT = 0.28, VILLAGER = 0.13;

    @Test
    void whoWalksUpToItHasTimeAndWhoRunsByHasLittle() {
        assertTrue(Passage.of(1.5, 11, 0, -VILLAGER, 0, 100, 14).ticks() >= 60, "the player stands");
        int walking = Passage.of(1.5, 11, 0, -VILLAGER - WALK, 0, 100, 14).ticks();
        int late = Passage.of(1.5, 4, 0, -VILLAGER - SPRINT, 0, 100, 14).ticks();
        assertTrue(walking >= 30 && walking < 45, "" + walking);
        assertTrue(late < 20, "" + late);
    }

    @Test
    void itGreetsRunnersFromFurtherOff() {
        assertEquals(11, Passage.reach(0, 11, 18));
        assertEquals(11, Passage.reach(-1, 11, 18));
        double reach = Passage.reach(VILLAGER + SPRINT, 11, 18);
        assertEquals(18, reach, 0.01);
        assertTrue(Passage.of(1.5, reach, 0, -VILLAGER - SPRINT, 0, 100, 14).ticks() >= 40, "time for nearly all of them, running");
        double walking = Passage.reach(VILLAGER + WALK, 11, 18);
        assertTrue(walking > 15 && walking < 16, "" + walking);
        assertTrue(Passage.of(1.5, walking, 0, -VILLAGER - WALK, 0, 100, 14).ticks() >= 40, "and walking");
    }

    @Test
    void besideItTheyStayTogether() {
        Passage beside = Passage.of(-2, 0.5, 0, 0.01, 0, 100, 14);
        assertEquals(Passage.AHEAD, beside.ticks());
        assertTrue(beside.right());
        assertFalse(Passage.of(2, 0.5, 0, 0.01, 0, 100, 14).right());
        assertEquals(0, Passage.of(0.5, -3, 0, 0, 0, 100, 14).ticks(), "behind it");
    }

    @Test
    void crossingItsPathTheSideIsWhereTheyMostlyAre() {
        // From its left to its right, soon across.
        assertTrue(Passage.of(1, 8, -0.2, 0, 0, 100, 14).right());
    }

    @Test
    void somebodyStandingSeesARunnerOnlyUntilTheyArePast() {
        assertEquals(Passage.AHEAD, Passage.standing(3, 4, 0, 0, 14).ticks());
        assertEquals(Passage.AHEAD, Passage.standing(0.3, 9, 0, -SPRINT, 14).ticks(), "they come to it");
        int by = Passage.standing(4, 9, 0, -SPRINT, 14).ticks();
        assertTrue(by >= 32 && by <= 40, "" + by);
        assertTrue(Passage.standing(4, 2, 0, -SPRINT, 14).ticks() < 20);
        assertTrue(Passage.standing(4, -2, 0, -SPRINT, 14).ticks() > 20, "running off backwards, still looking at it");
    }

    @Test
    void roundFromTheFront() {
        assertEquals(0, Passage.round(0, 5, 0), 0.01);
        assertEquals(90, Passage.round(-5, 0, 0), 0.01);
        assertEquals(-90, Passage.round(5, 0, 0), 0.01);
        assertEquals(-90, Passage.round(0, 5, 90), 0.01);
        assertEquals(0, Passage.round(0, 5, 720), 0.01);
    }
}
