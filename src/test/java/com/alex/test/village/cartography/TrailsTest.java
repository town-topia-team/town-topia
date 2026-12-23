package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrailsTest {

    @Test
    void aWalkCountsEveryBlockOnceAndNotItsStart() {
        Trails trails = new Trails();
        trails.turnTo(3);
        trails.walk(-2, 5, 2, 5);
        assertEquals(0, trails.perDay(-2, 5));
        for (int x = -1; x <= 2; x++) assertEquals(1, trails.perDay(x, 5));
        trails.walk(2, 5, 2, 5);
        assertEquals(1, trails.perDay(2, 5));
    }

    @Test
    void theFirstWholeDayIsTheUsualDay() {
        Trails trails = new Trails();
        trails.turnTo(1);
        for (int i = 0; i < 40; i++) trails.step(7, 7);
        trails.turnTo(2);
        assertEquals(40, trails.perDay(7, 7));
    }

    @Test
    void aPathNobodyTakesFadesAndIsForgotten() {
        Trails trails = new Trails();
        trails.turnTo(1);
        for (int i = 0; i < 40; i++) trails.step(7, 7);
        trails.turnTo(2);
        int before = trails.perDay(7, 7);
        for (int day = 3; day < 6; day++) trails.turnTo(day);
        assertTrue(trails.perDay(7, 7) < before / 2);
        for (int day = 6; day < 40; day++) trails.turnTo(day);
        assertTrue(trails.isEmpty());
    }

    @Test
    void aClockSetBackChangesNothing() {
        Trails trails = new Trails();
        trails.turnTo(10);
        trails.step(1, 1);
        trails.turnTo(4);
        assertEquals(1, trails.perDay(1, 1));
        assertEquals(10, trails.day);
    }
}
