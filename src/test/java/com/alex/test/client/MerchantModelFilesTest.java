package com.alex.test.client;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantStock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The three merchant preview figures (Mini, Mid, Large) each need a geo, a texture and an animation file that
 * agree: GeckoLib finds the geo by its identifier, the sheet is the geo's texture size at a whole scale, every
 * cube face points inside the sheet, and the renderer plays "idle".
 * The unit tests run without Minecraft (no gson), so the JSON is read with patterns; every face's uv box is
 * counted against the file's "uv_size" keys, so a face the pattern misses fails the test instead of slipping by.
 */
class MerchantModelFilesTest {

    private static final String ROOT = "/assets/towntopia/";
    private static final String NUM = "(-?\\d+(?:\\.\\d+)?)";
    private static final Pattern FACE_UV = Pattern.compile(
            "\"uv\"\\s*:\\s*\\[\\s*" + NUM + "\\s*,\\s*" + NUM + "\\s*]\\s*,\\s*\"uv_size\"\\s*:\\s*\\[\\s*" + NUM + "\\s*,\\s*" + NUM + "\\s*]");

    private static InputStream open(String path) {
        InputStream in = MerchantModelFilesTest.class.getResourceAsStream(ROOT + path);
        assertNotNull(in, "missing " + ROOT + path);
        return in;
    }

    private static String text(String path) throws IOException {
        try (InputStream in = open(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String first(String text, String regex, String what) {
        Matcher m = Pattern.compile(regex).matcher(text);
        assertTrue(m.find(), "no " + what);
        return m.group(1);
    }

    private static int count(String text, String literal) {
        int n = 0;
        for (int i = text.indexOf(literal); i >= 0; i = text.indexOf(literal, i + 1)) n++;
        return n;
    }

    @ParameterizedTest
    @ValueSource(strings = {"mini_merchant", "mid_merchant", "large_merchant"})
    void modelFilesMatch(String name) throws IOException {
        String geo = text("geckolib/models/entity/" + name + ".geo.json");
        assertEquals("geometry." + name, first(geo, "\"identifier\"\\s*:\\s*\"([^\"]+)\"", "identifier"));
        int texW = Integer.parseInt(first(geo, "\"texture_width\"\\s*:\\s*(\\d+)", "texture_width"));
        int texH = Integer.parseInt(first(geo, "\"texture_height\"\\s*:\\s*(\\d+)", "texture_height"));

        BufferedImage png;
        try (InputStream in = open("textures/entity/" + name + ".png")) {
            png = ImageIO.read(in);
        }
        assertNotNull(png, name + ".png is not a PNG");
        assertEquals(0, png.getWidth() % texW, "sheet width is a whole multiple of " + texW);
        assertEquals(png.getWidth() * texH, png.getHeight() * texW, "sheet keeps the geo's " + texW + "x" + texH + " shape");

        Matcher m = FACE_UV.matcher(geo);
        int faces = 0;
        while (m.find()) {
            double u = Double.parseDouble(m.group(1)), v = Double.parseDouble(m.group(2));
            double u2 = u + Double.parseDouble(m.group(3)), v2 = v + Double.parseDouble(m.group(4));
            assertTrue(Math.min(u, u2) >= 0 && Math.max(u, u2) <= texW, name + " face uv " + m.group() + " inside 0.." + texW);
            assertTrue(Math.min(v, v2) >= 0 && Math.max(v, v2) <= texH, name + " face uv " + m.group() + " inside 0.." + texH);
            faces++;
        }
        assertTrue(faces > 0, name + " has painted faces");
        assertEquals(count(geo, "\"uv_size\""), faces, name + ": every face's uv box was read");

        String animation = text("geckolib/animations/entity/" + name + ".animation.json");
        assertTrue(Pattern.compile("\"animations\"\\s*:\\s*\\{[^}]*?\"idle\"\\s*:").matcher(animation).find(),
                name + " has an idle animation");
    }

    /** The two straps over the Large's open chest lean 20 degrees back over the goods, as in the approved pictures. */
    @org.junit.jupiter.api.Test
    void largeMerchantOpenStrapsKeepTheirLean() throws IOException {
        String geo = text("geckolib/models/entity/large_merchant.geo.json");
        Matcher m = Pattern.compile("\"pivot\"\\s*:\\s*\\[[^]]*]\\s*,\\s*\"rotation\"\\s*:\\s*\\[\\s*-20\\s*,\\s*0\\s*,\\s*0\\s*]").matcher(geo);
        int leaning = 0;
        while (m.find()) leaning++;
        assertEquals(2, leaning, "both open straps carry their own -20 degree turn in the geo");
    }

    /** Each merchant's shop sign (a room stall's door): its geo, named for GeckoLib, with one root bone "sign" (its nail), and its sheet at the geo's size. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(com.alex.test.entity.merchant.MerchantKind.class)
    void signFilesExist(com.alex.test.entity.merchant.MerchantKind kind) throws IOException {
        String name = kind.model() + "_sign";
        String geo = text("geckolib/models/entity/" + name + ".geo.json");
        assertEquals("geometry." + name, first(geo, "\"identifier\"\\s*:\\s*\"([^\"]+)\"", "identifier"));
        assertEquals(1, count(geo, "\"name\""), name + " has one bone");
        assertEquals("sign", first(geo, "\"name\"\\s*:\\s*\"([^\"]+)\"", "bone name"));
        int texW = Integer.parseInt(first(geo, "\"texture_width\"\\s*:\\s*(\\d+)", "texture_width"));
        int texH = Integer.parseInt(first(geo, "\"texture_height\"\\s*:\\s*(\\d+)", "texture_height"));
        BufferedImage png;
        try (InputStream in = open("textures/entity/" + name + ".png")) {
            png = ImageIO.read(in);
        }
        assertNotNull(png, name + ".png is not a PNG");
        assertEquals(png.getWidth() * texH, png.getHeight() * texW, name + " sheet keeps the geo's shape");
    }

    /** Each layout's unpack and pack-up (and the fallback's) lasts 2 to 8 seconds, as the routine's walk limits assume. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(com.alex.test.entity.merchant.MerchantKind.class)
    void clipLengthsMatch(com.alex.test.entity.merchant.MerchantKind kind) throws IOException {
        java.util.Map<String, Integer> t = com.alex.test.entity.merchant.MerchantClipLengths.parse(
                text("geckolib/animations/entity/" + kind.model() + ".animation.json"));
        int n = 0;
        for (String clip : kind.clips())
            if (clip.startsWith("unpack_") || clip.startsWith("pack_up_")) {
                assertTrue(t.containsKey(clip), kind + " " + clip + " has a length");
                int ticks = t.get(clip);
                assertTrue(ticks >= 40 && ticks <= 160, kind + " " + clip + " is " + ticks + " ticks, not 40..160");
                n++;
            }
        assertTrue(n >= 6, kind + ": every layout's unpack and pack-up");
    }

    /** Every clip MerchantAnimator plays (base clips and his beats) is in his animation file. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(com.alex.test.entity.merchant.MerchantKind.class)
    void everyClipTheGameAsksForExists(com.alex.test.entity.merchant.MerchantKind kind) throws IOException {
        String animation = text("geckolib/animations/entity/" + kind.model() + ".animation.json");
        for (String clip : kind.clips())
            assertTrue(animation.contains("\"" + clip + "\": {") || animation.contains("\"" + clip + "\":{"),
                    kind.model() + " has the clip " + clip);
    }

    /** One bone's block of the geo: from its name to the next bone's name. */
    private static String boneBlock(String geo, String bone) {
        int at = geo.indexOf("\"name\": \"" + bone + "\"");
        assertTrue(at >= 0, "no bone " + bone);
        int next = geo.indexOf("\"name\":", at + 1);
        return geo.substring(at, next < 0 ? geo.length() : next);
    }

    @ParameterizedTest
    @ValueSource(strings = {"mini_merchant", "mid_merchant", "large_merchant"})
    void kneesAndElbowsArePainted(String name) throws IOException {
        // user 12-07: "see through sometimes": a bent knee or elbow showed the inside of the limb
        String geo = text("geckolib/models/entity/" + name + ".geo.json");
        String[][] ends = {{"left_arm", "down"}, {"bone", "up"}, {"right_arm", "down"}, {"bone2", "up"},
                {"left_leg", "down"}, {"left_shin", "up"}, {"right_leg", "down"}, {"right_shin", "up"}};
        for (String[] e : ends)
            assertTrue(boneBlock(geo, e[0]).contains("\"" + e[1] + "\": {"), name + " " + e[0] + " has no " + e[1] + " side");
    }

    private static double[] pivot(String geo, String bone) {
        Matcher m = Pattern.compile("\"pivot\"\\s*:\\s*\\[\\s*" + NUM + "\\s*,\\s*" + NUM + "\\s*,\\s*" + NUM)
                .matcher(boneBlock(geo, bone));
        assertTrue(m.find(), bone + " has no pivot");
        return new double[] {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))};
    }

    private static String parent(String geo, String bone) {
        return first(boneBlock(geo, bone), "\"parent\"\\s*:\\s*\"([^\"]+)\"", bone + " parent");
    }

    @ParameterizedTest
    @ValueSource(strings = {"mini_merchant", "mid_merchant", "large_merchant"})
    void goodsLieInRowsWithoutOverlapping(String name) throws IOException {
        // user 12-07: the Mini's goods were "not placed in a row the right way": each lies flat within its own spot
        String geo = text("geckolib/models/entity/" + name + ".geo.json");
        MerchantKind kind = MerchantKind.byEntityPath(name + "_preview");
        int spots = MerchantStock.sample(kind).size();
        for (int i = 1; i <= spots; i++) {
            double w = MerchantStock.itemWidthPx(kind, i);
            assertTrue(w >= 2.5, name + " spot " + i + " item too small to see: " + w);
            for (int j = i + 1; j <= spots; j++) {
                if (!parent(geo, "x_spot_" + i).equals(parent(geo, "x_spot_" + j))) continue;
                double[] a = pivot(geo, "x_spot_" + i), b = pivot(geo, "x_spot_" + j);
                double gap = Math.hypot(a[0] - b[0], a[2] - b[2]);
                assertTrue(gap >= (w + MerchantStock.itemWidthPx(kind, j)) / 2 - 1e-6,
                        name + " spots " + i + " and " + j + " overlap: " + gap + " px apart");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"mini_merchant", "mid_merchant", "large_merchant"})
    void packFrameIsABoneOfItsOwn(String name) throws IOException {
        // user 12-07: the empty frame stayed on his back; it must hide without the pieces hung from its parent
        String frame = boneBlock(text("geckolib/models/entity/" + name + ".geo.json"), "pack_frame");
        assertTrue(frame.contains("\"cubes\""), name + " pack_frame has its boxes");
        assertTrue(!frame.contains("\"rotation\""), name + " pack_frame adds no turn");
    }
}

