package com.alex.test.village.brain;

import com.alex.test.village.brain.BedWays.Way;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Which way a villager gets over the edge of its bed (docs/features/sleep/2026-12-25-child-and-bed-variations.md). */
class BedWaysTest {

    @Test
    void theClipIsNamedAfterTheWayAndTheSide() {
        assertEquals("bed_off_kid_l", Way.KID.clip("bed_off_l"));
        assertEquals("bed_off_low_kid_r", Way.KID.clip("bed_off_low_r"));
        assertEquals("bed_on_f", Way.PLAIN.clip("bed_on_f"));
    }

    /** From getting ready at dusk to the last late sleeper's getting up it is one night, across the change of the day number. */
    @Test
    void oneNightHasOneNumber() {
        long day = 5 * 24000L;
        assertEquals(BedWays.night(day + 12_000), BedWays.night(day + 23_999));
        assertEquals(BedWays.night(day + 12_000), BedWays.night(day + 24_000 + 3_000));
        assertEquals(BedWays.night(day + 12_000) + 1, BedWays.night(day + 24_000 + 12_000));
    }

    /** Every way that can come up has a clip of the length the server waits for that move. */
    @Test
    void everyWayTakesAsLongAsTheServerWaits() {
        Map<String, Integer> ticks = BedMoves.clipTicks();
        for (boolean child : new boolean[]{false, true}) for (BedEdge edge : BedEdge.values()) for (boolean low : new boolean[]{false, true}) {
            if (low && !edge.low()) continue;
            for (BedMoves.Wake wake : wakes()) for (Way way : BedWays.outWays(child, low, wake)) {
                String clip = way.clip(low ? edge.offLowClip : edge.offClip);
                assertEquals(low ? BedMoves.OFF_LOW : BedMoves.OFF, ticks.get(clip), clip);
            }
            for (BedMoves.Ready ready : readies()) for (Way way : BedWays.inWays(child, low, ready)) {
                String clip = way.clip(low ? edge.onLowClip : edge.onClip);
                assertEquals(BedMoves.onTicks(child, low), BedMoves.ON_BLEND + ticks.get(clip), clip);
            }
        }
    }

    /** A cheerful one does not creak out of bed, a slow one does not spring; only the tired drop into it. */
    @Test
    void theWaysFitTheMood() {
        assertEquals(List.of(Way.PLAIN, Way.STIFF, Way.NOT_YET), BedWays.outWays(false, false, BedMoves.Wake.NORMAL));
        assertEquals(BedWays.outWays(false, false, BedMoves.Wake.NORMAL), BedWays.outWays(false, false, null));
        assertEquals(List.of(Way.PLAIN, Way.LIVELY), BedWays.outWays(false, false, BedMoves.Wake.BRISK));
        assertEquals(List.of(Way.NOT_YET, Way.STIFF), BedWays.outWays(false, false, BedMoves.Wake.SLOW));
        assertEquals(List.of(Way.PLAIN, Way.SETTLES), BedWays.inWays(false, false, BedMoves.Ready.NORMAL));
        assertEquals(List.of(Way.PLAIN, Way.DROPS), BedWays.inWays(false, false, BedMoves.Ready.TIRED));
        assertEquals(List.of(Way.KID, Way.KID_TUMMY), BedWays.outWays(true, false, BedMoves.Wake.BRISK));
        assertEquals(List.of(Way.KID), BedWays.outWays(true, true, BedMoves.Wake.LOW));
        assertEquals(List.of(Way.PLAIN), BedWays.outWays(false, true, BedMoves.Wake.LOW));
    }

    /** Only a happy child with room over its bed, about one night in three. */
    @Test
    void aHappyChildBouncesNowAndThen() {
        int bounced = 0;
        for (int v = 0; v < 50; v++) {
            UUID who = new UUID(v * 0x9E3779B97F4A7C15L, ~v * 31L);
            for (int day = 0; day < 60; day++) {
                if (BedMoves.bounces(true, SleepStyle.Mood.CONTENT, true, who, day)) bounced++;
                assertFalse(BedMoves.bounces(false, SleepStyle.Mood.CONTENT, true, who, day));
                assertFalse(BedMoves.bounces(true, SleepStyle.Mood.ORDINARY, true, who, day));
                assertFalse(BedMoves.bounces(true, SleepStyle.Mood.CONTENT, false, who, day));
                assertFalse(BedMoves.bounces(true, null, true, who, day));
            }
        }
        assertEquals(1000, bounced, 120);
    }

    /** Equal chances, and never the same way two nights running. */
    @Test
    void theWaysTakeTurns() {
        for (int v = 0; v < 60; v++) {
            UUID who = new UUID(v * 0x9E3779B97F4A7C15L, ~v * 31L);
            for (boolean child : new boolean[]{false, true}) for (BedMoves.Wake wake : wakes()) {
                List<Way> ways = BedWays.outWays(child, false, wake);
                Map<Way, Integer> seen = new HashMap<>();
                Way last = null;
                for (int night = 0; night < 24; night++) {
                    Way now = BedWays.out(who, night * 24000L + 24_100, child, false, wake);
                    assertTrue(ways.contains(now));
                    if (ways.size() > 1) assertNotEquals(last, now, "twice running");
                    seen.merge(now, 1, Integer::sum);
                    last = now;
                }
                for (Way way : ways) assertEquals(24.0 / ways.size(), seen.getOrDefault(way, 0), 1, way + " of " + ways);
            }
        }
    }

    private static BedMoves.Wake[] wakes() {
        return new BedMoves.Wake[]{null, BedMoves.Wake.NORMAL, BedMoves.Wake.BRISK, BedMoves.Wake.SLOW};
    }

    private static BedMoves.Ready[] readies() {
        return new BedMoves.Ready[]{null, BedMoves.Ready.NORMAL, BedMoves.Ready.TIRED};
    }
}
