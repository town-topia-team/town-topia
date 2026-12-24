package com.alex.test.village.villagers.druid;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The druid's clips as they ship (tools/druid) against what the code times its work by. */
class DruidClipsTest {
    private static final Path FILE = Path.of("src/main/resources/assets/towntopia/geckolib/animations/druid_animations.animation.json");

    private static Map<String, Object> clips() throws Exception {
        return object(object(new Json(Files.readString(FILE)).value()).get("animations"));
    }

    private static double length(Object clip) {
        return (Double) object(clip).get("animation_length");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        return (Map<String, Object>) assertInstanceOf(Map.class, value);
    }

    /** Just enough JSON for this file, keys in file order: the unit tests have no gson. */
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

    @Test
    void everyMoveHasItsClipAndNothingElseIsInTheFile() throws Exception {
        Set<String> wanted = new TreeSet<>();
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (state.isDruidWork()) wanted.add(state.name().toLowerCase(Locale.ROOT));
        }
        assertEquals(16, wanted.size());
        assertEquals(wanted, new TreeSet<>(clips().keySet()));
    }

    @Test
    void clipsAreAsLongAsTheCodeThinks() throws Exception {
        Map<String, Object> clips = clips();
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isDruidWork()) continue;
            String name = state.name().toLowerCase(Locale.ROOT);
            assertEquals(VillagerAnimationState.cycleTicks(state), length(clips.get(name)) * 20, 0.01, name);
            assertTrue(state.druidHitTick() < VillagerAnimationState.cycleTicks(state), name);
        }
    }

    /** GeckoLib takes keyframes in the order of the file, and one broken number there stops every villager's clips. */
    @Test
    void keysAreInOrderAndAreNumbers() throws Exception {
        int keys = 0;
        for (var clip : clips().entrySet()) {
            double length = length(clip.getValue());
            for (var bone : object(object(clip.getValue()).get("bones")).entrySet()) {
                for (var channel : object(bone.getValue()).entrySet()) {
                    if (!(channel.getValue() instanceof Map<?, ?>)) continue;
                    double last = -1;
                    for (var key : object(channel.getValue()).entrySet()) {
                        String what = clip.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key.getKey();
                        double time = Double.parseDouble(key.getKey());
                        assertTrue(time > last && time <= length + 1e-3, what);
                        last = time;
                        List<?> values = assertInstanceOf(List.class, key.getValue(), what);
                        assertEquals(3, values.size(), what);
                        for (Object v : values) assertTrue(Double.isFinite(assertInstanceOf(Double.class, v, what)), what);
                        keys++;
                    }
                }
            }
        }
        assertTrue(keys > 1000, "only " + keys + " keys read");
    }

    @Test
    void theMagicKnowsWhereEveryFistIs() {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isDruidWork()) continue;
            for (int tick = -VillagerAnimationState.WORK_BLEND_TICKS; tick <= VillagerAnimationState.cycleTicks(state) + 40; tick++) {
                for (boolean right : new boolean[]{true, false}) {
                    float[] fist = DruidHands.at(state, tick, right);
                    assertNotNull(fist, state + " has no path: run tools/druid/Pack.java");
                    assertTrue(Math.abs(fist[0]) < 18 && fist[1] > -4 && fist[1] < 35.9 && Math.abs(fist[2]) < 23.9,
                            state + " " + tick + ": " + java.util.Arrays.toString(fist));
                }
            }
        }
        assertEquals(null, DruidHands.at(VillagerAnimationState.DANCE, 0, true));
    }
}
