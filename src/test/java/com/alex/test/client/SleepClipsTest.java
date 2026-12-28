package com.alex.test.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Whoever sleeps has its eyes shut. The eyes are a sticker in front of the head (bone eyes_bg) that a clip squashes
 * to nothing; a sleep loop without that track sleeps with its eyes wide open, as the bed sleep did until 12-24
 * (tools/bed/SleepEyes.java, docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md).
 */
class SleepClipsTest {

    private static final Path ANIMATIONS = Path.of("src/main/resources/assets/towntopia/animations");
    /** New sleep moves live here once they are packed (round 2 on). */
    private static final Path BED = ANIMATIONS.resolve("bed.animation.json");

    /** Loops somebody is asleep in, from the first picture to the last. */
    private static final List<String> OLD_LOOPS = List.of("sleep_lying_down", "sleep_sitting_down", "wall_sleep");
    /** Moves that end asleep, and moves that start asleep and end awake. */
    private static final List<String> CLOSING = List.of("sitdown", "wall_sitdown");
    private static final List<String> OPENING = List.of("situp", "wall_situp");

    private static Map<String, Object> clips(Path file) throws IOException {
        return object(object(new Json(Files.readString(file)).value()).get("animations"));
    }

    /** The eye sticker's sizes in a clip, one per key, in file order. */
    private static List<double[]> eyes(Map<String, Object> clips, String name) {
        Object clip = clips.get(name);
        assertNotNull(clip, "no clip " + name);
        Object track = object(object(clip).get("bones")).get("eyes_bg");
        assertNotNull(track, name + " has no eye track (eyes_bg): the eyes stay open");
        List<double[]> sizes = new ArrayList<>();
        for (Object key : object(object(track).get("scale")).values()) {
            List<Object> xyz = list(key);
            sizes.add(new double[]{number(xyz.get(0)), number(xyz.get(1)), number(xyz.get(2))});
        }
        assertTrue(sizes.size() >= 2, name + ": the eye track wants a first and a last key");
        return sizes;
    }

    private static boolean shut(double[] size) {
        return size[1] == 0;
    }

    private static boolean open(double[] size) {
        return size[0] == 1 && size[1] == 1 && size[2] == 1;
    }

    private static void assertShutThroughout(Map<String, Object> clips, String name) {
        Map<String, Object> scale = object(object(object(object(clips.get(name)).get("bones")).get("eyes_bg")).get("scale"));
        for (double[] size : eyes(clips, name)) assertTrue(shut(size), name + ": the eyes open in the middle of sleep");
        List<String> times = new ArrayList<>(scale.keySet());
        assertEquals(0.0, Double.parseDouble(times.get(0)), name + ": the eye track starts at 0");
        assertEquals(number(object(clips.get(name)).get("animation_length")), Double.parseDouble(times.get(times.size() - 1)),
                name + ": the eye track ends with the clip");
    }

    @Test
    void theOldSleepLoopsKeepTheEyesShut() throws IOException {
        Map<String, Object> clips = clips(ANIMATIONS.resolve("base_villager.animation.json"));
        for (String name : OLD_LOOPS) assertShutThroughout(clips, name);
    }

    @Test
    void sittingDownShutsTheEyesAndGettingUpOpensThem() throws IOException {
        Map<String, Object> clips = clips(ANIMATIONS.resolve("base_villager.animation.json"));
        for (String name : CLOSING) {
            List<double[]> sizes = eyes(clips, name);
            assertTrue(open(sizes.get(0)), name + " starts awake");
            assertTrue(shut(sizes.get(sizes.size() - 1)), name + " ends asleep");
        }
        for (String name : OPENING) {
            List<double[]> sizes = eyes(clips, name);
            assertTrue(shut(sizes.get(0)), name + " starts asleep");
            assertTrue(open(sizes.get(sizes.size() - 1)), name + " ends awake");
        }
    }

    /**
     * Until round 11 the floor sit-down got 25 ticks in the game and the sleep track blends in for the first 12 (NpcEntity.SETTLE), so only
     * its first 0.65 s ever played. Lids that close later never closed: the eyes then shrank away inside the next clip's blend (seen in
     * the film of 12-24). Since round 11 the game waits 58 ticks (BedMoves.floorSitdownTicks) and the clip plays to its end; the early
     * lids stay as they are, so a client that is a little late still shows them shut.
     */
    @Test
    void theFloorSitDownHasItsEyesShutWhileItStillPlays() throws IOException {
        Map<String, Object> clips = clips(ANIMATIONS.resolve("base_villager.animation.json"));
        Map<String, Object> scale = object(object(object(object(clips.get("sitdown")).get("bones")).get("eyes_bg")).get("scale"));
        double shutAt = Double.NaN;
        for (Map.Entry<String, Object> key : scale.entrySet()) {
            if (number(list(key.getValue()).get(1)) == 0) {
                shutAt = Double.parseDouble(key.getKey());
                break;
            }
        }
        assertTrue(shutAt <= 0.6, "sitdown shuts the eyes at " + shutAt + " s, but the game cuts it at 0.65 s");
    }

    /** Every loop of the bed file whose name starts with bed_ and that loops is a way to lie asleep. */
    @Test
    void theNewSleepLoopsKeepTheEyesShut() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = clips(BED);
        for (Map.Entry<String, Object> clip : clips.entrySet()) {
            if (Boolean.TRUE.equals(object(clip.getValue()).get("loop")) && isSleepLoop(clip.getKey())) assertShutThroughout(clips, clip.getKey());
        }
    }

    /**
     * The floor sleep's own moves (round 11), once they are packed: the sit-down ends in the pose the loop sleeps in, eyes shut, and the
     * get-up starts there and ends awake. The loop follows the sit-down after a blend of only 2 ticks (BedMoves.FLOOR_JOIN), so eyes
     * that were still open at the sit-down's end would snap shut.
     */
    @Test
    void theNewFloorMovesShutAndOpenTheEyes() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = clips(BED);
        if (clips.containsKey("bed_floor_sitdown")) {
            List<double[]> sizes = eyes(clips, "bed_floor_sitdown");
            assertTrue(shut(sizes.get(sizes.size() - 1)), "bed_floor_sitdown ends asleep");
        }
        if (clips.containsKey("bed_floor_situp")) {
            List<double[]> sizes = eyes(clips, "bed_floor_situp");
            assertTrue(shut(sizes.get(0)), "bed_floor_situp starts asleep");
            assertTrue(open(sizes.get(sizes.size() - 1)), "bed_floor_situp ends awake");
        }
    }

    /**
     * The three merchants have a rig and clips of their own (animations/entity/*_merchant.animation.json, written by
     * tools/merchant/MerchantClips.java, never by hand). Asleep at the camp a merchant loops night_sleep_sit, in a guest bed night_lie
     * (VisitorEntity.restClip): both keep the eye sticker squashed to nothing from their first picture on. The tool writes a size that
     * never changes as one key at 0, which holds for the whole loop.
     */
    @Test
    void aMerchantAsleepHasItsEyesShut() throws IOException {
        for (String kind : MERCHANT_KINDS) {
            Map<String, Object> clips = clips(ANIMATIONS.resolve("entity").resolve(kind + "_merchant.animation.json"));
            for (String name : MERCHANT_SLEEP) {
                Object clip = clips.get(name);
                assertNotNull(clip, kind + " merchant has no clip " + name);
                assertEquals(Boolean.TRUE, object(clip).get("loop"), kind + " " + name + " is a loop");
                Object track = object(object(clip).get("bones")).get("eyes_bg");
                assertNotNull(track, kind + " merchant, " + name + ": no eye track (eyes_bg), he sleeps with his eyes open");
                Object sizes = object(track).get("scale");
                assertNotNull(sizes, kind + " merchant, " + name + ": the eye track has no size");
                Map<String, Object> scale = object(sizes);
                assertTrue(!scale.isEmpty(), kind + " " + name + ": an eye track without a key");
                assertEquals(0.0, Double.parseDouble(scale.keySet().iterator().next()), kind + " " + name + ": the eye track starts at 0");
                for (Object key : scale.values()) {
                    List<Object> xyz = list(key);
                    assertTrue(number(xyz.get(0)) == 0 && number(xyz.get(1)) == 0 && number(xyz.get(2)) == 0,
                            kind + " merchant, " + name + ": the eyes open in the middle of sleep");
                }
            }
        }
    }

    /**
     * A merchant's seat by the fire in the evening is an AWAKE seat (TravelerNight SEATED), and it is made of the very clips he sits down
     * to sleep with: night_sit_down, night_sit, night_get_up. So those never shut the eyes; the blend into the sleeping loop does.
     */
    @Test
    void aMerchantSittingAwakeByTheFireKeepsItsEyesOpen() throws IOException {
        for (String kind : MERCHANT_KINDS) {
            Map<String, Object> clips = clips(ANIMATIONS.resolve("entity").resolve(kind + "_merchant.animation.json"));
            for (String name : MERCHANT_AWAKE) {
                Object clip = clips.get(name);
                assertNotNull(clip, kind + " merchant has no clip " + name);
                Object track = object(object(clip).get("bones")).get("eyes_bg");
                if (track == null) continue;
                Object sizes = object(track).get("scale");
                if (sizes == null) continue;
                for (Object key : object(sizes).values()) {
                    assertTrue(number(list(key).get(1)) > 0, kind + " merchant, " + name + ": the eyes shut while he is awake");
                }
            }
        }
    }

    private static final List<String> MERCHANT_KINDS = List.of("mini", "mid", "large");
    /** Asleep sitting at the camp; asleep in a guest bed. */
    private static final List<String> MERCHANT_SLEEP = List.of("night_sleep_sit", "night_lie");
    /** Sitting down, sitting, getting up and warming the hands: awake, in the evening. */
    private static final List<String> MERCHANT_AWAKE = List.of("night_sit_down", "night_sit", "night_get_up", "night_warm");

    /** The ways to lie (round 2) and the floor sleep (round 11). */
    static boolean isSleepLoop(String clip) {
        return clip.equals("bed_back") || clip.startsWith("bed_side_") || clip.equals("bed_curled") || clip.equals("bed_sprawl")
                || clip.equals("bed_belly") || clip.equals("bed_floor_sleep");
    }

    private static double number(Object value) {
        return assertInstanceOf(Double.class, value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        return (Map<String, Object>) assertInstanceOf(Map.class, value);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return (List<Object>) assertInstanceOf(List.class, value);
    }

    /** Just enough JSON for these files, keys in file order: the unit tests have no gson (as in DruidClipsTest). */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) {
            this.text = text;
        }

        Object value() {
            char c = next();
            if (c == '{') {
                at++;
                Map<String, Object> map = new LinkedHashMap<>();
                while (next() != '}') {
                    if (text.charAt(at) == ',') at++;
                    String key = (String) value();
                    if (next() != ':') throw new IllegalStateException("no : at " + at);
                    at++;
                    if (map.put(key, value()) != null) throw new IllegalStateException(key + " twice at " + at);
                }
                at++;
                return map;
            }
            if (c == '[') {
                at++;
                List<Object> list = new ArrayList<>();
                while (next() != ']') {
                    if (text.charAt(at) == ',') at++;
                    list.add(value());
                }
                at++;
                return list;
            }
            if (c == '"') {
                int end = text.indexOf('"', at + 1);
                String word = text.substring(at + 1, end);
                at = end + 1;
                return word;
            }
            int from = at;
            while (at < text.length() && ",]} \r\n\t".indexOf(text.charAt(at)) < 0) at++;
            String word = text.substring(from, at);
            return word.equals("true") || word.equals("false") ? (Object) Boolean.valueOf(word) : Double.valueOf(word);
        }

        /** The next character that is not a blank; {@code at} stands on it. */
        private char next() {
            while (Character.isWhitespace(text.charAt(at))) at++;
            return text.charAt(at);
        }
    }
}
