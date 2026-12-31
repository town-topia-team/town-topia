package com.alex.test.client;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A villager's eyes are a sticker in front of the head; clips squash it away to shut them. The head's own picture must
 * then show eyelids: a skin exported with eyes painted on the head sleeps, blinks and laughs with its eyes wide open.
 * If this fails, run {@code tools/art/EyelidStrip.java --fix}.
 */
class EyelidsTest {

    /** The row of the head's front the sticker covers: white 17 and 22, iris 18 and 21, skin 19 and 20. */
    private static final int ROW = 6;

    @Test
    void noSkinHasEyesPaintedOnTheHead() throws Exception {
        URI anySkin = Objects.requireNonNull(EyelidsTest.class.getResource(
                "/assets/towntopia/textures/entity/london/dynamic_villagers_butcher.png")).toURI();
        File entity = new File(anySkin).getParentFile().getParentFile();
        List<String> eyes = new ArrayList<>();
        int seen = 0;
        for (File dir : new File[]{entity, new File(entity, "london"), new File(entity, "modern"), new File(entity, "rustic")}) {
            for (File file : Objects.requireNonNull(dir.listFiles((d, n) -> n.startsWith("dynamic_villagers_") && n.endsWith(".png")))) {
                BufferedImage img = ImageIO.read(file);
                if (img.getWidth() != 64 || img.getHeight() != 64) continue;
                seen++;
                if (eye(img, 18, 17, 19) && eye(img, 21, 22, 20)) eyes.add(dir.getName() + "/" + file.getName());
            }
        }
        assertTrue(seen > 120, "only " + seen + " skins looked at");
        assertEquals(List.of(), eyes);
    }

    /** The eyes are squashed about their middle; moved by {@link Eyelids#drop} their lower edge must not stir while they close. */
    @Test
    void aClosingEyeKeepsItsLowerEdge() {
        float before = Float.MAX_VALUE;
        for (int i = 100; i >= 0; i--) {
            float height = i / 100f, middle = Eyelids.drop(height);
            assertEquals(-0.5f, middle - height / 2, 1e-6f, "the lower edge at height " + height);
            float upper = middle + height / 2;
            assertTrue(upper < before, "the lid comes down at height " + height);
            before = upper;
        }
    }

    /** Open and wide open eyes stay where they are, at rest to the last digit: a bone at rest is drawn the fast way. */
    @Test
    void openAndWideEyesAreNotMoved() {
        for (float height : new float[]{1f, 1.05f, 1.2f, 1.35f}) assertEquals(0f, Eyelids.drop(height), 0f, "height " + height);
    }

    /** A blend that overshoots must not turn the eyes upside down under the lower edge. */
    @Test
    void anEyeIsNeverMoreThanShut() {
        assertEquals(Eyelids.drop(0f), Eyelids.drop(-0.1f), 0f);
    }

    private static boolean eye(BufferedImage img, int iris, int white, int skin) {
        int i = img.getRGB(iris, ROW), w = img.getRGB(white, ROW), s = img.getRGB(skin, ROW);
        return far(i, s) > 60 && far(w, s) > 60 && (w >> 8 & 255) > (s >> 8 & 255);
    }

    private static int far(int p, int q) {
        return Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));
    }
}
