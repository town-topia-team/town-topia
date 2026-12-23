package com.alex.test.village.villagers.cartographer;

import com.alex.test.village.villagers.core.Profession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** The job is built but not released: without the start option nobody meets it. Goes the day it is released. */
class CartographerSwitchTest {

    @Test
    void offByItself() {
        assertFalse(CartographerSwitch.ON);
        assertFalse(Profession.CARTOGRAPHER.isOpen());
        assertFalse(Profession.open().contains(Profession.CARTOGRAPHER));
    }

    @Test
    void everyOtherJobIsThere() {
        assertEquals(Profession.values().length - 1, Profession.open().size());
    }

    @Test
    void aSavedOneComesBackWithoutAJob() {
        assertEquals(Profession.NONE, Profession.byName("CARTOGRAPHER"));
        assertEquals(Profession.FARMER, Profession.byName("FARMER"));
    }
}
