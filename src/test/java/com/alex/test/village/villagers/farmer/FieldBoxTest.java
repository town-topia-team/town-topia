package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The quick "is this one of the field's spots": it must say what a plain set of spots says. */
class FieldBoxTest {

    @Test
    void aSpotOutsideTheBoxIsNeverInIt() {
        FieldBox box = new FieldBox(10, 60, -5, 14, 62, -1);
        box.add(9, 60, -5);
        box.add(12, 63, -3);
        box.add(12, 61, 0);
        assertEquals(List.of(), spots(box));
        assertFalse(box.has(9, 60, -5));
        assertFalse(box.has(15, 60, -5));
    }

    /** The order the field check always read in. The nearest of two equally near spots is the one read first. */
    @Test
    void spotsComeByXThenZThenHeight() {
        FieldBox box = new FieldBox(0, 60, 0, 5, 62, 5);
        box.add(1, 61, 0);
        box.add(0, 61, 2);
        box.add(0, 62, 1);
        box.add(0, 60, 1);
        assertEquals(List.of("0 60 1", "0 62 1", "0 61 2", "1 61 0"), spots(box));
    }

    @Test
    void nearIsTwoSidewaysAndOneUpOrDown() {
        FieldBox box = new FieldBox(0, 60, 0, 9, 64, 9);
        box.add(5, 62, 5);
        assertTrue(box.hasNear(3, 63, 7, 2, 1));
        assertFalse(box.hasNear(2, 62, 5, 2, 1));
        assertFalse(box.hasNear(5, 64, 5, 2, 1));
        assertTrue(new FieldBox(5, 62, 5, 5, 62, 5).addAnd(5, 62, 5).hasNear(7, 61, 3, 2, 1), "asked from outside the box");
    }

    @Test
    void randomSpotsAnswerLikeAPlainSet() {
        Random random = new Random(12);
        for (int round = 0; round < 300; round++) {
            FieldBox box = new FieldBox(-8, 58, -8, 7, 62, 9);
            Set<String> plain = new HashSet<>();
            for (int i = random.nextInt(120); i > 0; i--) {
                int x = random.nextInt(16) - 8, y = 58 + random.nextInt(5), z = random.nextInt(18) - 8;
                box.add(x, y, z);
                plain.add(x + " " + y + " " + z);
            }
            for (int i = 0; i < 200; i++) {
                int x = random.nextInt(22) - 11, y = 56 + random.nextInt(9), z = random.nextInt(24) - 11;
                assertEquals(plain.contains(x + " " + y + " " + z), box.has(x, y, z));
                boolean near = false;
                for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -2; dz <= 2; dz++)
                    near |= plain.contains((x + dx) + " " + (y + dy) + " " + (z + dz));
                assertEquals(near, box.hasNear(x, y, z, 2, 1));
            }
            assertEquals(plain, new HashSet<>(spots(box)));
        }
    }

    private static List<String> spots(FieldBox box) {
        List<String> spots = new ArrayList<>();
        box.forEach((x, y, z) -> spots.add(x + " " + y + " " + z));
        return spots;
    }
}
