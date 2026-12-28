package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PassByTest {

    @Test
    void bothGetTheSameAnswerAndPassApart() {
        Random r = new Random(4);
        int moved = 0;
        for (int i = 0; i < 20000; i++) {
            double way = r.nextDouble() * 2 * Math.PI, back = way + Math.PI + (r.nextDouble() - 0.5) * 1.6;
            double dx = Math.cos(way), dz = Math.sin(way), ex = Math.cos(back), ez = Math.sin(back);
            double on = 1 + r.nextDouble() * 6, side = (r.nextDouble() - 0.5) * 2;
            double ox = dx * on - dz * side, oz = dz * on + dx * side;
            double a = PassBy.shift(0, 0, dx, dz, ox, oz, ex, ez), b = PassBy.shift(ox, oz, ex, ez, 0, 0, dx, dz);
            assertEquals(a, b, 1.0E-9);
            assertTrue(Math.abs(a) <= 0.45, "small: " + a);
            if (a == 0) continue;
            moved++;
            // Each goes a to its own right, across the way between the two: that far apart they are then.
            double wx = dx - ex, wz = dz - ez, len = Math.hypot(wx, wz);
            double right = ((ox - 0) * -wz + oz * wx) / len;
            assertEquals(PassBy.APART, Math.abs(right - 2 * a), 1.0E-9);
        }
        assertTrue(moved > 2000);
    }

    @Test
    void headOnBothGoRight() {
        assertEquals(PassBy.APART / 2, PassBy.shift(0, 0, 1, 0, 4, 0, -1, 0), 1.0E-9);
    }

    @Test
    void theOneOnTheRightStaysThere() {
        // Going east (+x), right is south (+z).
        assertTrue(PassBy.shift(0, 0, 1, 0, 4, 0.3, -1, 0) < 0);
        assertTrue(PassBy.shift(0, 0, 1, 0, 4, -0.3, -1, 0) > 0);
    }

    @Test
    void nothingToDo() {
        assertEquals(0.0, PassBy.shift(0, 0, 1, 0, 4, 0.7, -1, 0), "apart already");
        assertEquals(0.0, PassBy.shift(0, 0, 1, 0, 4, 0, 1, 0), "the same way");
        assertEquals(0.0, PassBy.shift(0, 0, 1, 0, 4, 0, 0, 1), "across");
        assertEquals(0.0, PassBy.shift(0, 0, 1, 0, 1.5, 0, -1, 0), "too late");
        assertEquals(0.0, PassBy.shift(0, 0, 1, 0, -4, 0, -1, 0), "behind");
    }
}
