package com.alex.test.village.brain;

import com.alex.test.village.brain.BedMoves.Ready;
import com.alex.test.village.brain.BedMoves.Tile;
import com.alex.test.village.brain.BedMoves.Wake;
import com.alex.test.village.brain.SleepStyle.Mood;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Getting out of bed (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, round 4): which way a villager
 * wakes, and that the game waits exactly as long as each move's clip takes.
 */
class BedMovesTest {

    private static final Path BED = Path.of("src/main/resources/assets/towntopia/animations/bed.animation.json");

    private static UUID[] villagers(int count) {
        Random r = new Random(1224);
        UUID[] ids = new UUID[count];
        for (int i = 0; i < count; i++) ids[i] = new UUID(r.nextLong(), r.nextLong());
        return ids;
    }

    // -------------------------------------------------------------------------
    // The lengths
    // -------------------------------------------------------------------------

    @Test
    void theLengthsAreThePlans() {
        assertEquals(66, BedMoves.WAKE);
        assertEquals(30, BedMoves.WAKE_BRISK);
        assertEquals(70, BedMoves.OFF);
        assertEquals(42, BedMoves.ON);
        assertEquals(54, BedMoves.ON_KID);
        assertEquals(60, BedMoves.ON_LOW_KID);
        assertEquals(44, BedMoves.BOUNCE);
        assertEquals(30, BedMoves.WAKE_SPRING);
        assertEquals(84, BedMoves.WAKE_SLOW);
        assertEquals(50, BedMoves.WAKE_LOW);
        assertEquals(50, BedMoves.UP);
        assertEquals(50, BedMoves.UP_LOW);
        assertEquals(60, BedMoves.READY);
        assertEquals(80, BedMoves.READY_TIRED);
        assertEquals(60, BedMoves.IN);
        assertEquals(12, BedMoves.JOLT_UPRIGHT);
        assertEquals(34, BedMoves.LIE_BACK);
        assertEquals(60, BedMoves.YAWN_WALK);
        assertEquals(100, BedMoves.HOME_WARM);
        assertEquals(120, BedMoves.HOME_WINDOW);
        assertEquals(100, BedMoves.TUCK_IN);
        assertEquals(50, BedMoves.FLOOR_SITDOWN);
        assertEquals(60, BedMoves.FLOOR_SITUP);
    }

    @Test
    void everyWayToWakeHasItsLengthAndItsOwnClip() {
        assertEquals(BedMoves.WAKE, Wake.NORMAL.ticks);
        assertEquals(BedMoves.WAKE_SPRING, Wake.SPRING.ticks);
        assertEquals(BedMoves.WAKE_SLOW, Wake.SLOW.ticks);
        assertEquals(BedMoves.WAKE_LOW, Wake.LOW.ticks);
        assertEquals("bed_wake", Wake.NORMAL.clip);
        assertEquals("bed_wake_spring", Wake.SPRING.clip);
        assertEquals("bed_wake_slow", Wake.SLOW.clip);
        assertEquals("bed_wake_low", Wake.LOW.clip);
        Set<String> clips = new HashSet<>();
        for (Wake wake : Wake.values()) {
            assertTrue(wake.ticks > 0, wake + " takes no time");
            assertTrue(clips.add(wake.clip), "two ways to wake play " + wake.clip);
            assertEquals(wake.ticks, BedMoves.clipTicks().get(wake.clip), wake.clip + " is waited for as long as it takes");
            // The sleeping loop blends into the move first; the move's own time only starts after that.
            assertEquals(BedMoves.WAKE_BLEND + wake.ticks, wake.lyingTicks(), wake + " lies as long as the blend and the move take");
        }
        // tools/bed/CONTRACT.md, 7: a wake move starts flat on the back; from another way to lie the game blends 8 ticks.
        assertEquals(8, BedMoves.WAKE_BLEND);
        assertEquals("bed_up", BedMoves.UP_CLIP);
        assertEquals("bed_up_low", BedMoves.UP_LOW_CLIP);
        assertEquals(BedMoves.UP, BedMoves.clipTicks().get(BedMoves.UP_CLIP));
        assertEquals(BedMoves.UP_LOW, BedMoves.clipTicks().get(BedMoves.UP_LOW_CLIP));
    }

    @Test
    void besideALowBedItStandsUpItsOwnWayAndOneThatSitsGetsOutOverTheEdge() {
        for (Wake wake : Wake.values()) {
            for (BedEdge edge : BedEdge.values()) {
                String clip = wake.upClip(edge);
                assertEquals(wake == Wake.LOW ? edge.low() ? edge.offLowClip : BedMoves.UP_LOW_CLIP : wake == Wake.SPRING ? BedMoves.UP_CLIP : edge.offClip,
                        clip, wake + " is followed by");
                assertEquals(wake.upTicks(edge), BedMoves.clipTicks().get(clip), clip + " is waited for as long as it takes");
            }
            // No free tile: the hop, or crouching where Minecraft stands it.
            String none = wake.upClip(null);
            assertEquals(wake == Wake.LOW ? BedMoves.UP_LOW_CLIP : BedMoves.UP_CLIP, none);
            assertEquals(wake.upTicks(null), BedMoves.clipTicks().get(none));
        }
    }

    @Test
    void everyNamedClipIsABedClipWithALength() {
        assertEquals(60, BedMoves.clipTicks().size(), "one line for each move the game waits out");
        for (Map.Entry<String, Integer> move : BedMoves.clipTicks().entrySet()) {
            // BedClips.PREFIX; not named here, that class needs Minecraft.
            assertTrue(move.getKey().startsWith("bed_"), move.getKey());
            assertTrue(move.getValue() > 0, move.getKey() + " takes no time");
        }
        // The jolt is longer than the 12 ticks the game counts in it (CONTRACT.md, 9.4): its length is nobody's number.
        assertTrue(!BedMoves.clipTicks().containsKey("bed_jolt"), "bed_jolt is not waited out to its end");
        assertEquals(BedMoves.LIE_BACK, BedMoves.clipTicks().get("bed_lie_back"));
        assertEquals(BedMoves.YAWN_WALK, BedMoves.clipTicks().get("bed_yawn_walk"));
        assertEquals(BedMoves.HOME_WARM, BedMoves.clipTicks().get("bed_home_warm"));
        assertEquals(BedMoves.HOME_WINDOW, BedMoves.clipTicks().get("bed_home_window"));
        assertEquals(BedMoves.TUCK_IN, BedMoves.clipTicks().get("bed_tuck_in"));
        assertEquals(BedMoves.FLOOR_SITDOWN, BedMoves.clipTicks().get("bed_floor_sitdown"));
        assertEquals(BedMoves.FLOOR_SITUP, BedMoves.clipTicks().get("bed_floor_situp"));
        // The loop asleep on the floor has no end: nobody waits for it.
        assertTrue(!BedMoves.clipTicks().containsKey("bed_floor_sleep"), "bed_floor_sleep is a loop");
        assertEquals(BedMoves.CAMP_SITDOWN, BedMoves.clipTicks().get("bed_camp_sitdown"));
        assertEquals(BedMoves.CAMP_SITUP, BedMoves.clipTicks().get("bed_camp_situp"));
        // Nor has the loop awake by the campfire.
        assertTrue(!BedMoves.clipTicks().containsKey("bed_camp_sit"), "bed_camp_sit is a loop");
    }

    /**
     * Awake by the campfire (round 11; the states CAMP_SITDOWN, CAMP_SIT, CAMP_SITUP; tools/bed/CONTRACT.md, 9.14 and
     * section 10): TravelerNight waits the blend and then the clip for the sit-down and for the get-up, whichever
     * clips the client has, and the client's sleep track blends by the same numbers (BedClips.camp).
     */
    @Test
    void byTheCampfireTheServerWaitsTheBlendAndThenTheClip() {
        assertEquals(50, BedMoves.CAMP_SITDOWN);
        assertEquals(50, BedMoves.CAMP_SITUP);
        // Out of a stand, and out of the loop: 8 ticks. From the sit-down into the loop, one pose: 2.
        assertEquals(8, BedMoves.CAMP_BLEND);
        assertEquals(2, BedMoves.CAMP_JOIN);
        assertEquals(BedMoves.JOIN, BedMoves.CAMP_JOIN);
        assertEquals(BedMoves.CAMP_BLEND + BedMoves.CAMP_SITDOWN, BedMoves.campSitdownTicks());
        assertEquals(BedMoves.CAMP_BLEND + BedMoves.CAMP_SITUP, BedMoves.campSitupTicks());
        assertEquals(58, BedMoves.campSitdownTicks());
        assertEquals(58, BedMoves.campSitupTicks());
        assertEquals("bed_camp_sitdown", BedMoves.CAMP_SITDOWN_CLIP);
        assertEquals("bed_camp_sit", BedMoves.CAMP_SIT_CLIP);
        assertEquals("bed_camp_situp", BedMoves.CAMP_SITUP_CLIP);
        assertEquals(BedMoves.CAMP_SITDOWN, BedMoves.clipTicks().get(BedMoves.CAMP_SITDOWN_CLIP));
        assertEquals(BedMoves.CAMP_SITUP, BedMoves.clipTicks().get(BedMoves.CAMP_SITUP_CLIP));
        // The seat lasts 20 s at least (TravelerNight.SEATED_TICKS): the sit-down is long over when it ends.
        assertTrue(BedMoves.campSitdownTicks() < 400);
    }

    /** The get-up by the fire starts from the camp seat: the loop is there only at the end of each of its rounds. */
    @Test
    void theAwakeSeatByTheFireEndsWithARoundOfItsLoop() {
        assertEquals(BedMoves.CAMP_SIT_ROUND, com.alex.test.animation.VillagerAnimationState.cycleTicks(
                com.alex.test.animation.VillagerAnimationState.CAMP_SIT), "the loop's length");
        Set<Integer> lengths = new java.util.TreeSet<>();
        // Every length TravelerNight rolls: 400 + 0 to 599.
        for (int wanted = 400; wanted < 1_000; wanted++) {
            int seat = BedMoves.campSeatTicks(wanted);
            int loop = seat - BedMoves.campSitdownTicks() - BedMoves.CAMP_JOIN;
            assertEquals(0, loop % 160, "wanted " + wanted + ", got " + seat);
            assertTrue(Math.abs(seat - wanted) <= 80, "the nearest one: wanted " + wanted + ", got " + seat);
            lengths.add(seat);
        }
        assertEquals(new java.util.TreeSet<>(java.util.List.of(380, 540, 700, 860, 1_020)), lengths);
        // Never less than one round, whatever is asked.
        assertEquals(220, BedMoves.campSeatTicks(0));
        assertEquals(220, BedMoves.campSeatTicks(-500));
    }

    /**
     * Until the three camp clips are packed the awake seat plays the sit-down and the get-up there were, eased in over
     * 12 ticks (NpcEntity.SETTLE), with the eyes kept open (client/CampEyes). Both must be over inside the camp waits.
     */
    @Test
    void theOldSeatClipsEndInsideTheCampWaits() throws IOException {
        Path old = Path.of("src/main/resources/assets/towntopia/animations/base_villager.animation.json");
        Map<String, Object> clips = object(object(new Json(Files.readString(old)).value()).get("animations"));
        double sitdown = number(object(clips.get("sitdown")).get("animation_length")) * 20;
        double situp = number(object(clips.get("situp")).get("animation_length")) * 20;
        int oldBlend = 12;
        assertTrue(oldBlend + sitdown <= BedMoves.campSitdownTicks(), "the old sit-down is cut short by the fire");
        assertTrue(oldBlend + situp <= BedMoves.campSitupTicks(), "the old get-up is cut short by the fire");
        // What client/CampEyes undoes: both old clips key the eye sticker (shut asleep), and nothing else in them
        // needs undoing for an awake seat. Were the track gone, CampEyes could go too.
        assertTrue(object(object(clips.get("sitdown")).get("bones")).containsKey("eyes_bg"), "sitdown keys the eyes");
        assertTrue(object(object(clips.get("situp")).get("bones")).containsKey("eyes_bg"), "situp keys the eyes");
    }

    /**
     * Morning at the camp: each nomad sleeps on 0 to 60 ticks before it gets up, by its id, so they do not rise in
     * step. The same all morning for one nomad, another roll the next day, and spread over the whole range.
     */
    @Test
    void aCampDoesNotGetUpInStep() {
        assertEquals(60, BedMoves.DAWN_SPREAD);
        assertEquals(0, BedMoves.dawnWait(null, 7L), "nobody to roll for: no wait");
        Random random = new Random(11);
        int[] seen = new int[BedMoves.DAWN_SPREAD + 1];
        int changedNextDay = 0;
        int nomads = 6000;
        for (int i = 0; i < nomads; i++) {
            UUID id = new UUID(random.nextLong(), random.nextLong());
            int wait = BedMoves.dawnWait(id, 40L);
            assertTrue(wait >= 0 && wait <= BedMoves.DAWN_SPREAD, "out of range: " + wait);
            assertEquals(wait, BedMoves.dawnWait(id, 40L), "asked again the same morning");
            if (wait != BedMoves.dawnWait(id, 41L)) changedNextDay++;
            seen[wait]++;
        }
        // 61 values, about 98 nomads each: every one of them is somebody's, none is most people's.
        for (int wait = 0; wait <= BedMoves.DAWN_SPREAD; wait++) {
            assertTrue(seen[wait] > 40 && seen[wait] < 200, wait + " ticks: " + seen[wait] + " of " + nomads);
        }
        assertTrue(changedNextDay > nomads * 9 / 10, "the next day's roll is the same for " + (nomads - changedNextDay));
        // A camp of five: not all on one tick (the ids of a real camp are random, so are these).
        Set<Integer> camp = new HashSet<>();
        for (int i = 0; i < 5; i++) camp.add(BedMoves.dawnWait(new UUID(random.nextLong(), random.nextLong()), 40L));
        assertTrue(camp.size() >= 3, "five nomads on " + camp.size() + " different ticks");
    }

    /**
     * Sitting down on a floor and getting up from it (round 11; the states SITDOWN, SLEEP_SITTING_DOWN, SITUP): the
     * server waits the blend and then the clip, whichever clips the client has (GoHomeActivity, TravelerNight), and
     * the client's sleep track blends by the same numbers once it has the three new clips (BedClips.floor).
     */
    @Test
    void onAFloorTheServerWaitsTheBlendAndThenTheClip() {
        // tools/bed/CONTRACT.md, 7: out of a stand or a loop 8 ticks, between two clips that meet in one pose 2.
        assertEquals(8, BedMoves.FLOOR_BLEND);
        assertEquals(2, BedMoves.FLOOR_JOIN);
        assertEquals(BedMoves.JOIN, BedMoves.FLOOR_JOIN);
        assertEquals(BedMoves.FLOOR_BLEND + BedMoves.FLOOR_SITDOWN, BedMoves.floorSitdownTicks());
        assertEquals(BedMoves.FLOOR_BLEND + BedMoves.FLOOR_SITUP, BedMoves.floorSitupTicks());
        assertEquals(58, BedMoves.floorSitdownTicks());
        assertEquals(68, BedMoves.floorSitupTicks());
        assertEquals("bed_floor_sitdown", BedMoves.FLOOR_SITDOWN_CLIP);
        assertEquals("bed_floor_sleep", BedMoves.FLOOR_SLEEP_CLIP);
        assertEquals("bed_floor_situp", BedMoves.FLOOR_SITUP_CLIP);
        assertEquals(BedMoves.FLOOR_SITDOWN, BedMoves.clipTicks().get(BedMoves.FLOOR_SITDOWN_CLIP));
        assertEquals(BedMoves.FLOOR_SITUP, BedMoves.clipTicks().get(BedMoves.FLOOR_SITUP_CLIP));
    }

    /**
     * Until the three new clips are packed the client plays the clips there were (base_villager.animation.json), eased
     * in over 12 ticks (NpcEntity.SETTLE), while the server already waits the new, longer times. Both old clips must
     * be over inside those waits (then they hold their last picture: sitting, or standing) and never be cut.
     */
    @Test
    void theOldFloorClipsEndInsideTheNewWaits() throws IOException {
        Path old = Path.of("src/main/resources/assets/towntopia/animations/base_villager.animation.json");
        Map<String, Object> clips = object(object(new Json(Files.readString(old)).value()).get("animations"));
        double sitdown = number(object(clips.get("sitdown")).get("animation_length")) * 20;
        double situp = number(object(clips.get("situp")).get("animation_length")) * 20;
        assertEquals(20.0, sitdown, 1e-6, "1 second of sitting down");
        assertEquals(40.0, situp, 1e-6, "2 seconds of getting up");
        int oldBlend = 12;
        assertTrue(oldBlend + sitdown <= BedMoves.floorSitdownTicks(), "the old sit-down is cut short");
        assertTrue(oldBlend + situp <= BedMoves.floorSitupTicks(), "the old get-up is cut short");
        // Held on its last picture while the server still waits: the sit-down must not be a loop that starts over.
        assertEquals("hold_on_last_frame", object(clips.get("sitdown")).get("loop"));
    }

    /**
     * The game does not ask a clip how long it is: it waits the ticks written in BedMoves. A clip packed with another
     * length would be cut short or would stand still at its end, so each clip that is there has to match.
     * (Today the file is empty: nothing to compare.)
     */
    @Test
    void theGameWaitsExactlyAsLongAsEachClipTakes() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = object(object(new Json(Files.readString(BED)).value()).get("animations"));
        for (Map.Entry<String, Integer> move : BedMoves.clipTicks().entrySet()) {
            Object clip = clips.get(move.getKey());
            if (clip == null) continue;
            Object length = object(clip).get("animation_length");
            assertNotNull(length, move.getKey() + " has no animation_length");
            assertEquals(move.getValue().doubleValue(), number(length) * 20, 1e-6,
                    move.getKey() + ": the clip's length in ticks against BedMoves");
            assertTrue(!Boolean.TRUE.equals(object(clip).get("loop")), move.getKey() + " is played once, it must not loop");
        }
    }

    /**
     * The tests beside this one skip a clip that is not there, which is right while the file is the empty stub. Once
     * anything is packed, everything has to be: a forgotten or misspelled clip is a villager standing still.
     */
    @Test
    void aPackedFileHoldsEveryClipTheGamePlays() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = object(object(new Json(Files.readString(BED)).value()).get("animations"));
        if (clips.isEmpty()) return;
        java.util.Set<String> wanted = new java.util.TreeSet<>(BedMoves.clipTicks().keySet());
        wanted.addAll(java.util.List.of(BedMoves.JOLT_CLIP, BedMoves.CAMP_SIT_CLIP, BedMoves.FLOOR_SLEEP_CLIP,
                "bed_back", "bed_side_l", "bed_side_r", "bed_curled", "bed_sprawl", "bed_belly"));
        java.util.Set<String> missing = new java.util.TreeSet<>(wanted);
        missing.removeAll(clips.keySet());
        assertTrue(missing.isEmpty(), "not packed: " + missing);
        java.util.Set<String> unknown = new java.util.TreeSet<>(clips.keySet());
        unknown.removeAll(wanted);
        assertTrue(unknown.isEmpty(), "packed, but the game never plays them: " + unknown);
    }

    /**
     * On the frame the body stands up the sleep track lets go of every bone, and the standing clip (bed_up, or
     * bed_up_low after bed_wake_low) takes over with no blend (NpcEntity). A bone channel the wake clip ends on away
     * from its rest, and the standing clip does not key at all, is nobody's on that frame: it still shows where the
     * wake clip left it and eases back over the next tick. That is a piece of the lying pose on the standing body
     * (the root turned for a body sitting up in a bed, say). So the standing clip keys every such channel, with
     * a rest value where it has nothing to say. (Nothing to compare until a pair of them is packed.)
     */
    @Test
    void theStandingClipKeysWhateverTheWakeClipLeavesOffRest() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = object(object(new Json(Files.readString(BED)).value()).get("animations"));
        for (Wake wake : Wake.values()) for (BedEdge edge : BedEdge.values()) for (BedWays.Way way : BedWays.Way.values()) {
            String up = edge.offClip.equals(wake.upClip(edge)) || edge.low() && edge.offLowClip.equals(wake.upClip(edge))
                    ? way.clip(wake.upClip(edge)) : wake.upClip(edge);
            Object lying = clips.get(wake.clip);
            Object standing = clips.get(up);
            if (lying == null || standing == null) continue;
            Map<String, Object> mine = object(object(standing).get("bones"));
            for (Map.Entry<String, Object> bone : object(object(lying).get("bones")).entrySet()) {
                for (Map.Entry<String, Object> channel : object(bone.getValue()).entrySet()) {
                    if (endsOnRest(channel.getKey(), channel.getValue())) continue;
                    Object keyed = mine.get(bone.getKey());
                    assertTrue(keyed != null && object(keyed).containsKey(channel.getKey()),
                            up + " does not key the " + channel.getKey() + " of " + bone.getKey() + ", which "
                                    + wake.clip + " ends on away from rest: it would show on the standing body for a tick");
                }
            }
        }
    }

    /** Whether a clip's channel ends where the bone rests anyway (no turn, no shift, full size). A formula: nobody knows. */
    private static boolean endsOnRest(String channel, Object keys) {
        Object last = keys;
        if (keys instanceof Map<?, ?> times) {
            double latest = Double.NEGATIVE_INFINITY;
            for (Map.Entry<?, ?> key : times.entrySet()) {
                double time;
                try {
                    time = Double.parseDouble((String) key.getKey());
                } catch (NumberFormatException notATime) {
                    continue;                       // "post", "lerp_mode": one key written as an object
                }
                // Not the last one in the file: keys are not always written in time order.
                if (time >= latest) {
                    latest = time;
                    last = key.getValue();
                }
            }
        }
        if (last instanceof Map<?, ?> key) last = key.containsKey("post") ? key.get("post") : key.get("vector");
        double rest = channel.equals("scale") ? 1 : 0;
        if (last instanceof Double same) return Math.abs(same - rest) < 1e-3;
        if (!(last instanceof List<?> xyz)) return false;
        for (Object part : xyz) {
            if (!(part instanceof Double number) || Math.abs(number - rest) >= 1e-3) return false;
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Which way to wake
    // -------------------------------------------------------------------------

    @Test
    void aLowCeilingWinsOverEverything() {
        for (UUID id : villagers(40)) {
            for (Mood mood : Mood.values()) {
                for (int bits = 0; bits < 4; bits++) {
                    assertSame(Wake.LOW, BedMoves.wake(true, (bits & 1) != 0, (bits & 2) != 0, mood, id, 7));
                }
            }
        }
    }

    @Test
    void aChildSpringsOutOfBed() {
        for (UUID id : villagers(40)) {
            for (Mood mood : Mood.values()) {
                assertSame(Wake.SPRING, BedMoves.wake(false, true, false, mood, id, 7));
                assertSame(Wake.SPRING, BedMoves.wake(false, true, true, mood, id, 7));
            }
        }
    }

    @Test
    void theWearyAndTheRestlessGetUpSlowly() {
        for (UUID id : villagers(40)) {
            for (Mood mood : Mood.values()) assertSame(Wake.SLOW, BedMoves.wake(false, false, true, mood, id, 7));
            assertSame(Wake.SLOW, BedMoves.wake(false, false, false, Mood.RESTLESS, id, 7));
        }
    }

    @Test
    void anOrdinaryMorningIsTheNormalWay() {
        for (UUID id : villagers(200)) {
            for (long day = 0; day < 20; day++) assertSame(Wake.NORMAL, BedMoves.wake(false, false, false, Mood.ORDINARY, id, day));
        }
    }

    @Test
    void oneContentVillagerInThreeSpringsUp() {
        UUID[] ids = villagers(600);
        for (long day = 3; day < 6; day++) {
            int spring = 0;
            for (UUID id : ids) {
                Wake wake = BedMoves.wake(false, false, false, Mood.CONTENT, id, day);
                assertTrue(wake == Wake.SPRING || wake == Wake.NORMAL, "a content villager wakes " + wake);
                if (wake == Wake.SPRING) spring++;
            }
            // A third of 600 is 200; the roll may lean a little.
            assertTrue(spring > 160 && spring < 240, spring + " of 600 spring up on day " + day);
        }
    }

    @Test
    void theRollIsTheSameAllMorningAndChangesFromDayToDay() {
        int changed = 0;
        UUID[] ids = villagers(60);
        for (UUID id : ids) {
            Set<Wake> seen = new HashSet<>();
            for (long day = 0; day < 30; day++) {
                Wake wake = BedMoves.wake(false, false, false, Mood.CONTENT, id, day);
                assertSame(wake, BedMoves.wake(false, false, false, Mood.CONTENT, id, day), "asked twice on one day");
                seen.add(wake);
            }
            if (seen.size() > 1) changed++;
        }
        // Nobody springs up every day or never: in 30 days each has both (a miss is one in 190,000 a villager).
        assertEquals(ids.length, changed, "villagers that wake both ways within 30 days");
    }

    @Test
    void aMoodNobodyReadIsAnOrdinaryOne() {
        UUID id = villagers(1)[0];
        assertSame(Wake.NORMAL, BedMoves.wake(false, false, false, null, id, 7));
        assertSame(Wake.SLOW, BedMoves.wake(false, false, true, null, id, 7));
        // Nobody to roll for: the normal way.
        assertSame(Wake.NORMAL, BedMoves.wake(false, false, false, Mood.CONTENT, null, 7));
    }

    // -------------------------------------------------------------------------
    // Getting into bed (round 6)
    // -------------------------------------------------------------------------

    @Test
    void everyWayToGetReadyHasItsLengthAndItsOwnClip() {
        assertEquals(BedMoves.READY, Ready.NORMAL.ticks);
        assertEquals(BedMoves.READY_TIRED, Ready.TIRED.ticks);
        assertEquals("bed_ready", Ready.NORMAL.clip);
        assertEquals("bed_ready_tired", Ready.TIRED.clip);
        assertEquals(2, Ready.values().length);
        for (Ready ready : Ready.values()) {
            assertEquals(ready.ticks, BedMoves.clipTicks().get(ready.clip), ready.clip + " is waited for as long as it takes");
            // The stand blends into the move first; the move's own time only starts after that.
            assertEquals(BedMoves.READY_BLEND + ready.ticks, ready.standingTicks(), ready + " stands as long as the blend and the move take");
            // The turn to the hop is the end of the move, never all of it.
            assertTrue(BedMoves.READY_TURN < ready.ticks, ready + " would turn from its first picture on");
        }
        assertEquals(68, Ready.NORMAL.standingTicks());
        assertEquals(88, Ready.TIRED.standingTicks());
        // tools/bed/CONTRACT.md, 6 and 7: the stand blends in over 8 ticks, the body turns over the last 8, the hop is a cut.
        assertEquals(8, BedMoves.READY_BLEND);
        assertEquals(8, BedMoves.READY_TURN);
        assertEquals(0, BedMoves.IN_BLEND);
        assertEquals("bed_in", BedMoves.IN_CLIP);
        assertEquals(BedMoves.IN, BedMoves.clipTicks().get(BedMoves.IN_CLIP));
    }

    @Test
    void theClipsOfTheLaterRoundsHaveTheirNames() {
        assertEquals("bed_jolt", BedMoves.JOLT_CLIP);
        assertEquals("bed_lie_back", BedMoves.LIE_BACK_CLIP);
        assertEquals("bed_home_warm", BedMoves.HOME_WARM_CLIP);
        assertEquals("bed_home_window", BedMoves.HOME_WINDOW_CLIP);
        assertEquals("bed_tuck_in", BedMoves.TUCK_IN_CLIP);
        assertEquals(BedMoves.LIE_BACK, BedMoves.clipTicks().get(BedMoves.LIE_BACK_CLIP));
        assertEquals(BedMoves.HOME_WARM, BedMoves.clipTicks().get(BedMoves.HOME_WARM_CLIP));
        assertEquals(BedMoves.HOME_WINDOW, BedMoves.clipTicks().get(BedMoves.HOME_WINDOW_CLIP));
        assertEquals(BedMoves.TUCK_IN, BedMoves.clipTicks().get(BedMoves.TUCK_IN_CLIP));
        assertEquals(8, BedMoves.HOME_BLEND);
    }

    @Test
    void theWearyAndTheRestlessDragThemselvesToBed() {
        for (Mood mood : Mood.values()) assertSame(Ready.TIRED, BedMoves.ready(true, mood));
        assertSame(Ready.TIRED, BedMoves.ready(true, null));
        assertSame(Ready.TIRED, BedMoves.ready(false, Mood.RESTLESS));
        assertSame(Ready.NORMAL, BedMoves.ready(false, Mood.ORDINARY));
        assertSame(Ready.NORMAL, BedMoves.ready(false, Mood.CONTENT));
        // A mood nobody read is an ordinary one.
        assertSame(Ready.NORMAL, BedMoves.ready(false, null));
    }

    @Test
    void wearyIsHurtOrHungry() {
        assertEquals(20f, BedMoves.WEARY_HUNGER);
        assertTrue(!BedMoves.weary(20f, 20f, 100f), "whole and fed");
        assertTrue(BedMoves.weary(9.9f, 20f, 100f), "health under half");
        assertTrue(!BedMoves.weary(10f, 20f, 100f), "health at half is not under it");
        assertTrue(BedMoves.weary(20f, 20f, 19.9f), "hunger under 20");
        assertTrue(!BedMoves.weary(20f, 20f, 20f), "hunger at 20 is not under it");
        assertTrue(BedMoves.weary(1f, 30f, 0f), "both");
    }

    /** How far apart two ways of facing are, in degrees, whichever way they are written. */
    private static float apart(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    @Test
    void itFacesTheBedUntilTheLastTicksThenTurnsToTheFootEnd() {
        // From a tile at the bed's side: a quarter turn. Minecraft's yaws: south 0, west 90, north 180, east -90.
        float toBed = 90f, toFoot = 180f;
        for (Ready ready : Ready.values()) {
            for (int left = ready.standingTicks(); left >= BedMoves.READY_TURN; left--) {
                assertEquals(0f, apart(toBed, BedMoves.readyYaw(toBed, toFoot, left)), 1e-4f, left + " ticks left: still at the bed");
            }
        }
        float before = toBed;
        for (int left = BedMoves.READY_TURN - 1; left >= 0; left--) {
            float now = BedMoves.readyYaw(toBed, toFoot, left);
            assertEquals(90f / BedMoves.READY_TURN, apart(before, now), 1e-3f, "the step with " + left + " ticks left");
            assertEquals(90f * (BedMoves.READY_TURN - left) / BedMoves.READY_TURN, apart(toBed, now), 1e-3f, left + " ticks left, from the start");
            assertTrue(now >= -180f && now < 180f, "a yaw from -180 up to 180: " + now);
            before = now;
        }
        assertEquals(0f, apart(toFoot, BedMoves.readyYaw(toBed, toFoot, 0)), 1e-4f, "none left: the way the foot end points");
        // Asked late (the tick after): it stays there.
        assertEquals(0f, apart(toFoot, BedMoves.readyYaw(toBed, toFoot, -3)), 1e-4f);
    }

    @Test
    void fromTheFootTileItIsHalfATurnAlwaysTheSameWayRound() {
        Float firstStep = null;
        for (float toBed : new float[]{0f, 90f, 180f, -90f, 270f, -180f}) {
            float toFoot = toBed + 180f;
            float before = BedMoves.readyYaw(toBed, toFoot, BedMoves.READY_TURN);
            for (int left = BedMoves.READY_TURN - 1; left >= 0; left--) {
                float now = BedMoves.readyYaw(toBed, toFoot, left);
                float step = BedMoves.wrapDegrees(now - before);
                assertEquals(180f / BedMoves.READY_TURN, Math.abs(step), 1e-3f, "from " + toBed + ", " + left + " ticks left");
                if (firstStep == null) firstStep = step;
                // Never back and forth, and no bed turns its villagers the other way than the next one.
                assertEquals(Math.signum(firstStep), Math.signum(step), "from " + toBed + ", " + left + " ticks left: the way round");
                before = now;
            }
            assertEquals(0f, apart(toFoot, before), 1e-3f, "from " + toBed + ": ends the way the foot end points");
        }
    }

    @Test
    void theTurnTakesTheShortWayRound() {
        // 170 to -100 is a quarter turn on through 180, not three quarters back through 0.
        assertEquals(0f, apart(-145f, BedMoves.readyYaw(170f, -100f, BedMoves.READY_TURN / 2)), 1e-3f);
        assertEquals(0f, apart(145f, BedMoves.readyYaw(-170f, 100f, BedMoves.READY_TURN / 2)), 1e-3f);
        // No turn at all (the tile past the pillow looks down the bed already).
        for (int left = BedMoves.READY_TURN; left >= 0; left--) {
            assertEquals(0f, apart(90f, BedMoves.readyYaw(90f, 90f, left)), 1e-4f);
            assertEquals(0f, apart(90f, BedMoves.readyYaw(90f, 450f, left)), 1e-4f);
        }
        assertEquals(-180f, BedMoves.wrapDegrees(180f));
        assertEquals(-180f, BedMoves.wrapDegrees(-180f));
        assertEquals(179f, BedMoves.wrapDegrees(-181f));
        assertEquals(-90f, BedMoves.wrapDegrees(270f));
        assertEquals(10f, BedMoves.wrapDegrees(730f));
    }

    /**
     * The game's side and a player's side of the turn, tick by tick. The game lays the villager in the bed
     * {@code standingTicks} ticks after it set the ready move; a client sees both that many ticks apart, whatever
     * the delay, and counts for itself in between, one tick ahead.
     */
    @Test
    void aClientHasTheBodyTurnedBeforeTheLyingBodyArrives() {
        float toBed = 0f, toFoot = 180f;
        assertEquals(1, BedMoves.READY_LEAD);
        for (Ready ready : Ready.values()) {
            int cut = ready.standingTicks();
            // The tick before the lying body arrives: turned all the way, and it stays so if that arrives a tick late.
            assertEquals(0, BedMoves.readyTicksLeftSeen(ready, cut - 1));
            assertEquals(0f, apart(toFoot, BedMoves.readyYaw(toBed, toFoot, Math.max(0, BedMoves.readyTicksLeftSeen(ready, cut - 1)))), 1e-4f);
            assertEquals(0f, apart(toFoot, BedMoves.readyYaw(toBed, toFoot, Math.max(0, BedMoves.readyTicksLeftSeen(ready, cut)))), 1e-4f);
            for (int tick = 0; tick < cut; tick++) {
                // The game's own count for that tick (it holds from the tick after it set the move).
                int game = cut - tick, client = BedMoves.readyTicksLeftSeen(ready, tick);
                assertEquals(game - BedMoves.READY_LEAD, client, ready + " tick " + tick);
                float drawn = BedMoves.readyYaw(toBed, toFoot, Math.max(0, client));
                float real = BedMoves.readyYaw(toBed, toFoot, game);
                // Never behind the game, and never more than one step of the turn ahead of it.
                assertTrue(apart(toBed, drawn) >= apart(toBed, real) - 1e-3f, ready + " tick " + tick + ": drawn behind the game");
                assertTrue(apart(drawn, real) <= 180f / BedMoves.READY_TURN + 1e-3f, ready + " tick " + tick + ": drawn too far ahead");
            }
            // It faces the bed for the whole move but its end.
            assertEquals(0f, apart(toBed, BedMoves.readyYaw(toBed, toFoot, BedMoves.readyTicksLeftSeen(ready, 0))), 1e-4f);
            assertEquals(0f, apart(toBed, BedMoves.readyYaw(toBed, toFoot,
                    BedMoves.readyTicksLeftSeen(ready, cut - BedMoves.READY_TURN - BedMoves.READY_LEAD))), 1e-4f);
        }
    }

    @Test
    void aStepIsTurnedIntoMinecraftsYaw() {
        // South 0, west 90, north 180, east -90: Direction.toYRot, which the foot-end way is read with.
        assertEquals(0f, BedMoves.yawOfStep(0, 1));
        assertEquals(90f, BedMoves.yawOfStep(-1, 0));
        assertEquals(180f, BedMoves.yawOfStep(0, -1));
        assertEquals(-90f, BedMoves.yawOfStep(1, 0));
        // The same thing Minecraft works out for a look along that step.
        for (int[] step : new int[][]{{0, 1}, {-1, 0}, {0, -1}, {1, 0}}) {
            float mc = (float) Math.toDegrees(Math.atan2(-step[0], step[1]));
            assertEquals(0f, apart(mc, BedMoves.yawOfStep(step[0], step[1])), 1e-4f, step[0] + "," + step[1]);
        }
    }

    /** From every tile beside a bed, facing the bed and then the foot end: how far the body turns for the hop. */
    @Test
    void theTurnToTheHopIsHalfATurnAtTheFootAQuarterAtTheSidesNoneAtThePillow() {
        int headX = 3, headZ = 7;
        for (int[] toward : FACINGS) {
            int tx = toward[0], tz = toward[1];
            // The way the foot end points: against the bed's facing.
            float toFoot = BedMoves.yawOfStep(-tx, -tz);
            for (int x = headX - 3; x <= headX + 3; x++) {
                for (int z = headZ - 3; z <= headZ + 3; z++) {
                    int[] look = BedMoves.towardBed(headX, headZ, tx, tz, x, z);
                    if (look == null) continue;
                    float turn = apart(BedMoves.yawOfStep(look[0], look[1]), toFoot);
                    float expected = switch (BedMoves.tile(headX, headZ, tx, tz, x, z)) {
                        case FOOT -> 180f;
                        case SIDE_FOOT, SIDE_HEAD -> 90f;
                        default -> 0f;
                    };
                    assertEquals(expected, turn, 1e-4f, "bed facing " + tx + "," + tz + " from " + x + "," + z);
                }
            }
        }
    }

    /** A bed's facing points from its foot to its head; the four ways a bed can stand. */
    private static final int[][] FACINGS = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

    @Test
    void theTilesBesideABed() {
        int headX = 10, headZ = -20;
        for (int[] toward : FACINGS) {
            int tx = toward[0], tz = toward[1];
            // One step across the bed: to one long side.
            int px = tz, pz = -tx;
            int footX = headX - tx, footZ = headZ - tz;
            String bed = "bed facing " + tx + "," + tz;

            assertSame(Tile.FOOT, BedMoves.tile(headX, headZ, tx, tz, footX - tx, footZ - tz), bed);
            assertSame(Tile.HEAD, BedMoves.tile(headX, headZ, tx, tz, headX + tx, headZ + tz), bed);
            for (int side = -1; side <= 1; side += 2) {
                assertSame(Tile.SIDE_HEAD, BedMoves.tile(headX, headZ, tx, tz, headX + side * px, headZ + side * pz), bed);
                assertSame(Tile.SIDE_FOOT, BedMoves.tile(headX, headZ, tx, tz, footX + side * px, footZ + side * pz), bed);
                // The four corners touch the bed with a corner only.
                assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, headX + tx + side * px, headZ + tz + side * pz), bed);
                assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, footX - tx + side * px, footZ - tz + side * pz), bed);
                // Two tiles off at the side.
                assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, headX + 2 * side * px, headZ + 2 * side * pz), bed);
            }
            // On the bed itself, and two tiles off its ends.
            assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, headX, headZ), bed);
            assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, footX, footZ), bed);
            assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, footX - 2 * tx, footZ - 2 * tz), bed);
            assertSame(Tile.ELSEWHERE, BedMoves.tile(headX, headZ, tx, tz, headX + 2 * tx, headZ + 2 * tz), bed);

            // Six tiles touch a bed with a whole side, and from each of them the look at the bed lands on the bed.
            int beside = 0;
            for (int x = headX - 4; x <= headX + 4; x++) {
                for (int z = headZ - 4; z <= headZ + 4; z++) {
                    Tile tile = BedMoves.tile(headX, headZ, tx, tz, x, z);
                    int[] look = BedMoves.towardBed(headX, headZ, tx, tz, x, z);
                    assertEquals(tile.besideBed, look != null, bed + " at " + x + "," + z);
                    if (look == null) continue;
                    beside++;
                    assertEquals(1, Math.abs(look[0]) + Math.abs(look[1]), bed + " at " + x + "," + z + ": one step");
                    int atX = x + look[0], atZ = z + look[1];
                    boolean onBed = atX == headX && atZ == headZ || atX == footX && atZ == footZ;
                    assertTrue(onBed, bed + " at " + x + "," + z + " looks at " + atX + "," + atZ + ", which is not the bed");
                }
            }
            assertEquals(6, beside, bed + ": tiles right beside it");
            // From the foot tile it looks up the bed, from past the pillow down it.
            assertEquals(tx, BedMoves.towardBed(headX, headZ, tx, tz, footX - tx, footZ - tz)[0]);
            assertEquals(tz, BedMoves.towardBed(headX, headZ, tx, tz, footX - tx, footZ - tz)[1]);
            assertEquals(-tx, BedMoves.towardBed(headX, headZ, tx, tz, headX + tx, headZ + tz)[0]);
            assertEquals(-tz, BedMoves.towardBed(headX, headZ, tx, tz, headX + tx, headZ + tz)[1]);
        }
        assertTrue(Tile.FOOT.besideBed && Tile.SIDE_FOOT.besideBed && Tile.SIDE_HEAD.besideBed && Tile.HEAD.besideBed);
        assertTrue(!Tile.ELSEWHERE.besideBed);
    }

    /**
     * The mirror of {@link #theStandingClipKeysWhateverTheWakeClipLeavesOffRest}. On the frame the body is laid in the
     * bed the gesture track lets go of every bone (it never eases out on a body in a bed), and bed_in takes over on
     * the sleep track with no blend. A channel a ready clip ends on away from rest, at the top of its hop, that
     * bed_in does not key at all would still show where the ready clip left it and ease back over the next tick: a
     * piece of the standing pose on the lying body. (Nothing to compare until such a pair is packed.)
     */
    @Test
    void theHopIntoBedKeysWhateverAReadyClipLeavesOffRest() throws IOException {
        if (!Files.exists(BED)) return;
        Map<String, Object> clips = object(object(new Json(Files.readString(BED)).value()).get("animations"));
        Object lying = clips.get(BedMoves.IN_CLIP);
        if (lying == null) return;
        Map<String, Object> mine = object(object(lying).get("bones"));
        for (Ready ready : Ready.values()) {
            Object standing = clips.get(ready.clip);
            if (standing == null) continue;
            for (Map.Entry<String, Object> bone : object(object(standing).get("bones")).entrySet()) {
                for (Map.Entry<String, Object> channel : object(bone.getValue()).entrySet()) {
                    if (endsOnRest(channel.getKey(), channel.getValue())) continue;
                    Object keyed = mine.get(bone.getKey());
                    assertTrue(keyed != null && object(keyed).containsKey(channel.getKey()),
                            BedMoves.IN_CLIP + " does not key the " + channel.getKey() + " of " + bone.getKey() + ", which "
                                    + ready.clip + " ends on away from rest: it would show on the lying body for a tick");
                }
            }
        }
    }

    // -------------------------------------------------------------------------

    private static double number(Object value) {
        return assertInstanceOf(Double.class, value);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object value) {
        return (Map<String, Object>) assertInstanceOf(Map.class, value);
    }

    /** Just enough JSON for these files, keys in file order: the unit tests have no gson (as in client/SleepClipsTest). */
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
