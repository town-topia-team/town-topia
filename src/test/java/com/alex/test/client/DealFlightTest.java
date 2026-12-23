package com.alex.test.client;

import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole deals frame by frame: good and emerald are at one place at a time, and never jump. */
class DealFlightTest {

    private static final double PX = 1 / 16.0;
    private static final MerchantTalk[] DEALS = {MerchantTalk.AGREE, MerchantTalk.AGREE_SHORT};

    /** One deal, played as CookProps, MerchantHeldGoodLayer and TradeFlight play it. */
    private static final class Play {
        final DealFlight flight = new DealFlight(7);
        final MerchantKind kind;
        final MerchantTalk deal;
        final String what;
        final double apart;
        /** The Tradesman's clock minus the merchant's. */
        final float ahead;
        int frame = 100;
        /** Where good and emerald were seen in this frame, null for nowhere; and how: S his fist, A the air, M the merchant. */
        double[] good, emerald;
        char goodBy, emeraldBy;
        int seen;
        String story = "";

        Play(MerchantKind kind, MerchantTalk deal, float ahead, double apart) {
            this.kind = kind;
            this.deal = deal;
            this.ahead = ahead;
            this.apart = apart;
            what = kind + " " + deal + ", clock " + ahead + " ahead, " + apart + " blocks apart";
        }

        /** One frame, the merchant's clip {@code merchant} seconds in; which of the two is drawn, and who comes first. */
        void frame(float merchant, boolean sellerDrawn, boolean merchantDrawn, boolean sellerFirst) {
            frame++;
            good = emerald = null;
            goodBy = emeraldBy = '-';
            seen = 0;
            if (sellerDrawn && sellerFirst) seller(merchant + ahead);
            if (merchantDrawn) merchant(merchant);
            if (sellerDrawn && !sellerFirst) seller(merchant + ahead);
            double[] at = new double[3];
            float over = flight.goodInAir(frame);
            if (over >= 0f) {
                DealFlight.between(flight.goodFrom, flight.palm, over, DealFlight.GOOD_RISE, at);
                good(over == 1f ? 'M' : 'A', at.clone());
            }
            over = flight.emeraldInAir(frame);
            if (over >= 0f) {
                DealFlight.between(flight.emeraldFrom, flight.fist, over, DealFlight.EMERALD_RISE, at);
                emerald(over == 0f ? 'M' : 'A', at.clone());
            }
            flight.close(frame);
            if (story.isEmpty() || story.charAt(story.length() - 1) != now()) story += now();
        }

        private char now() { return goodBy != '-' ? goodBy : emeraldBy != '-' ? Character.toLowerCase(emeraldBy) : '-'; }

        private void seller(float seconds) {
            double[] fist = fist(seconds);
            set(flight.good, fist);
            set(flight.fist, fist);
            flight.seller(frame, deal, seconds);
            if (DealHand.sellerHasGood(deal, seconds)) good('S', fist);
            if (DealHand.sellerHasEmerald(deal, seconds)) emerald('S', fist);
        }

        private void merchant(float seconds) {
            double[] palm = palm(seconds);
            set(flight.palm, palm);
            flight.merchant(frame, kind, deal, seconds);
            if (flight.goodInPalm(frame, kind, deal, seconds) > 0f) good('M', palm);
            if (flight.emeraldInPalm(frame, kind, deal, seconds)) emerald('M', palm);
        }

        private void good(char by, double[] at) {
            assertTrue(good == null, what + ": two goods, " + goodBy + " and " + by + ", after " + story);
            good = at;
            goodBy = by;
            seen++;
        }

        private void emerald(char by, double[] at) {
            assertTrue(emerald == null, what + ": two emeralds, " + emeraldBy + " and " + by + ", after " + story);
            emerald = at;
            emeraldBy = by;
            seen++;
        }

        /** His fist: it swings back and then forward at what the clip does before the throw, 7.5 px in 0.05 s, and out for the emerald. */
        private double[] fist(float seconds) {
            double release = deal == MerchantTalk.AGREE ? 1.0 : 0.5, t = seconds - release;
            double ahead = t < -0.05 ? 2 : t < 0 ? 2 + 6.2 * (t + 0.05) / 0.05 : 8.2 + 3 * Math.sin(Math.min(t, 1.2) * 2.6);
            double up = t < -0.05 ? 21 : t < 0 ? 21 + 2.6 * (t + 0.05) / 0.05 : 23.6 + 5 * Math.sin(Math.min(t, 1.2) * 2.6);
            return new double[] {ahead * PX, up * PX, 6 * PX};
        }

        /** The merchant's open hand, which comes up and goes to his coat and back. */
        private double[] palm(float seconds) {
            return new double[] {apart - (9 + 3 * Math.sin(seconds * 4)) * PX, (18 + 3 * Math.cos(seconds * 5)) * PX, (6 + Math.sin(seconds * 3)) * PX};
        }

        private static void set(DealFlight.Spot spot, double[] at) {
            spot.x = at[0];
            spot.y = at[1];
            spot.z = at[2];
        }

        /** In the merchant's coat between the two, for a frame or so. */
        boolean pocketed(float merchant) {
            return DealHand.good(kind, deal, merchant, merchant + ahead, true) <= 0f && merchant > (deal == MerchantTalk.AGREE ? 1.6f : 0.88f)
                    && !DealHand.emerald(kind, deal, merchant, merchant + ahead, true) && merchant < (deal == MerchantTalk.AGREE ? 1.81f : 1.03f);
        }
    }

    private static double away(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    private static float length(MerchantTalk deal) { return deal.ticks() / 20f - 0.1f; }

    @Test
    void oneThingAtATimeAndNoJumpsWhateverTheClocksDo() {
        for (MerchantKind kind : MerchantKind.values()) for (MerchantTalk deal : DEALS) for (double apart : new double[] {2, 2.5})
            for (int clock = -10; clock <= 10; clock++) for (int phase = 0; phase < 4; phase++) {
                Play play = new Play(kind, deal, clock / 100f * 0.999f, apart);
                double[] good = null, emerald = null;
                for (float s = 0.12f + phase / 240f; s < length(deal); s += 1 / 60f) {
                    play.frame(s, true, true, phase % 2 == 0);
                    assertTrue(play.seen == 1 || play.seen == 0 && play.pocketed(s), play.what + ": " + play.seen + " things at " + s + ", " + play.story);
                    if (good != null && play.good != null) assertTrue(away(good, play.good) <= 3 * PX, play.what + ": the good jumps "
                            + away(good, play.good) / PX + " px at " + s + ", " + play.story);
                    if (emerald != null && play.emerald != null) assertTrue(away(emerald, play.emerald) <= 3 * PX, play.what + ": the emerald jumps "
                            + away(emerald, play.emerald) / PX + " px at " + s + ", " + play.story);
                    good = play.good;
                    emerald = play.emerald;
                }
                assertEquals("SAMmas", play.story.replace("-", ""), play.what);
            }
    }

    /** Between 5 and 240 frames a second, uneven ones too: still one thing at a time. */
    @Test
    void atAnyFrameRate() {
        for (int seed = 0; seed < 400; seed++) {
            SplittableRandom random = new SplittableRandom(seed);
            Play play = new Play(MerchantKind.values()[seed % 3], DEALS[seed / 3 % 2], (float) random.nextDouble(-0.099, 0.099), 2);
            double most = 1 / random.nextDouble(5, 240);
            for (float s = 0.12f; s < length(play.deal); s += (float) random.nextDouble(most / 3, most)) {
                play.frame(s, true, true, random.nextBoolean());
                assertTrue(play.seen == 1 || play.seen == 0 && play.pocketed(s), play.what + ": " + play.seen + " things at " + s + ", " + play.story);
            }
        }
    }

    /** The first frame somewhere in the middle: what was thrown before that is in the hand it was going to. */
    @Test
    void whoComesLateSeesNoFlightThatHasBegun() {
        for (MerchantKind kind : MerchantKind.values()) for (MerchantTalk deal : DEALS) for (int from = 0; from < 40; from++) {
            Play play = new Play(kind, deal, 0f, 2);
            float release = deal == MerchantTalk.AGREE ? 1f : 0.5f, start = release + from / 100f * 0.8f + 0.005f;
            for (float s = start; s < length(deal); s += 1 / 60f) {
                play.frame(s, true, true, true);
                assertTrue(play.seen == 1 || play.seen == 0 && play.pocketed(s), play.what + ": " + play.seen + " things at " + s);
                assertFalse(play.goodBy == 'A', "nobody saw it leave");
            }
            assertTrue(play.story.endsWith("mas"), play.what + ", from " + start + ": but the emerald flies, " + play.story);
        }
    }

    /** One of them out of sight for some frames: never two of a thing, and it is not nowhere while both are to be seen. */
    @Test
    void withOneOfThemOutOfSightItIsWithTheOther() {
        for (int seed = 0; seed < 3000; seed++) {
            SplittableRandom random = new SplittableRandom(seed);
            Play play = new Play(MerchantKind.values()[seed % 3], DEALS[seed / 3 % 2], (float) random.nextDouble(-0.099, 0.099), 2);
            boolean seller = random.nextBoolean(), merchant = random.nextBoolean();
            for (float s = 0.12f; s < length(play.deal); s += 1 / 60f) {
                if (random.nextInt(12) == 0) seller = !seller;
                if (random.nextInt(12) == 0) merchant = !merchant;
                play.frame(s, seller, merchant, random.nextBoolean());                    // two at once fail inside
                if (seller && merchant) assertTrue(play.seen == 1 || play.pocketed(s), play.what + ", seed " + seed + ": nothing at " + s + ", " + play.story);
                if (!seller && !merchant) assertEquals(0, play.seen, "nobody is drawn, nothing hangs in the air");
            }
        }
    }

    @Test
    void theTradesmanAloneThrowsItAndTheMerchantAloneJustHasIt() {
        for (MerchantTalk deal : DEALS) {
            Play seller = new Play(MerchantKind.MID, deal, 0f, 2), merchant = new Play(MerchantKind.MID, deal, 0f, 2);
            for (float s = 0.12f; s < length(deal); s += 1 / 60f) {
                seller.frame(s, true, false, true);
                merchant.frame(s, false, true, true);
            }
            assertEquals("S-s", seller.story);
            assertEquals("-Mm-", merchant.story.replace("M-m", "Mm"));
        }
    }

    /** More than 0.1 s apart (a hitch, one clip begun late): nothing flies, and still there is one of each. */
    @Test
    void clocksFarApartMeanNoFlight() {
        for (MerchantTalk deal : DEALS) for (float ahead : new float[] {-0.3f, -0.12f, 0.12f, 0.3f}) {
            Play play = new Play(MerchantKind.LARGE, deal, ahead, 2);
            for (float s = 0.12f; s < length(deal) - 0.3f; s += 1 / 60f) {
                play.frame(s, true, true, true);
                assertTrue(play.seen == 1 || play.pocketed(s), play.what + ": " + play.seen + " at " + s + ", " + play.story);
            }
            assertEquals("SMms", play.story.replace("-", ""), play.what);
        }
    }

    /** The game is paused, or the world stands still: so does what is in the air. */
    @Test
    void whileTheClocksStandNothingDrifts() {
        Play play = new Play(MerchantKind.MINI, MerchantTalk.AGREE, 0.04f, 2);
        float s = 0.8f;
        for (; s < 1.15f; s += 1 / 60f) play.frame(s, true, true, true);
        assertEquals('A', play.goodBy);
        play.frame(s, true, true, true);
        double[] at = play.good;
        for (int i = 0; i < 500; i++) {
            play.frame(s, true, true, i % 2 == 0);
            assertEquals(0.0, away(at, play.good), 1e-9);
        }
    }

    /** Frames without the world (a full screen, a loading one) end a flight; the next deal has its own. */
    @Test
    void aGapEndsAFlightAndTheNextDealFliesAgain() {
        Play play = new Play(MerchantKind.MID, MerchantTalk.AGREE, 0f, 2);
        for (float s = 0.8f; s < 1.1f; s += 1 / 60f) play.frame(s, true, true, true);
        assertEquals('A', play.goodBy);
        play.frame += 3;
        play.frame(1.12f, true, true, true);
        assertEquals('M', play.goodBy);
        assertFalse(play.flight.forgotten(play.frame + 20));
        assertTrue(play.flight.forgotten(play.frame + 21));
        play.story = "";
        for (float s = 0.12f; s < length(MerchantTalk.AGREE); s += 1 / 60f) play.frame(s, true, true, true);
        assertEquals("SAMmas", play.story.replace("-", ""));
    }

    @Test
    void theArc() {
        DealFlight.Spot a = new DealFlight.Spot(), b = new DealFlight.Spot();
        a.x = 1;
        a.y = 2;
        b.x = 3;
        b.y = 1;
        b.z = 4;
        double[] at = new double[3];
        DealFlight.between(a, b, 0f, 0.3f, at);
        assertEquals(0.0, away(at, new double[] {1, 2, 0}), 1e-6);
        DealFlight.between(a, b, 1f, 0.3f, at);
        assertEquals(0.0, away(at, new double[] {3, 1, 4}), 1e-6);
        DealFlight.between(a, b, 0.5f, 0.3f, at);
        assertEquals(0.0, away(at, new double[] {2, 1.8, 2}), 1e-6);
    }
}
