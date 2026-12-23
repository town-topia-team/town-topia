package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RelicHunterBalanceTest {

    @Test
    void brushTicks() {
        assertEquals(160, RelicHunterBalance.brushTicks(1));
        assertEquals(160, RelicHunterBalance.brushTicks(24));
        assertEquals(140, RelicHunterBalance.brushTicks(25));
        assertEquals(120, RelicHunterBalance.brushTicks(50));
        assertEquals(100, RelicHunterBalance.brushTicks(75));
        assertEquals(80, RelicHunterBalance.brushTicks(100));
    }

    @Test
    void brushWear() {
        assertEquals(0.0, RelicHunterBalance.noWearChance(1));
        assertEquals(0.0, RelicHunterBalance.noWearChance(25));
        assertEquals(0.25, RelicHunterBalance.noWearChance(50));
        assertEquals(0.25, RelicHunterBalance.noWearChance(75));
        assertEquals(0.5, RelicHunterBalance.noWearChance(100));
    }

    @Test
    void depthAndSlots() {
        assertEquals(0, RelicHunterBalance.depth(63, 64));
        assertEquals(3, RelicHunterBalance.depth(60, 64));
        assertEquals(1, RelicHunterBalance.hunterSlots(20));
        assertEquals(3, RelicHunterBalance.hunterSlots(48));
        assertEquals(1, RelicHunterBalance.hunterSlots(0));
    }
}
