package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The everyday clips as shipped against the numbers the game goes by (tools/everyday/Pack.java writes both files). */
class EverydayClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Map<String, Object> CLIPS = object(read(ASSETS.resolve("animations/everyday.animation.json")).get("animations"));

    private static Map<String, Object> read(Path file) {
        try {
            return object(new Json(Files.readString(file)).value());
        } catch (IOException e) {
            throw new AssertionError(file + ": " + e, e);
        }
    }

    private static int ticks(String clip, boolean loop) {
        assertTrue(CLIPS.containsKey(clip), "no clip " + clip);
        Map<String, Object> json = object(CLIPS.get(clip));
        assertEquals(loop, String.valueOf(json.get("loop")).equals("true"), clip + " loop");
        return (int) Math.round(number(json.get("animation_length")) * 20);
    }

    @Test
    void everyClipIsThereAsLongAsTheGameThinks() {
        Set<String> used = new TreeSet<>();
        for (StandStyle.Stand s : StandStyle.Stand.values()) { ticks(s.clip, true); used.add(s.clip); }
        for (StandStyle.Sit s : StandStyle.Sit.values()) { ticks(s.clip, true); used.add(s.clip); }
        for (StandStyle.Moment m : StandStyle.Moment.values()) {
            assertEquals(m.ticks, ticks(m.clip, false), m.clip);
            used.add(m.clip);
        }
        for (StandStyle.SeatMoment m : StandStyle.SeatMoment.values()) {
            assertEquals(m.ticks, ticks(m.clip, false), m.clip);
            used.add(m.clip);
        }
        for (SeatWork w : SeatWork.values()) {
            assertEquals(w.ticks, ticks(w.clip, w != SeatWork.DRINK), w.clip);
            used.add(w.clip);
        }
        for (String clip : new String[]{RainWalk.ARM, RainWalk.HUNCH, RainWalk.END}) {
            assertEquals(clip.equals(RainWalk.END) ? 20 : 40, ticks(clip, true), clip);
            used.add(clip);
        }
        for (EatStyle e : EatStyle.values()) for (String clip : new String[]{e.clip, e.clip + "_sit"}) {
            assertEquals(EatStyle.TICKS, ticks(clip, false), clip);
            used.add(clip);
        }
        // VillagerAnimationState.ADMIRE_TICKS is the gesture track's 6 of blend and these.
        for (String clip : new String[]{"admire_nod", "admire_back"}) { assertEquals(68, ticks(clip, false), clip); used.add(clip); }
        for (ChairWay way : ChairWay.values()) for (ChairWay.Style style : ChairWay.Style.values()) for (boolean child : new boolean[]{false, true}) {
            String down = way.downClip(child, style), up = way.upClip(child, style);
            assertEquals(way.downTicks(child), ticks(down, false), down);
            assertEquals(way.upTicks(), ticks(up, false), up);
            used.add(down);
            used.add(up);
        }
        for (ShortMove m : ShortMove.values()) {
            if (m.where == ShortMove.Where.WALKING) {
                for (boolean right : new boolean[]{false, true}) {
                    String clip = m.clip(false, right);
                    assertEquals(m.ticks, ticks(clip, false), clip);
                    // Over the walk: nothing that would take the legs or the bob from it.
                    for (String bone : new String[]{"body", "left_leg", "left_shin", "right_leg", "right_shin"})
                        assertFalse(object(object(CLIPS.get(clip)).get("bones")).containsKey(bone), clip + " " + bone);
                    used.add(clip);
                }
                continue;
            }
            for (boolean seated : new boolean[]{false, true}) {
                if (m.where == (seated ? ShortMove.Where.STANDING : ShortMove.Where.SEATED)) continue;
                for (boolean right : new boolean[]{false, true}) {
                    String clip = m.clip(seated, right);
                    assertEquals(m.ticks, ticks(clip, false), clip);
                    used.add(clip);
                }
            }
        }
        assertEquals(used, new TreeSet<>(CLIPS.keySet()), "clips nobody plays, or missing");
    }

    /** The body's turn round itself at a clip's first or last key, in degrees; 0 when the clip says nothing of it. */
    private static double turned(String clip, boolean last) {
        Object body = object(object(CLIPS.get(clip)).get("bones")).get("body");
        Object keys = body == null ? null : object(body).get("rotation");
        if (keys == null) return 0;
        List<Object> all = new ArrayList<>(object(keys).values());
        return number(((List<?>) all.get(last ? all.size() - 1 : 0)).get(1));
    }

    /** What the drawing adds to the clip (ChairArrival, ChairRise) fits the way the clip itself is turned: else half a turn in one frame. */
    @Test
    void theChairClipsBeginAndEndFacingTheWayTheGameThinks() {
        for (ChairWay way : ChairWay.values()) for (ChairWay.Style style : ChairWay.Style.values()) for (boolean child : new boolean[]{false, true}) {
            String down = way.downClip(child, style), up = way.upClip(child, style);
            assertEquals(0, Math.floorMod(Math.round(turned(down, false) - way.facesDown(child)), 360), down);
            assertEquals(0, turned(down, true), 0.5, down);
            assertEquals(0, turned(up, false), 0.5, up);
            assertEquals(0, Math.floorMod(Math.round(turned(up, true) - way.faces), 360), up);
        }
        // What follows takes the clip's turn off at once.
        for (StandStyle.Stand s : StandStyle.Stand.values())
            assertTrue(object(object(object(CLIPS.get(s.clip)).get("bones")).get("body")).containsKey("rotation"), s.clip);
    }

    /** GeckoLib does not sort the keys, and a key without a point can be read out of order. */
    @Test
    void keysAreInOrder() {
        for (Map.Entry<String, Object> clip : CLIPS.entrySet())
            for (Map.Entry<String, Object> bone : object(object(clip.getValue()).get("bones")).entrySet())
                for (Map.Entry<String, Object> channel : object(bone.getValue()).entrySet()) {
                    float last = -1f;
                    for (String key : object(channel.getValue()).keySet()) {
                        String where = clip.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key;
                        assertTrue(key.contains("."), where);
                        assertTrue(Float.parseFloat(key) > last, where);
                        last = Float.parseFloat(key);
                    }
                }
    }

    /** Food in the hand while it is bitten, and gone (or an empty bowl) after the last of it. */
    @Test
    void theFoodIsThereForEveryBite() {
        for (EatStyle e : EatStyle.values()) for (String clip : new String[]{e.clip, e.clip + "_sit"}) {
            Map<String, Object> path = read(ASSETS.resolve("everyday_props/" + clip + ".json"));
            List<?> rows = assertInstanceOf(List.class, path.get("rows"));
            int from = (int) number(path.get("from")), to = from + rows.size() - 1;
            for (Object row : rows) assertEquals(8, assertInstanceOf(List.class, row).size(), clip);
            for (int bite : e.bites()) assertTrue(bite > from && bite <= to + 1, clip + " bites at " + bite + ", food " + from + " to " + to);
            assertTrue(to < EatStyle.TICKS, clip + ": food to the end");
        }
    }

    @Test
    void foodsAreEatenTheirOwnWay() {
        assertEquals(EatStyle.BOWL, EatStyle.of("mushroom_stew", false, true, false, false));
        assertEquals(EatStyle.DRINK, EatStyle.of("honey_bottle", true, false, false, true));
        assertEquals(EatStyle.YUCK, EatStyle.of("rotten_flesh", false, false, true, false));
        assertEquals(EatStyle.GNAW, EatStyle.of("cooked_beef", false, false, false, false));
        assertEquals(EatStyle.NIBBLE, EatStyle.of("sweet_berries", false, false, false, false));
        assertEquals(EatStyle.SAVOUR, EatStyle.of("golden_apple", false, false, false, true));
        assertEquals(EatStyle.BITE, EatStyle.of("bread", false, false, false, false));
        assertEquals(EatStyle.BITE, EatStyle.of("some_mods_sandwich", false, false, false, false));
    }

    private static double number(Object value) {
        return assertInstanceOf(Double.class, value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        return (Map<String, Object>) assertInstanceOf(Map.class, value);
    }

    /** Just enough JSON for these files, keys in file order: the unit tests have no gson (as in BedMovesTest). */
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
