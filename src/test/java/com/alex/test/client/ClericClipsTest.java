package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.cleric.ClericMoves;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cleric's moves and its patients' as they ship (tools/cleric, packed by Pack.java) against what the code counts on. */
class ClericClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Path CLIPS = ASSETS.resolve("animations/cleric.animation.json");

    private static VillagerAnimationState state(String clip) {
        return VillagerAnimationState.valueOf(clip.toUpperCase(Locale.ROOT));
    }

    private static Set<String> moves() {
        Set<String> moves = new TreeSet<>();
        for (VillagerAnimationState s : VillagerAnimationState.values()) if (s.isClericWork() || s.isClericPatient() || s.isPatientInBed()) moves.add(s.name().toLowerCase(Locale.ROOT));
        return moves;
    }

    private static Map<String, Object> clips() throws IOException {
        return object(object(new Json(Files.readString(CLIPS)).value()).get("animations"));
    }

    @Test
    void everyMoveHasItsClipAsLongAsTheCodeWaitsForIt() throws IOException {
        assertEquals(moves(), new TreeSet<>(clips().keySet()), "run tools/cleric/Pack.java");
        for (var entry : clips().entrySet()) {
            Map<String, Object> clip = object(entry.getValue());
            VillagerAnimationState state = state(entry.getKey());
            double length = number(clip.get("animation_length"));
            assertEquals(ClericMoves.ticks(state), length * 20, 0.01, entry.getKey());
            assertEquals(ClericMoves.ticks(state), VillagerAnimationState.cycleTicks(state), entry.getKey());
            assertEquals(state.isClericLoop() ? (Object) true : "hold_on_last_frame", clip.get("loop"), entry.getKey());
            for (var bone : object(clip.get("bones")).entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                double last = -1;
                for (String key : object(channel.getValue()).keySet()) {
                    String what = entry.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key;
                    double time = Double.parseDouble(key);
                    assertTrue(key.matches("\\d+\\.\\d+") && (last < 0 ? time == 0 : time > last && time <= length + 1e-4), what);
                    last = time;
                }
            }
        }
    }

    @Test
    void everyTrackIsAsLongAsItsClipAndItsThingsAreThere() throws IOException {
        String drawn = Files.readString(Path.of("src/main/java/com/alex/test/client/CookProps.java"));
        try (Stream<Path> files = Files.list(ASSETS.resolve("cleric_props"))) {
            for (Path file : files.toList()) {
                String clip = file.getFileName().toString().replace(".json", "");
                Map<String, Object> track = object(new Json(Files.readString(file)).value());
                assertEquals(clip, track.get("clip"));
                assertEquals(state(clip).getId(), number(track.get("id")), clip);
                assertEquals(ClericMoves.ticks(state(clip)), number(track.get("length")) * 20, 0.01, clip);
                for (Object p : list(track.get("props"))) {
                    Map<String, Object> prop = object(p);
                    // "item": what the villager is given to hold (NpcEntity.setCookProp), no model of its own.
                    if (!prop.get("model").equals("item")) {
                        assertTrue(drawn.contains("\"cleric_prop/" + prop.get("model") + "\""), clip + " " + prop.get("model"));
                        assertTrue(Files.exists(ASSETS.resolve("models/cleric_prop/" + prop.get("model") + ".json")), clip + " " + prop.get("model"));
                    }
                    assertEquals(ClericMoves.ticks(state(clip)) + 1, list(prop.get("frames")).size(), clip);
                }
            }
        }
    }

    /** The bottle that flies takes over from the one in the hand: there on the tick it is let go, gone on the next. */
    @Test
    void theBottleLeavesTheHandOnTheTickItFlies() throws IOException {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!ClericMoves.isThrow(state) && state != VillagerAnimationState.CLERIC_THROW_HARD) continue;
            int release = state == VillagerAnimationState.CLERIC_THROW_HARD ? ClericMoves.HARD_RELEASE : ClericMoves.THROW_RELEASE;
            String clip = state.name().toLowerCase(Locale.ROOT);
            boolean before = false, after = false;
            for (Object p : list(object(new Json(Files.readString(ASSETS.resolve("cleric_props/" + clip + ".json"))).value()).get("props"))) {
                List<Object> rows = list(object(p).get("frames"));
                before |= number(list(rows.get(release)).get(7)) > 0;
                after |= number(list(rows.get(release + 1)).get(7)) > 0;
            }
            assertTrue(before && !after, clip);
        }
    }

    @Test
    void theThrowsComeEquallyOftenAndNeverTwiceRunning() {
        ClericMoves.Deck deck = ClericMoves.Deck.ofThrows();
        java.util.Random random = new java.util.Random(7);
        Map<VillagerAnimationState, Integer> count = new java.util.EnumMap<>(VillagerAnimationState.class);
        VillagerAnimationState last = null;
        for (int i = 0; i < 300; i++) {
            VillagerAnimationState next = deck.next(random::nextInt);
            assertTrue(next != last && ClericMoves.isThrow(next), i + ": " + next);
            count.merge(last = next, 1, Integer::sum);
        }
        assertEquals(Set.of(100), Set.copyOf(count.values()));
        assertEquals(3, count.size());
    }

    /** Read as text: these classes need GeckoLib and Minecraft, which are not here. */
    @Test
    void theGameKnowsTheFile() throws IOException {
        assertTrue(Files.readString(Path.of("src/main/java/com/alex/test/client/VillagerGeoModel.java")).contains("animations/cleric.animation.json"));
    }

    // ---------------------------------------------------------------- reading

    private static double[] numbers(Object value, int count, String what) {
        List<Object> list = list(value);
        assertEquals(count, list.size(), what);
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = number(list.get(i));
            assertTrue(Double.isFinite(out[i]), what);
        }
        return out;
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
