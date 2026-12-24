package com.alex.test.client;

import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkMoves.Kind;
import com.alex.test.village.social.TalkMoves.Move;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The talk moves as they ship (tools/talk) against what the code counts on (TalkMoves). For a clip that is not in the file
 * the game would show the old gesture (TalkClips.before): none may be missing.
 */
class TalkClipsTest {

    private static final Path CLIPS = Path.of("src/main/resources/assets/towntopia/geckolib/animations/talk.animation.json");

    private static Map<String, Object> clips;

    private static synchronized Map<String, Object> clips() throws IOException {
        if (clips == null) clips = object(object(new Json(Files.readString(CLIPS)).value()).get("animations"));
        return clips;
    }

    /** The clips of the file that are in the table, by name; seated and standing. */
    private static Map<String, Move> shipped() throws IOException {
        Set<String> there = clips().keySet();
        Map<String, Move> shipped = new LinkedHashMap<>();
        for (Move move : Move.values()) for (String clip : List.of(move.clip(), move.seatedClip())) if (there.contains(clip)) shipped.put(clip, move);
        return shipped;
    }

    @Test
    void nothingInTheFileIsUnknownToTheGame() throws IOException {
        Set<String> unknown = new HashSet<>(clips().keySet());
        unknown.removeAll(shipped().keySet());
        assertEquals(Set.of(), unknown);
    }

    /** Whatever is said, in whichever way it is answered: there is a clip for it, standing and seated. */
    @Test
    void noOldGestureIsLeft() throws IOException {
        Set<String> missing = new HashSet<>();
        for (Move move : Move.values()) {
            missing.add(move.clip());
            if (move.kind() != Kind.PAIR) missing.add(move.seatedClip());
        }
        assertEquals(103, missing.size());
        missing.removeAll(clips().keySet());
        assertEquals(Set.of(), missing);
    }

    @Test
    void everyClipHasItsSeatedTwin() throws IOException {
        Set<String> there = clips().keySet();
        // The moves two make together are for two who stand.
        for (Move move : Move.values())
            assertEquals(move.kind() != Kind.PAIR && there.contains(move.clip()), there.contains(move.seatedClip()), move.clip());
    }

    @Test
    void lengthsAreTheTables() throws IOException {
        Map<String, Object> clips = clips();
        for (Map.Entry<String, Move> entry : shipped().entrySet()) {
            Move move = entry.getValue();
            Map<String, Object> clip = object(clips.get(entry.getKey()));
            assertEquals(move.ticks() / 20.0, number(clip.get("animation_length")), 0.026, entry.getKey() + ": put its length in TalkMoves.Move");
            if (move.kind() == Kind.LISTEN) assertEquals(true, clip.get("loop"), entry.getKey() + " loops");
        }
    }

    /**
     * Keys come in the order of the file: a first key that is not the clip's start (JavaScript puts "1" before "0.0") or one
     * out of order shows a wrong pose. Plain straight lines only: a small villager's moves are the same lines, shorter
     * (FastController.sized).
     */
    @Test
    void keysAreInOrderAndPlain() throws IOException {
        for (String name : shipped().keySet()) eachChannel(name, (where, channel) -> {
            double last = -1, end = length(name);
            for (Map.Entry<String, Object> key : channel.entrySet()) {
                double at = Double.parseDouble(key.getKey());
                if (last < 0) assertEquals(0.0, at, 1.0e-6, where + " does not start at 0");
                assertTrue(at > last, where + " goes back at " + key.getKey());
                assertTrue(at <= end + 1.0e-4, where + " goes on after the clip");
                numbers(key.getValue(), 3, where + " at " + key.getKey());
                last = at;
            }
        });
    }

    /** Every move ends at rest, all in the same pose: the small moves are measured from there, and the next clip starts from there. */
    @Test
    void allEndInOnePose() throws IOException {
        Map<String, double[]> rest = new HashMap<>();
        for (String name : shipped().keySet()) eachChannel(name, (where, channel) -> {
            double[] end = null;
            for (Object value : channel.values()) end = numbers(value, 3, where);
            String bone = (name.endsWith("_sit") ? "seated" : "standing") + where.substring(name.length());
            double[] others = rest.putIfAbsent(bone, end);
            if (others != null) for (int i = 0; i < 3; i++) assertEquals(others[i], end[i], 1.0, where + " ends in another pose than the rest");
        });
    }

    /** A small villager's upper body is drawn nearer to rest (TalkMoves.sized): no foot may move by it, so no leg may hang on such a bone. */
    @Test
    void noLegHangsOnASizedBone() throws IOException {
        Map<String, String> parents = new HashMap<>();
        for (Object geometry : list(object(new Json(Files.readString(Path.of("src/main/resources/assets/towntopia/geckolib/models/base_villager.json"))).value()).get("minecraft:geometry")))
            for (Object bone : list(object(geometry).get("bones"))) parents.put((String) object(bone).get("name"), (String) object(bone).get("parent"));
        for (String leg : List.of("left_leg", "right_leg")) {
            assertTrue(parents.containsKey(leg), leg);
            for (String bone = leg; bone != null; bone = parents.get(bone)) assertTrue(!TalkMoves.sized(bone), leg + " hangs on " + bone);
        }
        for (String bone : List.of("head", "left_arm", "right_arm")) assertEquals("hips", parents.get(bone), "what turns with the chest");
        assertTrue(TalkMoves.sized("hips") && !TalkMoves.sizedPlace("hips") && TalkMoves.sizedPlace("head"));
    }

    /**
     * One sits, the other stands, one block apart (TalkMoves.whenMixed): how far his arms reach in front of him, over the
     * whole clip, against how far the other one's belly comes towards him while he listens and reacts.
     */
    @Test
    void handsStayOutOfTheOthersBellyWhenOneSits() throws IOException {
        Map<String, Map<String, Object>> rig = new HashMap<>();
        for (Object geometry : list(object(new Json(Files.readString(Path.of("src/main/resources/assets/towntopia/geckolib/models/base_villager.json"))).value()).get("minecraft:geometry")))
            for (Object bone : list(object(geometry).get("bones"))) rig.put((String) object(bone).get("name"), object(bone));
        List<String> arms = List.of("left_arm", "bone", "right_arm", "bone2"), belly = List.of("hips");
        double standing = 0, seated = 0;
        for (Move move : List.of(Move.LISTEN_A, Move.REACT_LAUGH, Move.REACT_GASP)) {
            standing = Math.max(standing, reach(rig, move.clip(), belly));
            seated = Math.max(seated, reach(rig, move.seatedClip(), belly));
        }

        assertTrue(standing > 4 && standing < 8 && seated > 4 && seated < 8, "bellies at " + standing + " and " + seated);
        for (Move move : Move.values()) {
            if (move.kind() == Kind.PAIR || TalkMoves.whenMixed(move) != move) continue;
            assertTrue(reach(rig, move.clip(), arms) + seated <= 16, move.clip() + " reaches the seated one's belly");
            assertTrue(reach(rig, move.seatedClip(), arms) + standing <= 16, move.seatedClip() + " reaches the standing one's belly");
        }
        // The ones seen to do it in the game: the measure finds them.
        for (Move move : List.of(Move.TALK_HELLO, Move.TALK_CHAT_A, Move.TALK_CHAT_B, Move.TALK_LOVE))
            assertTrue(reach(rig, move.clip(), arms) + seated > 16 || reach(rig, move.seatedClip(), arms) + standing > 16, move.name());
    }

    /** How far in front of his middle (px) the boxes of {@code bones} come in {@code clip}; he looks along -z. */
    private static double reach(Map<String, Map<String, Object>> rig, String clip, List<String> bones) throws IOException {
        Map<String, Object> keyed = object(object(clips().get(clip)).get("bones"));
        double most = 0;
        for (double t = 0; t <= length(clip); t += 0.05) for (String name : bones) {
            Map<String, Object> bone = rig.get(name);
            for (Object cube : list(bone.get("cubes"))) {
                double[] from = numbers(object(cube).get("origin"), 3, name), size = numbers(object(cube).get("size"), 3, name);
                for (int corner = 0; corner < 8; corner++) {
                    double[] at = {from[0] + (corner & 1) * size[0], from[1] + (corner >> 1 & 1) * size[1], from[2] + (corner >> 2) * size[2]};
                    for (Map<String, Object> on = bone; on != null; on = rig.get((String) on.get("parent"))) carry(at, on, keyed, t);
                    most = Math.max(most, -at[2]);
                }
            }
        }
        return most;
    }

    /** Moves a point that hangs on {@code bone} as the clip moves the bone at {@code t}, in the file's own axes. */
    private static void carry(double[] at, Map<String, Object> bone, Map<String, Object> keyed, double t) throws IOException {
        Object channels = keyed.get((String) bone.get("name"));
        double[] turn = value(channels, "rotation", t), move = value(channels, "position", t);
        double[] rest = bone.get("rotation") == null ? new double[3] : numbers(bone.get("rotation"), 3, "rest");
        double[] pivot = numbers(bone.get("pivot"), 3, "pivot");
        for (int i = 0; i < 3; i++) at[i] -= pivot[i];
        // First about x, then y, then z, the way GeckoLib turns them (x and y backwards; the game's x is the file's mirrored).
        for (int axis = 0; axis < 3; axis++) {
            double angle = Math.toRadians(rest[axis] + turn[axis]) * (axis == 1 ? 1 : -1);
            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            double cos = Math.cos(angle), sin = Math.sin(angle), one = at[a], two = at[b];
            at[a] = cos * one - sin * two;
            at[b] = sin * one + cos * two;
        }
        for (int i = 0; i < 3; i++) at[i] += pivot[i] + move[i];
    }

    /** A channel's value at {@code t}, straight between its keys. */
    private static double[] value(Object channels, String name, double t) {
        Object channel = channels == null ? null : object(channels).get(name);
        if (channel == null) return new double[3];
        if (!(channel instanceof Map)) return numbers(channel, 3, name);
        double before = 0;
        double[] last = null;
        for (Map.Entry<String, Object> key : object(channel).entrySet()) {
            double at = Double.parseDouble(key.getKey());
            double[] now = numbers(key.getValue(), 3, name);
            if (at >= t) {
                if (last == null) return now;
                for (int i = 0; i < 3; i++) now[i] = last[i] + (now[i] - last[i]) * (t - before) / (at - before);
                return now;
            }
            before = at;
            last = now;
        }
        return last;
    }

    private interface Channel { void check(String where, Map<String, Object> keys) throws IOException; }

    private static double length(String clip) throws IOException { return number(object(clips().get(clip)).get("animation_length")); }

    private static void eachChannel(String clip, Channel check) throws IOException {
        for (Map.Entry<String, Object> bone : object(object(clips().get(clip)).get("bones")).entrySet())
            for (Map.Entry<String, Object> channel : object(bone.getValue()).entrySet())
                if (channel.getValue() instanceof Map<?, ?>)
                    check.check(clip + " " + bone.getKey() + " " + channel.getKey(), object(channel.getValue()));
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
