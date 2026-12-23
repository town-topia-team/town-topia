package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.teacher.TeachMoves;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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

/** The Teacher's moves as they ship (tools/teacher, put in by tools/teacher/splice.sh) against what the code counts on. */
class TeacherClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Path CLIPS = ASSETS.resolve("animations/teacher_animations.animation.json");
    /** What a lesson can be about (SchoolSubjects.PROPS), by registry path. */
    private static final List<String> THINGS = List.of("iron_hoe", "iron_axe", "iron_pickaxe", "bread", "iron_ingot", "iron_sword", "bow",
            "golden_apple", "note_block", "wheat", "beef", "oak_sapling", "book", "emerald", "brick");

    private static VillagerAnimationState state(String clip) {
        return VillagerAnimationState.valueOf(clip.toUpperCase(Locale.ROOT));
    }

    private static Set<String> moves() {
        Set<String> moves = new TreeSet<>();
        for (VillagerAnimationState state : VillagerAnimationState.values()) if (state.isTeacherWork()) moves.add(state.name().toLowerCase(Locale.ROOT));
        return moves;
    }

    private static Map<String, Object> clips() throws IOException {
        return object(object(new Json(Files.readString(CLIPS)).value()).get("animations"));
    }

    private static Map<String, Object> track(String clip) throws IOException {
        return object(new Json(Files.readString(ASSETS.resolve("teacher_props/" + clip + ".json"))).value());
    }

    @Test
    void everyMoveHasItsClipAndItsTrackAndNothingElseIsThere() throws IOException {
        assertEquals(moves(), new TreeSet<>(clips().keySet()), "run tools/teacher/splice.sh");
        Set<String> tracks = new TreeSet<>(), wanted = moves();
        wanted.remove("teach_watch");                       // empty hands
        try (Stream<Path> files = Files.list(ASSETS.resolve("teacher_props"))) {
            files.forEach(f -> tracks.add(f.getFileName().toString().replace(".json", "")));
        }
        assertEquals(wanted, tracks);
    }

    /** GeckoLib takes the keys in the order of the file; the clock tells the client which clip it is and how far in. */
    @Test
    void theClipsAreAsLongAsTheStatesAndTheirKeysAreInOrder() throws IOException {
        for (var entry : clips().entrySet()) {
            Map<String, Object> clip = object(entry.getValue());
            VillagerAnimationState state = state(entry.getKey());
            double length = number(clip.get("animation_length"));
            assertEquals(VillagerAnimationState.cycleTicks(state), length * 20, 0.01, entry.getKey());
            assertEquals(state.isTeacherLoop() ? (Object) true : "hold_on_last_frame", clip.get("loop"), entry.getKey());
            for (var bone : object(clip.get("bones")).entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                double last = -1;
                for (var key : object(channel.getValue()).entrySet()) {
                    String what = entry.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key.getKey();
                    assertTrue(key.getKey().matches("\\d+\\.\\d+"), what);
                    double time = Double.parseDouble(key.getKey());
                    assertTrue(last < 0 ? time == 0 : time > last && time <= length + 1e-4, what);
                    last = time;
                    double[] at = numbers(key.getValue(), 3, what);
                    if (bone.getKey().equals("pick_item_r"))
                        assertTrue(Math.abs(at[0] - time) < 1e-4 && at[1] == 1 && at[2] == state.getId() * 10, what + " " + Arrays.toString(at));
                }
                assertTrue(last >= 0 && (!bone.getKey().equals("pick_item_r") || Math.abs(last - length) < 1e-4), entry.getKey() + " " + bone.getKey());
            }
            assertTrue(object(clip.get("bones")).containsKey("pick_item_r"), entry.getKey() + " has no clock");
        }
    }

    /** One lesson move follows another with no blend (TeachMoves.flows): all of them begin and end in the same pose. */
    @Test
    void theLessonMovesMeetInOnePose() throws IOException {
        Map<String, double[]> pose = null;
        for (var entry : clips().entrySet()) {
            if (!state(entry.getKey()).isTeacherLesson()) continue;
            assertTrue(TeachMoves.flows(state(entry.getKey()), VillagerAnimationState.TEACH_SHOW));
            for (boolean end : new boolean[]{false, true}) {
                Map<String, double[]> here = new LinkedHashMap<>();
                for (var bone : object(object(entry.getValue()).get("bones")).entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                    if (bone.getKey().equals("pick_item_r")) continue;
                    List<Object> keys = new ArrayList<>(object(channel.getValue()).values());
                    here.put(bone.getKey() + " " + channel.getKey(), numbers(keys.get(end ? keys.size() - 1 : 0), 3, entry.getKey()));
                }
                if (pose == null) pose = here;
                Set<String> all = new TreeSet<>(pose.keySet());
                all.addAll(here.keySet());
                for (String key : all) for (int i = 0; i < 3; i++)
                    assertEquals(pose.getOrDefault(key, new double[3])[i], here.getOrDefault(key, new double[3])[i], key.endsWith("rotation") ? 1 : 0.3,
                            entry.getKey() + (end ? " ends" : " begins") + " elsewhere: " + key);
            }
        }
    }

    @Test
    void everyTrackReadsAndItsThingsAreThere() throws IOException {
        String drawn = Files.readString(Path.of("src/main/java/com/alex/test/client/CookProps.java"));
        for (String clip : clips().keySet()) {
            if (clip.equals("teach_watch")) continue;
            Map<String, Object> track = track(clip);
            int ticks = VillagerAnimationState.cycleTicks(state(clip));
            assertEquals(clip, track.get("clip"));
            assertEquals(state(clip).getId(), number(track.get("id")), clip);
            assertEquals(20, number(track.get("fps")), clip);
            assertEquals(ticks, number(track.get("length")) * 20, 0.01, clip);
            for (Object p : list(track.get("props"))) {
                Map<String, Object> prop = object(p);
                String model = (String) prop.get("model"), what = clip + " " + model;
                if (!model.equals("item")) {
                    assertTrue(drawn.contains("\"teacher_prop/" + model + "\""), what);
                    Path file = ASSETS.resolve("models/teacher_prop/" + model + ".json");
                    for (Object picture : object(object(new Json(Files.readString(file)).value()).get("textures")).values()) {
                        String[] name = ((String) picture).split(":");
                        assertTrue(name[0].equals("minecraft") || Files.exists(ASSETS.resolve("textures/" + name[1] + ".png")), what + " wants " + picture);
                    }
                }
                List<Object> rows = list(prop.get("frames"));
                assertEquals(ticks + 1, rows.size(), what);
                for (Object row : rows) {
                    double[] at = numbers(row, 9, what);
                    assertEquals(1, Math.sqrt(at[3] * at[3] + at[4] * at[4] + at[5] * at[5] + at[6] * at[6]), 1e-3, what + " turn");
                }
            }
        }
    }

    /** Whatever the lesson is about, he has that thing in his left hand and the stick in his right where the lesson moves meet. */
    @Test
    void theLessonsThingIsInHisHandWhereTheMovesMeet() throws IOException {
        for (String thing : THINGS) {
            double[] first = null;
            for (String clip : clips().keySet()) {
                if (!state(clip).showsLessonThing()) continue;
                List<Object> props = list(track(clip).get("props"));
                int end = VillagerAnimationState.cycleTicks(state(clip));
                for (int frame : new int[]{0, end}) {
                    String what = thing + " in " + clip + " at " + frame;
                    int things = 0, sticks = 0;
                    for (Object p : props) {
                        Map<String, Object> prop = object(p);
                        double[] at = numbers(list(prop.get("frames")).get(frame), 9, what);
                        if (at[7] <= 0 || !shows(prop, thing)) continue;
                        if (prop.get("model").equals("pointer")) sticks++;
                        if (!prop.get("model").equals("item")) continue;
                        things++;
                        assertEquals("left", prop.get("hand"), what);
                        assertEquals(1, at[8], what + " is loose");
                        if (!state(clip).isTeacherLesson()) continue;
                        if (first == null) first = at;
                        assertEquals(first[7], at[7], 1e-3, what + " size");
                        assertEquals(1, Math.abs(at[3] * first[3] + at[4] * first[4] + at[5] * first[5] + at[6] * first[6]), 1e-3, what + " turn");
                    }
                    assertEquals(1, things, what + ": how often");
                    assertEquals(1, sticks, what + ": sticks");
                }
            }
        }
    }

    private static boolean shows(Map<String, Object> prop, String thing) {
        String when = prop.get("when") instanceof String s ? s : "";
        if (when.isEmpty()) return true;
        boolean unless = when.startsWith("!");
        return Set.of(when.substring(unless ? 1 : 0).split(",")).contains(thing) != unless;
    }

    /** Read as text: these classes need GeckoLib and Minecraft, which are not here. */
    @Test
    void theGameKnowsHisFileAndThePreviewShowsEveryMove() throws IOException {
        String code = Files.readString(Path.of("src/main/java/com/alex/test/animation/ProfessionAnimationPreview.java"));
        String listed = code.substring(code.indexOf("TEACHER_CLIPS = "), code.indexOf(".map(", code.indexOf("TEACHER_CLIPS = ")));
        for (String move : moves()) assertTrue(listed.matches("(?s).*\\." + move.toUpperCase(Locale.ROOT) + "\\b.*"), move + " is not in TEACHER_CLIPS");
        for (String file : List.of("client/VillagerGeoModel.java", "entity/NpcEntity.java"))
            assertTrue(Files.readString(Path.of("src/main/java/com/alex/test/" + file)).contains("animations/teacher_animations.animation.json"), file);
        String subjects = Files.readString(Path.of("src/main/java/com/alex/test/village/villagers/teacher/SchoolSubjects.java"));
        for (String thing : THINGS) assertTrue(subjects.contains("Items." + thing.toUpperCase(Locale.ROOT) + ")"), thing);
        assertEquals(THINGS.size(), subjects.split("PROPS\\.put\\(", -1).length - 1, "a new subject: is its thing held right, and how does he act it out?");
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
