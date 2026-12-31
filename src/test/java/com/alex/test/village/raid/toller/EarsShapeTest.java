package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EarsShapeTest {

    @Test
    void theRingClosesRoundTheHeadAndStaysOutsideIt() {
        assertEquals(EarsShape.WIDE, EarsShape.size(0, 0, 0), 1e-9);
        double last = Double.MAX_VALUE;
        for (double age = 0; age <= EarsShape.CLOSES; age += 0.5) {
            double size = EarsShape.size(age, 0, 0);
            assertTrue(size < last, "smaller all the way");
            last = size;
        }
        for (double age = 0; age < 100; age++) for (double beat : new double[] {0, 1}) assertTrue(EarsShape.size(age, beat, 0) >= 1);
    }

    @Test
    void itBeatsWithHisMarch() {
        for (int every : new int[] {24, 15, 12}) {
            assertEquals(1, EarsShape.beat(0, every), 1e-9);
            assertEquals(1, EarsShape.beat(5 * every, every), 1e-9);
            assertTrue(EarsShape.beat(every - 1, every) < 0.05, "quiet before the next");
            // A clock behind beat one.
            assertEquals(EarsShape.beat(every - 3, every), EarsShape.beat(-3, every), 1e-9);
        }
    }

    @Test
    void aJoltIsShort() {
        assertEquals(0, EarsShape.jolt(-1));
        assertEquals(1, EarsShape.jolt(0), 1e-9);
        assertEquals(0, EarsShape.jolt(EarsShape.JOLTS));
        assertTrue(EarsShape.size(50, 0, 1) > EarsShape.size(50, 1, 0), "seen over the beat");
    }

    @Test
    void theEdgesAreFaintButForTheBlow() {
        // Seen on every beat, but a blow is always stronger than the beats after it.
        for (double age = 14; age < 400; age++) assertTrue(EarsShape.edges(age, 1, 0) <= 0.66 && EarsShape.edges(age, 0, 0) <= 0.31);
        assertTrue(EarsShape.edges(0, 0, 0) > 0.75 && EarsShape.edges(400, 0.5, 1) > 0.66);
        for (double age = 0; age < 40; age++) assertTrue(EarsShape.edges(age, 1, 1) <= 1);
    }

    /** The rings are built pixel by pixel from the sums, their colours come from the picture: the two must have the same pixels. */
    @Test
    void thePictureHasThePixelsOfTheSums() throws Exception {
        var picture = javax.imageio.ImageIO.read(new java.io.File("src/main/resources/assets/towntopia/textures/entity/toller_ears.png"));
        assertTrue(picture.getWidth() == EarsShape.RING && picture.getHeight() == EarsShape.RING);
        int all = 0;
        for (int y = 0; y < EarsShape.RING; y++) for (int x = 0; x < EarsShape.RING; x++) {
            assertTrue(picture.getRGB(x, y) >>> 24 == 255 == EarsShape.fromCrack(x, y) >= 0, x + " " + y);
            if (EarsShape.fromCrack(x, y) >= 0) all++;
        }
        assertTrue(all > 25 && EarsShape.fromCrack(-1, 9) < 0 && EarsShape.fromCrack(EarsShape.RING, 9) < 0);
    }

    @Test
    void theSoundNeverGoesAndComesBackWithoutAStep() {
        double last = 1;
        for (double s = 0; s < 20; s += 1 / 60.0) {
            double heard = EarsShape.heard(s);
            assertTrue(heard >= EarsShape.LEAST - 1e-9 && heard <= 1);
            assertTrue(Math.abs(heard - last) < 0.15, "no jump at " + s);
            last = heard;
        }
        assertEquals(EarsShape.RESTS, EarsShape.heard(20), 1e-9);
        assertEquals(0.3, EarsShape.back(0.3, 0), 1e-9);
        assertEquals(1, EarsShape.back(0.3, 5), 1e-9);
    }
}
