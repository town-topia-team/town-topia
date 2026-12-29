package com.alex.test.client;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Cursed's green skin and the cured one's streak, on every villager picture the mod ships. */
class CursedTintTest {

    private static final int W = 64;

    private record Skin(String name, int[] pixels) {
        int at(int x, int y) {
            return pixels[y * W + x];
        }
    }

    private static List<Skin> skins() throws IOException {
        File entity = new File("src/main/resources/assets/towntopia/textures/entity");
        List<Skin> out = new ArrayList<>();
        for (File dir : new File[]{entity, new File(entity, "london"), new File(entity, "modern"), new File(entity, "rustic")})
            for (File file : Objects.requireNonNull(dir.listFiles((d, n) -> n.startsWith("dynamic_villagers_") && n.endsWith(".png")))) {
                BufferedImage image = ImageIO.read(file);
                assertTrue(CursedTint.fits(image.getWidth(), image.getHeight()), file.getPath());
                if (image.getWidth() == W) out.add(new Skin(dir.getName() + "/" + file.getName(), image.getRGB(0, 0, W, W, null, 0, W)));
            }
        assertTrue(out.size() > 120, "only " + out.size() + " skins looked at");
        return out;
    }

    private static boolean green(int p) {
        return (p >> 8 & 255) > (p >> 16 & 255) && (p >> 8 & 255) > (p & 255);
    }

    @Test
    void everybodyGetsAGreenNoseAndFace() throws IOException {
        for (Skin skin : skins()) {
            Skin cursed = new Skin(skin.name, CursedTint.cursed(skin.pixels, W));
            for (int y = 24; y < 28; y++) for (int x = 14; x < 16; x++) assertTrue(green(cursed.at(x, y)), skin.name + " nose");
            int face = 0;
            for (int y = 5; y < 10; y++) for (int x = 16; x < 24; x++) if (green(cursed.at(x, y))) face++;
            assertTrue(face >= 8, skin.name + ": only " + face + " green pixels on the lower face");
        }
    }

    @Test
    void onlySkinAndEyesChange() throws IOException {
        for (Skin skin : skins()) {
            boolean[] bare = CursedTint.skin(skin.pixels, W);
            int[] cursed = CursedTint.cursed(skin.pixels, W);
            for (int i = 0; i < cursed.length; i++) {
                assertEquals(skin.pixels[i] >>> 24, cursed[i] >>> 24, skin.name + ": see-through stays see-through");
                boolean eye = i / W == 48 && i % W >= 22 && i % W < 28 || i % W == 28 && (i / W == 44 || i / W == 45);
                if (!bare[i] && !eye) assertEquals(skin.pixels[i], cursed[i], skin.name + " at " + i % W + "," + i / W);
            }
        }
    }

    @Test
    void clothesStayAsTheyWere() throws IOException {
        for (Skin skin : skins()) {
            boolean[] bare = CursedTint.skin(skin.pixels, W);
            int chest = 0;
            for (int y = 16; y < 24; y++) for (int x = 0; x < 16; x++) if (bare[y * W + x]) chest++;
            assertTrue(chest <= 32, skin.name + ": " + chest + " pixels of the chest taken for skin");
        }
    }

    @Test
    void theGreensAreMinecrafts() throws IOException {
        Set<Integer> greens = Set.of(0x202B18, 0x2A3921, 0x313D25, 0x384D23, 0x3F5828, 0x4E682D, 0x557335, 0x5F7F37, 0x668A3F,
                0x6C9243, 0x77A047, 0x88AA5B, CursedTint.PUPIL);
        for (Skin skin : skins()) {
            int[] cursed = CursedTint.cursed(skin.pixels, W);
            for (int i = 0; i < cursed.length; i++)
                if (cursed[i] != skin.pixels[i]) assertTrue(greens.contains(cursed[i] & 0xFFFFFF), skin.name + " " + Integer.toHexString(cursed[i]));
        }
    }

    @Test
    void theCuredHasItsOwnSkinAndAPaleStreak() throws IOException {
        for (Skin skin : skins()) {
            boolean[] bare = CursedTint.skin(skin.pixels, W);
            int[] cured = CursedTint.cured(skin.pixels, W);
            int changed = 0;
            for (int i = 0; i < cured.length; i++) {
                if (cured[i] == skin.pixels[i]) continue;
                assertFalse(bare[i], skin.name + ": skin changed");
                changed++;
            }
            boolean plainNitwit = skin.name.equals("entity/dynamic_villagers_nitwit.png");       // no hair and no brows at all
            assertTrue(plainNitwit || changed > 0, skin.name + ": no streak");
            assertTrue(changed <= 26, skin.name + ": " + changed + " pixels is more than a streak");
        }
    }

    @Test
    void aFinerPictureIsTheSameLarger() throws IOException {
        Skin skin = skins().get(0);
        int[] twice = new int[4 * W * W];
        for (int i = 0; i < twice.length; i++) twice[i] = skin.at(i % (2 * W) / 2, i / (2 * W) / 2);
        int[] small = CursedTint.cursed(skin.pixels, W), large = CursedTint.cursed(twice, 2 * W);
        int[] shrunk = new int[W * W];
        for (int i = 0; i < shrunk.length; i++) shrunk[i] = large[i / W * 2 * 2 * W + i % W * 2];
        assertArrayEquals(small, shrunk);
    }

    @Test
    void anotherLayoutIsLeftAlone() {
        assertFalse(CursedTint.fits(64, 32));
        assertFalse(CursedTint.fits(100, 100));
        assertTrue(CursedTint.fits(128, 128));
        assertNotEquals(0, CursedTint.GRID);
    }
}
