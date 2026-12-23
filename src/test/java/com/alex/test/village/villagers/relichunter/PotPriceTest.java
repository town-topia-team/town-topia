package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PotPriceTest {

    @Test
    void potPrices() {
        assertEquals(1, PotPrice.of(List.of("", "", "", "")));
        assertEquals(2, PotPrice.of(List.of("angler", "", "", "")));
        assertEquals(3, PotPrice.of(List.of("angler", "skull", "", "")));
        assertEquals(4, PotPrice.of(List.of("angler", "skull", "heart", "")));
        assertEquals(5, PotPrice.of(List.of("angler", "skull", "heart", "angler")));
        assertEquals(6, PotPrice.of(List.of("angler", "angler", "angler", "angler")));
    }

    @Test
    void missingFacesAreBricks() {
        assertEquals(1, PotPrice.of(List.of()));
        assertEquals(2, PotPrice.of(List.of("angler")));
        assertEquals(4, PotPrice.of(List.of("angler", "angler", "angler")));
    }
}
