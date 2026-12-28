package com.alex.test.village.golem.copper;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The copper golem's clip file (written by tools/copper) holds what the server asks for, as long as the server thinks. */
class CopperClipsTest {

    private static final String ASSETS = "src/main/resources/assets/towntopia/";
    private static final List<String> WALKS = List.of("idle", "idle_load", "walk", "walk_load", "run", "walk_stiff");

    private static Map<String, Object> clips() throws IOException {
        return in(new Json(Files.readString(Path.of(ASSETS + "animations/copper_golem.animation.json"))).value(), "animations");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private static Map<String, Object> in(Object value, String name) {
        return map(map(value).get(name));
    }

    @Test
    void everyMoveHasItsClipOfTheSameLength() throws IOException {
        Map<String, Object> clips = clips();
        for (CopperMove move : CopperMove.values()) {
            if (move == CopperMove.NONE) continue;
            for (int pose = 0; pose < (move == CopperMove.FREEZE ? CopperMove.POSES : 1); pose++) {
                Object clip = clips.get(move.clip(pose));
                assertNotNull(clip, move.clip(pose));
                assertEquals(move.ticks / 20.0, (Double) map(clip).get("animation_length"), 1e-9, move.clip(pose));
                assertTrue(move.does < move.ticks, move.name());
            }
        }
        for (String name : WALKS) assertTrue(clips.containsKey(name), name);
    }

    /** GeckoLib does not sort keys: one out of order breaks the clip, a late 0 every clip in the game. */
    @Test
    void keysAreInOrderFromTheFirstToTheLastTick() throws IOException {
        for (Map.Entry<String, Object> clip : clips().entrySet()) {
            double length = (Double) map(clip.getValue()).get("animation_length");
            for (Map.Entry<String, Object> bone : in(clip.getValue(), "bones").entrySet())
                for (Map.Entry<String, Object> channel : map(bone.getValue()).entrySet()) {
                    String where = clip.getKey() + " " + bone.getKey() + " " + channel.getKey();
                    double last = -1;
                    for (String key : map(channel.getValue()).keySet()) {
                        double time = Double.parseDouble(key);
                        assertTrue(last < 0 ? time == 0 : time > last, where + " at " + key);
                        last = time;
                    }
                    assertEquals(length, last, 1e-9, where);
                }
        }
    }

    @Test
    void everyAgeHasItsSkin() {
        for (CopperAge age : CopperAge.values()) for (String of : new String[]{"", "_eyes"})
            assertTrue(Files.exists(Path.of(ASSETS + "textures/entity/copper_golem/" + age.name().toLowerCase(Locale.ROOT) + of + ".png")), age.name() + of);
    }

    /** Just enough of JSON, names in the order of the file: the tests have no library for it. */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) {
            this.text = text;
        }

        private char next() {
            while (Character.isWhitespace(text.charAt(at))) at++;
            return text.charAt(at);
        }

        private String string() {
            int end = text.indexOf('"', ++at);
            String said = text.substring(at, end);
            at = end + 1;
            return said;
        }

        Object value() {
            char first = next();
            if (first == '"') return string();
            if (first == '{' || first == '[') {
                Map<String, Object> named = new LinkedHashMap<>();
                List<Object> listed = new ArrayList<>();
                at++;
                while (next() != '}' && text.charAt(at) != ']') {
                    if (first == '{') {
                        String name = string();
                        next();
                        at++;
                        assertTrue(named.put(name, value()) == null, "twice: " + name);
                    } else listed.add(value());
                    if (next() == ',') at++;
                }
                at++;
                return first == '{' ? named : listed;
            }
            int from = at;
            while (",]} \r\n".indexOf(text.charAt(at)) < 0) at++;
            String word = text.substring(from, at);
            return word.equals("true") || word.equals("false") ? (Object) Boolean.valueOf(word) : Double.valueOf(word);
        }
    }
}
