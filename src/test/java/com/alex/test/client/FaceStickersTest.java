package com.alex.test.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Eyes, eyebrows and monocles are stickers in front of the face. They must be lit like the face behind them, so:
 * <ul>
 *   <li>never exactly 0 deep: GeckoLib turns the shading of a cube 0 px deep upwards and to one side
 *       ({@code RenderUtil.fixInvertedFlatCube}), and the eyes shine when the villager looks down;</li>
 *   <li>only a front: a back on the same spot fights with the front and flickers.</li>
 * </ul>
 * If this fails (a model exported from Blockbench again), run {@code tools/art/FaceStickers.java --fix}.
 */
class FaceStickersTest {

    private static final Path GEO = Path.of("src/main/resources/assets/towntopia/geo");
    /** Boxes at least this deep (the Large merchant's monocle) are real boxes, not stickers. */
    private static final double STICKER = 0.1;

    private static final Pattern BONE = Pattern.compile("\"name\":\"([^\"]+)\"");
    private static final Pattern CUBE = Pattern.compile("\"size\":\\[([^,\\]]+),([^,\\]]+),([^,\\]]+)]");
    private static final Pattern FACE = Pattern.compile("\"(north|south|east|west|up|down)\":\\{");

    static boolean sticker(String bone) {
        return bone.equals("eyes_bg") || bone.matches("(R|L|right|left)_eye") || bone.equals("eyebrow")
                || bone.matches("(right|left)_brow") || bone.contains("monocle");
    }

    @Test
    void stickersOnTheFaceAreLitLikeTheFace() throws IOException {
        List<Path> files;
        try (Stream<Path> all = Files.walk(GEO)) {
            files = all.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        List<String> wrong = new ArrayList<>();
        int seen = 0;
        for (Path file : files) {
            String text = Files.readString(file).replaceAll("\\s", "");
            Matcher bone = BONE.matcher(text);
            while (bone.find()) {
                if (!sticker(bone.group(1))) continue;
                int next = text.indexOf("\"name\":\"", bone.end());
                String part = text.substring(bone.end(), next < 0 ? text.length() : next);
                Matcher cube = CUBE.matcher(part);
                while (cube.find()) {
                    double depth = Double.parseDouble(cube.group(3));
                    if (depth >= STICKER) continue;
                    seen++;
                    int end = part.indexOf("\"size\":", cube.end());
                    Matcher face = FACE.matcher(part.substring(cube.end(), end < 0 ? part.length() : end));
                    List<String> faces = new ArrayList<>();
                    while (face.find()) faces.add(face.group(1));
                    if (depth <= 0 || !faces.equals(List.of("north")))
                        wrong.add(GEO.relativize(file) + " " + bone.group(1) + ": " + depth + " deep, faces " + faces);
                }
            }
        }
        assertTrue(seen > 340, "only " + seen + " stickers looked at");
        assertEquals(List.of(), wrong);
    }
}
