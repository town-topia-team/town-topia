package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.brain.LibraryMoves;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The readers' moves as they ship (tools/library, put in by its pack) against what the code counts on. Skipped until they are packed. */
class LibraryClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Path CLIPS = ASSETS.resolve("animations/library.animation.json");
    /** A reader wants every one of these; the walk's clip is only an arm. */
    private static final Set<String> SEATED_BONES = Set.of("left_arm", "right_arm", "left_leg", "right_leg", "hips", "head", "body");

    /** Every clip there is to be, with its state. */
    private static Map<String, VillagerAnimationState> wanted() {
        Map<String, VillagerAnimationState> wanted = new TreeMap<>();
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isLibraryMove()) continue;
            if (LibraryMoves.hasStanding(state)) wanted.put(LibraryMoves.clip(state, false), state);
            if (LibraryMoves.hasSeated(state)) wanted.put(LibraryMoves.clip(state, true), state);
        }
        return wanted;
    }

    private static boolean isSeated(String clip, VillagerAnimationState state) {
        return clip.endsWith("_sit") || !LibraryMoves.hasStanding(state);
    }

    private static Map<String, Object> clips() throws IOException {
        assumeTrue(Files.exists(CLIPS), "the clips are not packed yet");
        return object(object(new Json(Files.readString(CLIPS)).value()).get("animations"));
    }

    @Test
    void theTableNamesTheContractsClips() {
        Set<String> names = wanted().keySet();
        assertEquals(32 + 20, names.size());     // 32 moves, 20 of them also on a chair (tools/library/CONTRACT.md)
        assertTrue(names.containsAll(Set.of("lib_browse", "lib_carry", "lib_calm", "lib_calm_sit", "lib_show_l", "lib_lean_r", "lib_shh_l", "lib_shh_l_sit")));
    }

    @Test
    void everyMoveHasItsClipAndItsTrackAndNothingElseIsThere() throws IOException {
        assertEquals(wanted().keySet(), new TreeSet<>(clips().keySet()), "run the pack of tools/library");
        Set<String> tracks = new TreeSet<>();
        try (Stream<Path> files = Files.list(ASSETS.resolve("library_props"))) {
            files.forEach(f -> tracks.add(f.getFileName().toString().replace(".json", "")));
        }
        assertEquals(wanted().keySet(), tracks);
    }

    /** GeckoLib takes the keys in the order of the file; the clock tells the client which clip it is and how far in. */
    @Test
    void theClipsAreAsLongAsTheTableAndTheirKeysAreInOrder() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (var entry : clips().entrySet()) {
            Map<String, Object> clip = object(entry.getValue());
            VillagerAnimationState state = wanted().get(entry.getKey());
            double length = number(clip.get("animation_length"));
            int ticks = LibraryMoves.ticks(state, isSeated(entry.getKey(), state));
            if (Math.abs(ticks - length * 20) > 0.01) wrong.add(entry.getKey() + " is " + length * 20 + " ticks, LibraryMoves says " + ticks);
            assertEquals(state.isLibraryLoop() ? (Object) true : "hold_on_last_frame", clip.get("loop"), entry.getKey());
            Map<String, Object> bones = object(clip.get("bones"));
            for (var bone : bones.entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                double last = -1;
                for (var key : object(channel.getValue()).entrySet()) {
                    String what = entry.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key.getKey();
                    assertTrue(key.getKey().matches("\\d+\\.\\d+"), what);
                    double time = Double.parseDouble(key.getKey());
                    assertTrue(last < 0 ? time == 0 : time > last && time <= length + 1e-4, what);
                    last = time;
                    double[] at = numbers(key.getValue(), 3, what);
                    if (bone.getKey().equals("pick_item_r"))
                        assertTrue(Math.abs(at[0] - time) < 1e-4 && at[1] == 1 && at[2] == state.getId() * 10, what);
                }
            }
            assertTrue(bones.containsKey("pick_item_r"), entry.getKey() + " has no clock");
            if (isSeated(entry.getKey(), state)) assertTrue(bones.keySet().containsAll(SEATED_BONES), entry.getKey() + " lets the sit through");
            if (state == VillagerAnimationState.LIB_CARRY) assertEquals(Set.of("left_arm", "bone", "pick_item_r"), bones.keySet(), "only the arm, over the walk");
        }
        assertEquals(List.of(), wrong, "put these lengths in the table of LibraryMoves");
    }

    /** The reading moves follow each other in two ticks: all of them begin and end in the same pose, on a chair and off it. */
    @Test
    void theReadingMovesMeetInOnePose() throws IOException {
        Map<String, Object> clips = clips();
        for (boolean seated : new boolean[]{false, true}) {
            Map<String, double[]> pose = null;
            String first = null;
            for (var entry : clips.entrySet()) {
                VillagerAnimationState state = wanted().get(entry.getKey());
                if (!state.isReadingPose() && state != VillagerAnimationState.LIB_DONE || isSeated(entry.getKey(), state) != seated) continue;
                for (boolean end : new boolean[]{false, true}) {
                    if (!end && state == VillagerAnimationState.LIB_SETTLE || end && state == VillagerAnimationState.LIB_DONE) continue;
                    Map<String, double[]> here = new LinkedHashMap<>();
                    for (var bone : object(object(entry.getValue()).get("bones")).entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                        if (bone.getKey().equals("pick_item_r") || channel.getKey().equals("scale")) continue;
                        List<Object> keys = new ArrayList<>(object(channel.getValue()).values());
                        here.put(bone.getKey() + " " + channel.getKey(), numbers(keys.get(end ? keys.size() - 1 : 0), 3, entry.getKey()));
                    }
                    if (pose == null) {
                        pose = here;
                        first = entry.getKey();
                    }
                    Set<String> all = new TreeSet<>(pose.keySet());
                    all.addAll(here.keySet());
                    for (String key : all) for (int i = 0; i < 3; i++) {
                        double off = pose.getOrDefault(key, new double[3])[i] - here.getOrDefault(key, new double[3])[i];
                        if (key.endsWith("rotation")) off = Math.IEEEremainder(off, 360);
                        assertEquals(0, off, key.endsWith("rotation") ? 3 : 0.5, entry.getKey() + (end ? " ends" : " begins") + " elsewhere than " + first + ": " + key);
                    }
                }
            }
        }
    }

    /** Where a channel of the clip is, straight between its keys as GeckoLib goes. */
    private static double[] at(Map<String, Object> channel, double time, String what) {
        double[] last = null;
        double from = 0;
        for (var key : channel.entrySet()) {
            double t = Double.parseDouble(key.getKey());
            double[] here = numbers(key.getValue(), 3, what);
            if (t >= time) {
                if (last == null || t == time) return here;
                double u = (time - from) / (t - from);
                for (int i = 0; i < 3; i++) here[i] = last[i] + (here[i] - last[i]) * u;
                return here;
            }
            last = here;
            from = t;
        }
        return last;
    }

    /** Calm reading goes round and round: no jump and no sudden stop where it starts over. LIB_CALM_LATE is the same clip from its half on. */
    @Test
    void calmReadingLoopsWithoutASeam() throws IOException {
        for (String sit : new String[]{"", "_sit"}) {
            Map<String, Object> calm = object(object(clips().get("lib_calm" + sit)).get("bones")), late = object(object(clips().get("lib_calm_late" + sit)).get("bones"));
            assertEquals(calm.keySet(), late.keySet());
            for (String bone : calm.keySet()) for (var channel : object(calm.get(bone)).entrySet()) {
                if (bone.equals("pick_item_r")) continue;
                String what = "lib_calm" + sit + " " + bone + " " + channel.getKey();
                Map<String, Object> a = object(channel.getValue()), b = object(object(late.get(bone)).get(channel.getKey()));
                double most = channel.getKey().equals("rotation") ? 1.5 : 0.1;
                for (int i = 0; i < 3; i++) {
                    assertEquals(0, at(a, 16, what)[i] - at(a, 0, what)[i], 1e-3, what + " jumps where it starts over");
                    assertEquals(at(a, 16, what)[i] - at(a, 15.95, what)[i], at(a, 0.05, what)[i] - at(a, 0, what)[i], most, what + " stops or starts there");
                    assertEquals(0, at(b, 16, what)[i] - at(b, 0, what)[i], 1e-3, what + ", the late one, jumps where it starts over");
                }
                for (int tick = 0; tick < 320; tick++) for (int i = 0; i < 3; i++) {
                    double off = at(a, (tick + 160) % 320 / 20.0, what)[i] - at(b, tick / 20.0, what)[i];
                    assertEquals(0, channel.getKey().equals("rotation") ? Math.IEEEremainder(off, 360) : off, 0.15, what + " at " + tick);
                }
            }
            List<Piece> end = book("lib_calm" + sit, END), start = book("lib_calm" + sit, 0), other = book("lib_calm_late" + sit, 160);
            for (int i = 0; i < 3; i++) for (Piece p : new Piece[]{end.get(i), other.get(i)}) {
                BookHold h = p.hold(), s = start.get(i).hold();
                assertEquals(0, Math.abs(h.x - s.x) + Math.abs(h.y - s.y) + Math.abs(h.z - s.z), 1e-3, "the book, lib_calm" + sit);
                assertEquals(1, Math.abs(h.turnX * s.turnX + h.turnY * s.turnY + h.turnZ * s.turnZ + h.turnW * s.turnW), 1e-3, "the book, lib_calm" + sit);
            }
        }
    }

    @Test
    void everyTrackReadsAndItsThingsAreThere() throws IOException {
        String drawn = Files.readString(Path.of("src/main/java/com/alex/test/client/CookProps.java"));
        for (String clip : clips().keySet()) {
            VillagerAnimationState state = wanted().get(clip);
            Map<String, Object> track = object(new Json(Files.readString(ASSETS.resolve("library_props/" + clip + ".json"))).value());
            int ticks = LibraryMoves.ticks(state, isSeated(clip, state));
            assertEquals(clip, track.get("clip"));
            assertEquals(state.getId(), number(track.get("id")), clip);
            assertEquals(ticks, number(track.get("length")) * 20, 0.01, clip);
            for (Object p : list(track.get("props"))) {
                Map<String, Object> prop = object(p);
                String model = (String) prop.get("model"), what = clip + " " + model;
                if (!model.equals("item")) {
                    assertTrue(drawn.contains("\"library_prop/" + model + "\""), what);
                    assertTrue(Files.exists(ASSETS.resolve("models/library_prop/" + model + ".json")), what);
                }
                List<Object> rows = list(prop.get("frames"));
                assertEquals(Math.round(number(track.get("length")) * number(track.get("fps"))) + 1, rows.size(), what);
                for (Object row : rows) {
                    double[] at = numbers(row, 9, what);
                    assertEquals(1, Math.sqrt(at[3] * at[3] + at[4] * at[4] + at[5] * at[5] + at[6] * at[6]), 1e-3, what + " turn");
                }
            }
        }
    }

    /** Read as text: these classes need GeckoLib and Minecraft, which are not here. */
    @Test
    void theGameKnowsTheFile() throws IOException {
        assertTrue(Files.readString(Path.of("src/main/java/com/alex/test/animation/LibraryClips.java")).contains("\"animations/library.animation.json\""));
        assertTrue(Files.readString(Path.of("src/main/java/com/alex/test/client/VillagerGeoModel.java")).contains("LibraryClips.FILE"));
    }

    // ---------------------------------------------------------------- the book from move to move

    /** One piece of the book at one moment. */
    private record Piece(String model, int on, BookHold hold) {}

    private static final Map<String, Map<String, Object>> TRACKS = new java.util.HashMap<>();

    /** The book {@code tick} ticks into a clip, as PropEase reads it off its track. */
    private static List<Piece> book(String clip, double tick) throws IOException {
        Map<String, Object> track = TRACKS.get(clip);
        if (track == null) TRACKS.put(clip, track = object(new Json(Files.readString(ASSETS.resolve("library_props/" + clip + ".json"))).value()));
        List<Piece> pieces = new ArrayList<>();
        for (Object p : list(track.get("props"))) {
            Map<String, Object> prop = object(p);
            List<Object> rows = list(prop.get("frames"));
            int row = (int) Math.min(Math.round(tick * number(track.get("fps")) / 20), rows.size() - 1);
            double[] at = numbers(rows.get(row), 9, clip);
            double[] grip = prop.containsKey("grips") ? numbers(list(prop.get("grips")).get(row), 3, clip)
                    : prop.containsKey("grip") ? numbers(prop.get("grip"), 3, clip) : new double[3];
            BookHold hold = new BookHold();
            hold.x = (float) at[0] / 16f;
            hold.y = (float) at[1] / 16f;
            hold.z = (float) at[2] / 16f;
            hold.turnX = (float) at[3];
            hold.turnY = (float) at[4];
            hold.turnZ = (float) at[5];
            hold.turnW = (float) at[6];
            hold.size = (float) at[7];
            hold.hand = at[8] > 0.5 ? 1f : 0f;
            hold.left = "left".equals(prop.get("hand"));
            hold.gripX = (float) grip[0];
            hold.gripY = (float) grip[1];
            hold.gripZ = (float) grip[2];
            pieces.add(new Piece((String) prop.get("model"), prop.containsKey("on") ? (int) number(prop.get("on")) : -1, hold));
        }
        return pieces;
    }

    /** {@code next} on its way out of {@code from}: every piece goes on as the same one, or the test ends here. */
    private static List<Piece> between(List<Piece> from, List<Piece> next, float through, String what) {
        List<Piece> now = new ArrayList<>();
        for (int i = 0; i < next.size(); i++) {
            Piece old = from.get(i), to = next.get(i);
            assertEquals(old.model(), to.model(), what);
            assertEquals(old.on(), to.on(), what);
            BookHold hold = new BookHold();
            hold.set(to.hold());
            if (old.hold().size > 0 && to.hold().size > 0) {
                assertTrue(old.hold().canBecome(to.hold()), what + ": the book goes and comes again");
                hold.comeFrom(old.hold(), through);
            }
            now.add(new Piece(to.model(), to.on(), hold));
        }
        return now;
    }

    /** Where the fist is that holds the book or will: at its grip. */
    private static double[] fist(BookHold spine, BookHold grip) {
        double[] v = turned(spine, grip.gripX * spine.size, grip.gripY * spine.size, grip.gripZ * spine.size);
        return new double[]{spine.x * 16 + v[0], spine.y * 16 + v[1], spine.z * 16 + v[2]};
    }

    private static double[] turned(BookHold by, double x, double y, double z) {
        double cx = 2 * (by.turnY * z - by.turnZ * y), cy = 2 * (by.turnZ * x - by.turnX * z), cz = 2 * (by.turnX * y - by.turnY * x);
        return new double[]{x + by.turnW * cx + by.turnY * cz - by.turnZ * cy, y + by.turnW * cy + by.turnZ * cx - by.turnX * cz,
                z + by.turnW * cz + by.turnX * cy - by.turnY * cx};
    }

    /** The corners of both halves (px), the fist at {@code fist}. */
    private static double[][] corners(List<Piece> book, double[] fist) {
        BookHold spine = book.get(0).hold();
        float[] at = {spine.x, spine.y, spine.z};
        if (spine.hand > 0) spine.place((float) fist[0] / 16f, (float) fist[1] / 16f, (float) fist[2] / 16f, spine.size, at);
        List<double[]> out = new ArrayList<>();
        for (Piece piece : book) {
            if (!piece.model().equals("book_l") && !piece.model().equals("book_r")) continue;
            BookHold half = piece.hold();
            assertEquals(0f, half.hand, "a half hangs on the spine");
            for (int far = 0; far < 2; far++) for (int end = -5; end <= 5; end += 10) {
                double[] on = turned(half, far * (piece.model().equals("book_l") ? -6 : 6) * half.size, 0, end * half.size);
                double[] v = turned(spine, on[0] + half.x * 16, on[1] + half.y * 16, on[2] + half.z * 16);
                out.add(new double[]{at[0] * 16 + v[0], at[1] * 16 + v[1], at[2] * 16 + v[2]});
            }
        }
        return out.toArray(double[][]::new);
    }

    private static double apart(double[][] a, double[][] b) {
        double most = 0;
        for (int i = 0; i < a.length; i++) most = Math.max(most, Math.sqrt(Math.pow(a[i][0] - b[i][0], 2) + Math.pow(a[i][1] - b[i][1], 2) + Math.pow(a[i][2] - b[i][2], 2)));
        return most;
    }

    /**
     * One join, sixty pictures a second: it begins where the book was, ends where the new move has it, and there is no jump in
     * between. Returns the farthest a corner goes in one picture (px). The fist goes evenly from where it had the book (or
     * would have had it) to where it will have it, as the arm does.
     */
    private static double join(List<Piece> from, List<Piece> next, int blend, String what) {
        BookHold old = from.get(0).hold(), to = next.get(0).hold();
        if (old.size <= 0 || to.size <= 0) {
            assertEquals(old.size, to.size, what + ": the book comes or goes between two moves");
            return 0;
        }
        double[] a = fist(old, old.hand > 0 ? old : to), b = fist(to, to.hand > 0 ? to : old);
        double[][] last = corners(from, a), end = corners(next, b);
        double whole = apart(last, end), most = 0;
        int pictures = blend * 3;
        for (int i = 0; i <= pictures; i++) {
            float through = i / (float) pictures;
            double[] fist = {a[0] + (b[0] - a[0]) * through, a[1] + (b[1] - a[1]) * through, a[2] + (b[2] - a[2]) * through};
            List<Piece> now = between(from, next, through, what);
            for (int k = 0; k < 3; k++) assertTrue(now.get(k).hold().size > 0.99f, what + ": the book shrinks");
            double[][] here = corners(now, fist);
            if (i == 0) assertEquals(0, apart(last, here), 0.02, what + ": it begins elsewhere");
            most = Math.max(most, apart(last, here));
            last = here;
        }
        assertEquals(0, apart(last, end), 0.02, what + ": it ends elsewhere");
        assertTrue(most <= 2.5 * whole / pictures + 0.05, what + ": " + most + " px in one picture, " + whole + " in all");
        return most;
    }

    private static final int END = 9_999;

    @Test
    void theBookStaysInTheHandFromMoveToMove() throws IOException {
        clips();
        int blend = LibraryMoves.BLEND;
        for (String pull : new String[]{"lib_pull_high", "lib_pull_low", "lib_pull_stuck"}) {
            join(book("lib_wrong", END), book(pull, 0), blend, "lib_wrong > " + pull);
            assertEquals(0, join(book(pull, END), book("lib_carry", 0), blend, pull + " > lib_carry"), 0.1, pull + ": nothing moves");
        }
        for (String next : new String[]{"lib_carry", "lib_settle", "lib_settle_sit", "lib_put_high", "lib_put_low"})
            for (int tick = 0; tick < LibraryMoves.ticks(VillagerAnimationState.LIB_CARRY, false); tick++)
                assertTrue(join(book("lib_carry", tick), book(next, 0), blend, "lib_carry > " + next) < 1, next);
        for (String done : new String[]{"lib_done", "lib_done_sit"})
            assertTrue(join(book(done, END), book("lib_carry", 0), blend, done + " > lib_carry") < 1, done);
    }

    /** The shelf right beside the chair: the walk with the book is over before it is blended in. */
    @Test
    void aJoinBrokenOffGoesOnFromWhereTheBookIs() throws IOException {
        clips();
        for (String before : new String[]{"lib_done", "lib_done_sit", "lib_pull_high", "lib_calm_sit"})
            for (int ticks = 0; ticks < LibraryMoves.BLEND; ticks++) {
                List<Piece> broken = between(book(before, END), book("lib_carry", 0), ticks / (float) LibraryMoves.BLEND, before);
                for (String next : new String[]{"lib_carry", "lib_put_high", "lib_put_low", "lib_settle_sit"}) {
                    // the fist: only the start counts here, and there it must be the picture before
                    double[] fist = {-2, 14, -6};
                    assertEquals(0, apart(corners(broken, fist), corners(between(broken, book(next, 0), 0f, next), fist)), 0.02,
                            before + " > lib_carry, after " + ticks + " ticks > " + next);
                }
            }
    }

    /** Reading: every move into every other, and out of the middle of one (somebody shushes, leaves, or it is time to go). */
    @Test
    void theOpenBookGoesOverToo() throws IOException {
        clips();
        for (boolean seated : new boolean[]{false, true}) {
            List<VillagerAnimationState> moves = new ArrayList<>();
            for (VillagerAnimationState state : VillagerAnimationState.values())
                if (state.isLibraryMove() && (state.isReadingPose() || state == VillagerAnimationState.LIB_DONE)
                        && (seated ? LibraryMoves.hasSeated(state) : LibraryMoves.hasStanding(state))) moves.add(state);
            for (VillagerAnimationState from : moves) for (VillagerAnimationState next : moves) {
                if (from == VillagerAnimationState.LIB_DONE) continue;
                int length = LibraryMoves.ticks(from, seated);
                String a = LibraryMoves.clip(from, seated), b = LibraryMoves.clip(next, seated);
                for (int tick = length % 9; tick <= length; tick += 9)
                    join(book(a, tick), book(b, 0), tick == length ? LibraryMoves.JOIN : LibraryMoves.BLEND, a + " at " + tick + " > " + b);
            }
        }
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
