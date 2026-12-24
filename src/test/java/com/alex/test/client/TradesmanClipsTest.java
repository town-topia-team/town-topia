package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.village.villagers.tradesman.behavior.TradeMoves;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Tradesman's moves as they ship (tools/trade, put in by tools/trade/splice.sh) against what the code counts on. */
class TradesmanClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Path CLIPS = ASSETS.resolve("geckolib/animations/tradesman_animations.animation.json");

    /** The moves in the order of their ids, from 300 on, with their length in ticks (moves-spec.md). */
    private static final Map<String, Integer> MOVES = new LinkedHashMap<>();
    static {
        String[] list = ("listen 80 present 52 price 40 heart 52 deal 76 deal_short 44 greet 48 knock 48 sniff 52 polish 48 secret 52 "
                + "proud 48 walkaway 64 thanks 48 nosale 48 rummage 60 payin 52 loadup 40 wait 100 sort 80 ledger 60 "
                + "rummage_low 60 payin_low 52").split(" ");
        for (int i = 0; i < list.length; i += 2) MOVES.put("trade_" + list[i], Integer.parseInt(list[i + 1]));
    }

    /** Moves the game may still lack (he stands still for them). Take a name out once its clip is in; empty when all are made. */
    private static final Set<String> NOT_MADE_YET = Set.of();

    private static VillagerAnimationState state(String clip) {
        return VillagerAnimationState.valueOf(clip.toUpperCase(Locale.ROOT));
    }

    private static Map<String, Object> clips() throws IOException {
        return object(object(new Json(Files.readString(CLIPS)).value()).get("animations"));
    }

    private static Map<String, Object> track(String clip) throws IOException {
        return object(new Json(Files.readString(ASSETS.resolve("trade_props/" + clip + ".json"))).value());
    }

    @Test
    void theStatesAreNumberedAndTimedAsTheClipsAreBaked() {
        int id = 300;
        for (var move : MOVES.entrySet()) {
            VillagerAnimationState state = state(move.getKey());
            assertEquals(id++, state.getId(), move.getKey());
            assertEquals(state, VillagerAnimationState.byId(state.getId()));
            assertEquals(move.getValue(), VillagerAnimationState.cycleTicks(state), move.getKey());
            assertEquals(state.isTradeLoop() ? Float.POSITIVE_INFINITY : move.getValue() + VillagerAnimationState.GESTURE_BLEND_TICKS + 2,
                    VillagerAnimationState.getDuration(state), move.getKey());
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            boolean his = MOVES.containsKey(state.name().toLowerCase(Locale.ROOT));
            assertEquals(his, state.isTrade(), state + "");
            assertEquals(his, "trade".equals(state.propJob()), state + "");
            assertTrue(his || state.getId() < 300 || state.getId() > 329, state + " has one of the Tradesman's numbers");
        }
    }

    /** Every move the talk can pick is one of these, and the talk leaves it the time it takes. */
    @Test
    void theTalkCountsOnTheSameLengths() {
        Set<String> picked = new HashSet<>();
        for (int seed = 0; seed < 40; seed++) for (boolean quick : new boolean[]{true, false}) {
            List<TradeMoves.Line> lines = new ArrayList<>();
            for (int good = 1; good <= 2; good++) for (TradeMoves.Say say : TradeMoves.Say.values()) for (TradeMoves.Good kind : TradeMoves.Good.values())
                lines.add(new TradeMoves.Line(false, say, kind, good));
            List<TradeMoves.Move> moves = new ArrayList<>(TradeMoves.of(lines, quick, null, null, new Random(seed)));
            moves.add(TradeMoves.failed(quick));
            for (TradeMoves.Move move : moves) {
                if (move.seller() == null) continue;
                picked.add(move.seller());
                assertEquals(MOVES.get(move.seller()), move.sellerTicks(), move.seller());
            }
        }
        assertEquals(new TreeSet<>(List.of("trade_present", "trade_price", "trade_heart", "trade_deal", "trade_deal_short", "trade_greet", "trade_knock",
                "trade_sniff", "trade_polish", "trade_secret", "trade_proud", "trade_walkaway", "trade_thanks", "trade_nosale")), new TreeSet<>(picked));
    }

    @Test
    void everyMoveHasItsClipItsTrackAndNothingElseIsThere() throws IOException {
        Set<String> missing = new TreeSet<>(MOVES.keySet());
        missing.removeAll(clips().keySet());
        missing.removeAll(NOT_MADE_YET);
        assertEquals(Set.of(), missing, "run tools/trade/splice.sh");
        Set<String> tracks = new TreeSet<>();
        try (Stream<Path> files = Files.list(ASSETS.resolve("trade_props"))) {
            files.forEach(f -> tracks.add(f.getFileName().toString().replace(".json", "")));
        }
        assertEquals(new TreeSet<>(clips().keySet()), tracks);
        assertTrue(MOVES.keySet().containsAll(tracks), tracks + "");
    }

    /** GeckoLib takes the keys in the order of the file; the clock tells the client which clip it is and how far in. */
    @Test
    void theClipsAreAsLongAsTheStatesAndTheirKeysAreInOrder() throws IOException {
        for (var entry : clips().entrySet()) {
            Map<String, Object> clip = object(entry.getValue());
            VillagerAnimationState state = state(entry.getKey());
            double length = number(clip.get("animation_length"));
            assertEquals(VillagerAnimationState.cycleTicks(state), length * 20, 0.01, entry.getKey());
            assertEquals(state.isTradeLoop() ? (Object) true : "hold_on_last_frame", clip.get("loop"), entry.getKey());
            for (var bone : object(clip.get("bones")).entrySet()) for (var channel : object(bone.getValue()).entrySet()) {
                double last = -1;
                for (var key : object(channel.getValue()).entrySet()) {
                    String what = entry.getKey() + " " + bone.getKey() + " " + channel.getKey() + " " + key.getKey();
                    assertTrue(key.getKey().matches("\\d+\\.\\d+"), what);
                    double time = Double.parseDouble(key.getKey());
                    assertTrue(time > last && time <= length + 1e-4, what);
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

    @Test
    void everyTrackReadsAndItsThingsAreThere() throws IOException {
        String drawn = Files.readString(Path.of("src/main/java/com/alex/test/client/CookProps.java"));
        for (String clip : clips().keySet()) {
            Map<String, Object> track = track(clip);
            int frames = MOVES.get(clip) + 1;
            assertEquals(clip, track.get("clip"));
            assertEquals(state(clip).getId(), number(track.get("id")), clip);
            assertEquals(20, number(track.get("fps")), clip);
            assertEquals(MOVES.get(clip), number(track.get("length")) * 20, 0.01, clip);
            for (Object p : list(track.get("props"))) {
                Map<String, Object> prop = object(p);
                String model = (String) prop.get("model"), what = clip + " " + model;
                if (Set.of("good_block", "good_flat", "emerald").contains(model)) assertTrue(drawn.contains("case \"" + model + "\" ->"), what);
                else {
                    assertTrue(drawn.contains("\"trade_prop/" + model + "\""), what);
                    Path file = ASSETS.resolve("models/trade_prop/" + model + ".json");
                    for (Object picture : object(object(new Json(Files.readString(file)).value()).get("textures")).values()) {
                        String[] name = ((String) picture).split(":");
                        assertTrue(Files.exists(ASSETS.resolveSibling(name[0]).resolve("textures/" + name[1] + ".png")), what + " wants " + picture);
                    }
                }
                assertTrue(Set.of("left", "right").contains(prop.getOrDefault("hand", "right")), what);
                List<Object> rows = list(prop.get("frames"));
                assertEquals(frames, rows.size(), what);
                for (Object row : rows) {
                    double[] at = numbers(row, 9, what);
                    assertEquals(1, Math.sqrt(at[3] * at[3] + at[4] * at[4] + at[5] * at[5] + at[6] * at[6]), 1e-3, what + " turn");
                }
                if (prop.containsKey("grips")) assertNotNull(PropGrips.of(rows(prop.get("grips"), what), frames, what));
            }
        }
    }

    /**
     * His clips follow each other in any order: wherever the good is in his fist at a clip's first or last frame, it
     * sits there the same, or it would jump from one clip to the next. And once a clip is over nothing else is there.
     */
    @Test
    void theGoodSitsAlikeWhereClipsMeet() throws IOException {
        for (String clip : clips().keySet()) for (Object p : list(track(clip).get("props"))) {
            Map<String, Object> prop = object(p);
            String model = (String) prop.get("model");
            List<Object> rows = list(prop.get("frames"));
            for (int frame : new int[] {0, rows.size() - 1}) {
                String what = clip + " " + model + " frame " + frame;
                double[] at = numbers(rows.get(frame), 9, what);
                if (at[7] == 0) continue;
                if (!model.startsWith("good_")) {
                    assertEquals(0, frame, "still in his hand when the clip is over: " + what);
                    continue;
                }
                assertEquals("right", prop.get("hand"), what);
                assertEquals(1, at[8], what + " is loose");
                assertEquals(model.equals("good_block") ? 0.375 : 0.5, at[7], 1e-3, what + " size");
                double[] grip = numbers(prop.containsKey("grips") ? list(prop.get("grips")).get(frame) : prop.get("grip"), 3, what);
                assertEquals(0, grip[0], 0.1, what);
                assertEquals(model.equals("good_block") ? -14.4 : -10.8, grip[1], 0.3, what);
                assertEquals(0, grip[2], 0.1, what);
                double alike = Math.abs(at[4] * -0.2756 + at[6] * 0.9613);       // turned 32 degrees about the upright, either sign
                assertEquals(1, alike, 1e-3, what + " turn");
            }
        }
    }

    /** At a barrel the goods change places when the clip shows it (SoloMovesTest has the ticks): 1.70 s out, 1.50 s in. */
    @Test
    void atTheBarrelTheGoodsMoveWhenTheClipShowsIt() throws IOException {
        for (String clip : List.of("trade_rummage", "trade_rummage_low", "trade_payin", "trade_payin_low")) {
            int out = Integer.MAX_VALUE, in = -1;                                // it may change hands on the way: two tracks
            for (Object p : list(track(clip).get("props"))) {
                Map<String, Object> prop = object(p);
                String model = (String) prop.get("model");
                List<Object> rows = list(prop.get("frames"));
                int first = -1, last = -1;
                for (int i = 0; i < rows.size(); i++) if (numbers(rows.get(i), 9, clip)[7] > 0) {
                    if (first < 0) first = i;
                    last = i;
                }
                if (model.startsWith("good_")) out = Math.min(out, first);
                if (model.equals("emerald")) in = Math.max(in, last);
            }
            if (clip.contains("rummage")) assertEquals(34, out, 1, clip + ": the good comes out of the barrel");
            else assertTrue(in >= 28 && in <= 34, clip + ": the last emerald is gone after frame " + in);
        }
    }

    /** Read as text: the preview's class needs GeckoLib, which is not here. */
    @Test
    void thePreviewShowsEveryMove() throws IOException {
        String code = Files.readString(Path.of("src/main/java/com/alex/test/animation/ProfessionAnimationPreview.java"));
        String listed = code.substring(code.indexOf("TRADE_CLIPS = "), code.indexOf(".map(", code.indexOf("TRADE_CLIPS = ")));
        for (VillagerAnimationState state : VillagerAnimationState.values())
            if (state.isTrade()) assertTrue(listed.matches("(?s).*\\." + state.name() + "\\b.*"), state + " is not in TRADE_CLIPS");
    }

    /** In a deal his good is whole until it flies, and the emerald whole and in his fist as it lands (DealFlightTest has the rest). */
    @Test
    void hisSideOfADealHasWhatFlies() throws IOException {
        for (MerchantTalk talk : new MerchantTalk[] {MerchantTalk.AGREE, MerchantTalk.AGREE_SHORT}) {
            String clip = talk == MerchantTalk.AGREE ? "trade_deal" : "trade_deal_short";
            int things = 0, thrown = 0, landed = Math.round(DealHand.snatched(talk) * 20);
            while (DealHand.sellerHasGood(talk, thrown / 20f)) thrown++;
            assertEquals(talk == MerchantTalk.AGREE ? 20 : 10, thrown, clip);
            for (Object p : list(track(clip).get("props"))) {
                Map<String, Object> prop = object(p);
                String model = (String) prop.get("model");
                List<Object> rows = list(prop.get("frames"));
                boolean emerald = model.equals("emerald");
                if (!emerald && !model.startsWith("good_")) continue;
                things++;
                for (int frame = emerald ? landed : 0; frame <= (emerald ? landed + 1 : thrown); frame++) {
                    double[] at = numbers(rows.get(frame), 9, clip);
                    String what = clip + " " + model + " frame " + frame;
                    assertEquals(model.equals("good_block") ? 0.375 : 0.5, at[7], 1e-3, what + " size");
                    assertEquals(1, at[8], what + " is not in his fist");
                    assertEquals("right", prop.get("hand"), what);
                }
            }
            assertEquals(3, things, clip);
        }
    }

    /**
     * A tool instead of the picture on the palm, in every frame of every clip: the handle, a good pixel from its end, is in the
     * middle of the fist (a fist reaches 2 px from there), and the tool lies over the place of the good, its head on the far side.
     */
    @Test
    void aToolIsHeldByItsHandle() throws IOException {
        float[] hold = new float[4];
        int clipsEndingWithIt = 0;
        for (String clip : clips().keySet()) for (Object p : list(track(clip).get("props"))) {
            Map<String, Object> prop = object(p);
            if (!prop.get("model").equals("good_flat")) continue;
            List<Object> rows = list(prop.get("frames"));
            for (int frame = 0; frame < rows.size(); frame++) {
                double[] at = numbers(rows.get(frame), 9, clip);
                if (at[7] == 0) continue;
                String what = clip + " frame " + frame;
                double[] grip = numbers(prop.containsKey("grips") ? list(prop.get("grips")).get(frame) : prop.get("grip"), 3, what);
                HandleGrip.hold((float) grip[0], (float) grip[1], (float) grip[2], hold);
                double onHandle = -8 + 3 / Math.sqrt(2);                     // 3 of its own px (1.5 px) up from the corner: every tool is drawn there
                double[] fist = inRoot(at, grip), handle = inRoot(at, onTool(hold, onHandle, onHandle));
                assertTrue(distance(fist, handle) < 0.5, what + ": the handle is " + distance(fist, handle) + " px from the fist's middle");
                double[] head = onTool(hold, 8, 8), end = onTool(hold, -8, -8);
                assertTrue(distance(inRoot(at, end), fist) < 2, what + ": the handle comes out under the fist");
                assertEquals(0, (head[0] * grip[1] - head[1] * grip[0]) / Math.hypot(grip[0], grip[1]), 1e-3, what + ": it points past the place of the good");
                assertTrue(head[0] * grip[0] + head[1] * grip[1] < 0, what + ": upside down");
                if (frame == rows.size() - 1) {
                    clipsEndingWithIt++;
                    double[] up = inRoot(new double[] {0, 0, 0, at[3], at[4], at[5], at[6], 1}, new double[] {head[0] - end[0], head[1] - end[1], head[2] - end[2]});
                    assertEquals(1, up[1] / Math.sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]), 1e-3, what + ": not upright");
                }
            }
        }
        assertTrue(clipsEndingWithIt >= 10, clipsEndingWithIt + "");
    }

    /** In a merchant's hand the good is not in a track: 4.5 px over the fist's middle, the Large 5. Upright, and the handle in the fist. */
    @Test
    void aMerchantHoldsAToolByItsHandleToo() {
        float[] hold = new float[4];
        for (float palm : new float[] {4.5f, 5f}) {
            HandleGrip.hold(0, -palm / 0.5f, 0, hold);
            double[] fist = onTool(hold, -8 + HandleGrip.FROM_END / Math.sqrt(2), -8 + HandleGrip.FROM_END / Math.sqrt(2)), head = onTool(hold, 8, 8);
            assertEquals(0, Math.hypot(fist[0], fist[1] + palm / 0.5), 1e-3, palm + "");
            assertEquals(0, head[0], 1e-3);
            assertEquals(Math.PI / 4, hold[3], 1e-6);
        }
        HandleGrip.hold(0, 0, 0, hold);                                      // a thing gripped in its middle: upright as well, and a number
        assertEquals(Math.PI / 4, hold[3], 1e-6);
        assertEquals(HandleGrip.CORNER - HandleGrip.FROM_END, hold[1], 1e-6);
    }

    /** Blocks, food, ingots, bows and shields are none of its business: they are drawn as they were. */
    @Test
    void onlyWhatHasAHandleIsHeldByIt() {
        assertTrue(HandleGrip.of(true, true, false, 0, -90, 55), "a sword, a pickaxe");
        assertTrue(HandleGrip.of(true, true, false, 0, 0, 0), "another mod's tool with a model of its own");
        assertTrue(HandleGrip.of(true, false, false, 0, -90, 55), "a stick");
        assertTrue(HandleGrip.of(true, true, false, 0, 90, 55), "a fishing rod");
        assertTrue(!HandleGrip.of(true, false, false, 0, 0, 0), "bread, an ingot, paper");
        assertTrue(!HandleGrip.of(true, true, true, -80, 260, -40), "a bow");
        assertTrue(!HandleGrip.of(true, true, true, 0, 0, 0), "shears");
        assertTrue(!HandleGrip.of(false, true, false, 0, -90, 55), "drawn in 3D, as a block or by itself: a shield, a trident");
    }

    /** A pixel of the tool's picture (from its middle), once held, in the good's own px from its middle. */
    private static double[] onTool(float[] hold, double x, double y) {
        return new double[] {hold[0] + x * Math.cos(hold[3]) - y * Math.sin(hold[3]), hold[1] + x * Math.sin(hold[3]) + y * Math.cos(hold[3]), hold[2]};
    }

    /** A point of the good (its own px) where it is in that frame (px): place x y z, turn x y z w, size. */
    private static double[] inRoot(double[] at, double[] p) {
        double x = at[3], y = at[4], z = at[5], w = at[6];
        double a = 2 * (y * p[2] - z * p[1]), b = 2 * (z * p[0] - x * p[2]), c = 2 * (x * p[1] - y * p[0]);
        return new double[] {at[0] + at[7] * (p[0] + w * a + y * c - z * b), at[1] + at[7] * (p[1] + w * b + z * a - x * c), at[2] + at[7] * (p[2] + w * c + x * b - y * a)};
    }

    private static double distance(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    /** The held point of a thing on a tipping palm, frame by frame. */
    @Test
    void aGripPathIsReadFrameByFrame() {
        String text = "{\"model\": \"good_block\", \"grips\": [[0,-14.4,0],[1,-15.2,0.5],[0,-13,0]]}";
        PropGrips grips = PropGrips.of(rows(object(new Json(text).value()).get("grips"), "grips"), 3, "good_block");
        assertEquals(-14.4f, grips.at(0f, 1), 1e-5f);
        assertEquals(1f, grips.at(1f, 0), 1e-5f);
        assertEquals(0.5f, grips.at(1f, 2), 1e-5f);
        assertEquals(-14.8f, grips.at(0.5f, 1), 1e-5f);      // half way between two frames
        assertEquals(-14.1f, grips.at(1.5f, 1), 1e-5f);
        assertEquals(-13f, grips.at(2f, 1), 1e-5f);
        assertEquals(-13f, grips.at(99f, 1), 1e-5f);         // past the end: the last one, as the path itself
        assertEquals(-14.4f, grips.at(-1f, 1), 1e-5f);
        assertEquals(-5f, PropGrips.of(new float[][]{{0, -5, 0}}, 1, "one frame").at(3f, 1));
        assertThrows(IllegalArgumentException.class, () -> PropGrips.of(new float[2][3], 3, "a row short"));
        assertThrows(IllegalArgumentException.class, () -> PropGrips.of(new float[][]{{0, 0}}, 1, "a number short"));
        assertNull(object(new Json("{\"grip\": [0,1,0]}").value()).get("grips"));
    }

    // ---------------------------------------------------------------- reading

    private static float[][] rows(Object value, String what) {
        List<Object> rows = list(value);
        float[][] out = new float[rows.size()][];
        for (int i = 0; i < out.length; i++) {
            double[] row = numbers(rows.get(i), 3, what);
            out[i] = new float[]{(float) row[0], (float) row[1], (float) row[2]};
        }
        return out;
    }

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
