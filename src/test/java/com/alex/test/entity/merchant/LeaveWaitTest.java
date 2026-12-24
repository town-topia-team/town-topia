package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How long a talk keeps a merchant who wants to close up or go home. */
class LeaveWaitTest {

    private static final long DUSK = 13_000, EVENING = com.alex.test.village.visitors.TravelerCamp.CAMP_FROM_CLOCK;
    private final LeaveWait wait = new LeaveWait();

    @Test
    void withoutATalkHeGoesAtOnce() {
        assertFalse(wait.holds(DUSK, false));
        assertTrue(wait.over(DUSK));
    }

    @Test
    void aTalkUnderWayIsHeardOut() {
        for (int t = 0; t < 200; t++) {
            assertTrue(wait.holds(DUSK + t, true), "tick " + t);
            assertFalse(wait.over(DUSK + t));
        }
        assertFalse(wait.holds(DUSK + 200, false), "it is over");
    }

    @Test
    void neverLongerThanTheLimit() {
        int held = 0;
        for (int t = 0; t < 5_000; t++) if (wait.holds(DUSK + t, true)) held++;
        assertEquals(LeaveWait.LIMIT_TICKS, held);
        assertTrue(wait.over(DUSK + 4_999), "and the seller still talking does not keep him from packing");
    }

    @Test
    void aTalkThatBeginsAfterwardsDoesNotHoldHim() {
        assertFalse(wait.holds(DUSK, false));
        assertFalse(wait.holds(DUSK + 1, true));
        assertTrue(wait.holds(DUSK + 1, true) == false && wait.over(DUSK + 1), "asked twice in a tick: the same");
    }

    @Test
    void whileHeDoesNotWantToGoNothingIsOver() {
        assertFalse(wait.over(0), "never asked");
        assertFalse(wait.holds(DUSK, false));
        assertFalse(wait.over(DUSK + LeaveWait.GAP_TICKS + 1), "the evening is over: the sellers hold him again");
    }

    @Test
    void theNextEveningStartsAfresh() {
        for (int t = 0; t < 700; t++) wait.holds(DUSK + t, true);
        assertTrue(wait.over(DUSK + 699));
        assertTrue(wait.holds(DUSK + 24_000, true));
        assertFalse(wait.over(DUSK + 24_000));
    }

    @Test
    void afterAGapTheSameTalkWouldHoldHimAnew() {
        for (int t = 0; t < LeaveWait.LIMIT_TICKS + 1; t++) wait.holds(DUSK + t, true);
        long later = DUSK + LeaveWait.LIMIT_TICKS + LeaveWait.GAP_TICKS + 1;
        assertTrue(wait.holds(later, true), "so VisitorEntity asks every tick, a player's open window or not");
    }

    /**
     * No sale begins while it is over, so it must never be over while he is there to trade. VisitorEntity asks every
     * tick from the camp's hour to midnight's end on (TravelerNight.takesOver), or once his leave time has come.
     */
    @Test
    void neverOverByDay() {
        for (int seed = 0; seed < 50; seed++) {
            var random = new java.util.SplittableRandom(seed);
            LeaveWait his = new LeaveWait();                                    // new, or just loaded from a save
            long day = random.nextInt(24_000), talksUntil = 0, dawn = Long.MIN_VALUE;
            for (long now = 1_000; now < 1_000 + 3 * 24_000; now++) {
                long clock = day % 24_000;
                if (random.nextInt(900) == 0) talksUntil = now + random.nextInt(700);
                if (clock >= EVENING) {
                    his.holds(now, now < talksUntil);
                    dawn = now;                                                 // the last tick he wanted to go
                } else if (now - dawn > LeaveWait.GAP_TICKS) {
                    assertFalse(his.over(now), "seed " + seed + ", " + clock + " o'clock");
                }
                boolean sleptThrough = clock > 13_000 && random.nextInt(3_000) == 0;
                day = sleptThrough ? (day / 24_000 + 1) * 24_000 : day + 1;
            }
        }
    }

    /** One who arrives in the evening buys nothing any more that day, and everything the next morning. */
    @Test
    void whoComesInTheEveningTradesInTheMorning() {
        for (long now = 0; now < 8_000; now++) {
            wait.holds(now, false);
            assertTrue(wait.over(now));
        }
        assertFalse(wait.over(8_000 + LeaveWait.GAP_TICKS));
    }

    /** After his leave time a clock runs, and when it is out he goes at once: goods and sign would vanish in one frame. */
    @Test
    void afterTheLongestWaitHeStillPacksUpInTimeIfNoWalkTakesLongerThanTenSeconds() throws IOException {
        for (MerchantKind kind : MerchantKind.values()) {
            Map<String, Integer> clips = MerchantClipLengths.parse(Files.readString(Path.of(
                    "src/main/resources/assets/towntopia/geckolib/animations/entity/" + kind.model() + ".animation.json")));
            int packing = clips.get(StallLayouts.packClip(StallLayouts.FALLBACK, null));
            for (StallLayout layout : StallLayouts.of(kind)) {
                List<String> variants = layout.variants().isEmpty() ? Collections.singletonList(null) : layout.variants();
                for (String variant : variants) packing = Math.max(packing, clips.get(StallLayouts.packClip(layout, variant)));
            }
            long left = TravelerLifecycleRules.LEAVE_HOLD_TICKS - LeaveWait.LIMIT_TICKS - kind.riseTicks() - packing
                    - 2L * kind.signTicks();
            assertTrue(left >= 2 * 200, kind + " has " + left + " ticks left to walk to his goods and to his sign, 10 s each");
        }
    }

    @Test
    void aSkippedTickIsStillTheSameEvening() {
        assertFalse(wait.holds(DUSK, false));
        assertFalse(wait.holds(DUSK + LeaveWait.GAP_TICKS, true));
    }
}
