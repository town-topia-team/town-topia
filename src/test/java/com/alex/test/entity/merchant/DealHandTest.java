package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a merchant has in his hand at each moment of a deal. */
class DealHandTest {

    private static final MerchantTalk[] DEALS = {MerchantTalk.AGREE, MerchantTalk.AGREE_SHORT};

    @Test
    void firstTheGoodThenTheEmeraldThenNothing() {
        for (MerchantKind kind : MerchantKind.values()) for (MerchantTalk talk : DEALS) {
            DealHand.Times t = DealHand.times(kind, talk);
            String what = kind + " " + talk + " " + t;
            float release = talk == MerchantTalk.AGREE ? 1f : 0.5f, caught = talk == MerchantTalk.AGREE ? 1.35f : 0.85f;
            assertTrue(caught < t.pocket() && t.pocket() < t.gone() && t.gone() <= t.emerald() && t.emerald() < t.flick(), what);
            assertTrue(t.emerald() - t.gone() < 0.05f, "his hand is empty for a frame at most: " + what);
            assertTrue(DealHand.snatched(talk) * 20 < talk.ticks(), "his answer is still on when he has to let go of the emerald: " + what);
            for (boolean flies : new boolean[] {false, true}) {
                float from = flies ? caught : release, until = flies ? t.flick() : DealHand.snatched(talk), before = 1f;
                for (int i = 0; i <= talk.ticks() * 10; i++) {
                    float s = i / 200f, good = DealHand.good(kind, talk, s, s, flies);
                    boolean emerald = DealHand.emerald(kind, talk, s, s, flies);
                    assertFalse(good > 0f && emerald, what + " both at " + s);
                    assertTrue(good >= 0f && good <= 1f, what);
                    assertEquals(s >= from && s < t.gone(), good > 0f, what + " at " + s);
                    assertEquals(s >= t.emerald() && s < until, emerald, what + " at " + s);
                    if (s >= from) {
                        assertTrue(good <= before, "it never comes out again: " + what + " at " + s);
                        assertTrue(before - good < 0.13f, "it never pops: " + what + " at " + s);
                        before = good;
                    }
                }
            }
        }
    }

    @Test
    void hisHandClosesOnTheWholeGood() {
        for (MerchantKind kind : MerchantKind.values()) {
            assertEquals(1f, DealHand.good(kind, MerchantTalk.AGREE, 1.35f, 1.35f, true));
            assertEquals(1f, DealHand.good(kind, MerchantTalk.AGREE_SHORT, 0.85f, 0.85f, true));
        }
    }

    @Test
    void whatFliesGoesOverOnce() {
        assertEquals(-1f, DealHand.goodInAir(MerchantTalk.AGREE, 0.99f, 0.99f));
        assertEquals(0f, DealHand.goodInAir(MerchantTalk.AGREE, 1f, 1f));
        assertEquals(0.5f, DealHand.goodInAir(MerchantTalk.AGREE, 1.175f, 1.175f), 1e-4f);
        assertEquals(-1f, DealHand.goodInAir(MerchantTalk.AGREE, 1.35f, 1.35f));
        assertEquals(0.5f, DealHand.emeraldInAir(MerchantTalk.AGREE, 2.075f, 2.075f), 1e-4f);
        assertEquals(0.5f, DealHand.goodInAir(MerchantTalk.AGREE_SHORT, 0.675f, 0.675f), 1e-4f);
        assertEquals(0.5f, DealHand.emeraldInAir(MerchantTalk.AGREE_SHORT, 1.275f, 1.275f), 1e-4f);
        // The Tradesman's clock 0.1 s ahead: it leaves by his, lands by the merchant's, and is 0.45 s on its way.
        assertEquals(1 / 9f, DealHand.goodInAir(MerchantTalk.AGREE, 1.05f, 0.95f), 1e-4f);
    }

    @Test
    void inAnyOtherAnswerHisHandIsEmpty() {
        for (MerchantTalk talk : MerchantTalk.values()) {
            boolean deal = talk == MerchantTalk.AGREE || talk == MerchantTalk.AGREE_SHORT;
            assertEquals(deal, talk.takesGood(), talk + "");
            for (MerchantKind kind : MerchantKind.values()) for (int i = 0; !deal && i <= talk.ticks(); i++) {
                for (boolean flies : new boolean[] {false, true}) {
                    assertEquals(0f, DealHand.good(kind, talk, i / 20f, i / 20f, flies));
                    assertFalse(DealHand.emerald(kind, talk, i / 20f, i / 20f, flies));
                }
            }
        }
    }
}
