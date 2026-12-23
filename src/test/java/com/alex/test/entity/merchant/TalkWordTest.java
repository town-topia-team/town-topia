package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.StallRoutine.Phase;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A merchant's answers as they travel, and the clip each becomes. */
class TalkWordTest {

    private static final List<Phase> HANDS_FULL =
            List.of(Phase.SIGN_UP, Phase.UNPACK, Phase.RISE, Phase.PACK_UP, Phase.SIGN_DOWN);

    // ---- the word

    @Test
    void aWordSaysWhatItWasMadeOf() {
        for (MerchantTalk talk : MerchantTalk.values())
            for (int count : new int[] {0, 1, 2, 1000, Integer.MAX_VALUE, Integer.MIN_VALUE, -1}) {
                int word = TalkWord.of(count, talk);
                assertEquals(talk, TalkWord.talk(word), "count " + count);
                assertNotEquals(TalkWord.NONE, word);
            }
    }

    @Test
    void theSameAnswerTwiceIsTwoWords() {
        for (MerchantTalk talk : MerchantTalk.values()) {
            Set<Integer> seen = new HashSet<>();
            for (int count = 1; count <= 500; count++) assertTrue(seen.add(TalkWord.of(count, talk)), talk + " " + count);
        }
    }

    @Test
    void noWordAndAnUnknownWordSayNothing() {
        assertNull(TalkWord.talk(TalkWord.NONE));
        assertNull(TalkWord.talk(5 << 4), "a count without an answer");
        assertNull(TalkWord.talk(MerchantTalk.values().length + 1), "an answer of a newer version");
    }

    // ---- where he is

    /** His clip for a look that just arrived, standing still. */
    private static String look(MerchantKind kind, Phase phase, boolean laidOut, boolean sat) {
        return TalkWord.clip(TalkWord.of(3, MerchantTalk.LOOK), kind, phase, laidOut, sat, false, false, 0);
    }

    @Test
    void theMiniAnswersSittingAtHisBoxAndStandingEverywhereElse() {
        assertEquals("talk_look", look(MerchantKind.MINI, Phase.TRADING, true, true));
        assertEquals("talk_look_stand", look(MerchantKind.MINI, Phase.TRADING, false, false), "no room for a stall");
        for (Phase p : Phase.values())
            if (p != Phase.TRADING && !HANDS_FULL.contains(p))
                for (boolean laidOut : new boolean[] {true, false})
                    assertEquals("talk_look_stand", look(MerchantKind.MINI, p, laidOut, false), p + "");
    }

    @Test
    void theMiniSittingDownLetsTheAnswerGo() {
        assertNull(look(MerchantKind.MINI, Phase.TRADING, true, false));
    }

    @Test
    void theOtherTwoHaveOneClipEverywhere() {
        for (MerchantKind kind : List.of(MerchantKind.MID, MerchantKind.LARGE))
            for (Phase p : Phase.values())
                for (boolean laidOut : new boolean[] {true, false})
                    assertEquals(HANDS_FULL.contains(p) ? null : "talk_look", look(kind, p, laidOut, false), kind + " " + p);
    }

    @Test
    void withHisHandsFullNobodyAnswers() {
        for (MerchantKind kind : MerchantKind.values())
            for (Phase p : HANDS_FULL)
                for (boolean playing : new boolean[] {true, false})
                    assertNull(TalkWord.clip(TalkWord.of(1, MerchantTalk.NOD), kind, p, true, true, false, playing, 0), kind + " " + p);
    }

    @Test
    void everyClipItNamesIsHis() {
        for (MerchantKind kind : MerchantKind.values())
            for (Phase p : Phase.values())
                for (MerchantTalk talk : MerchantTalk.values())
                    for (int flags = 0; flags < 4; flags++) {
                        String clip = TalkWord.clip(TalkWord.of(9, talk), kind, p, (flags & 1) > 0, (flags & 2) > 0, false, false, 0);
                        if (clip != null) assertTrue(kind.clips().contains(clip), kind + " " + p + " " + clip);
                    }
    }

    // ---- moving, late, already on

    private static String mid(int word, boolean moving, boolean playing, int age) {
        return TalkWord.clip(word, MerchantKind.MID, Phase.TRADING, true, false, moving, playing, age);
    }

    @Test
    void onHisWayHeDoesNotAnswer() {
        int word = TalkWord.of(1, MerchantTalk.GREET);
        assertNull(mid(word, true, false, 0));
        assertNull(mid(word, true, true, 10), "and an answer under way ends");
        assertEquals("talk_greet", mid(word, false, false, 0));
    }

    @Test
    void aWordIsBegunOnlyWhileFresh() {
        int word = TalkWord.of(1, MerchantTalk.REFUSE);
        assertEquals("talk_refuse", mid(word, false, false, 0));
        assertEquals("talk_refuse", mid(word, false, false, TalkWord.FRESH_TICKS));
        assertNull(mid(word, false, false, TalkWord.FRESH_TICKS + 1), "he would lag behind the seller");
        assertNull(mid(word, false, false, -1), "it was there when the player walked up");
    }

    @Test
    void theOnePlayingGoesOnWhateverItsAge() {
        int word = TalkWord.of(1, MerchantTalk.REFUSE);
        assertEquals("talk_refuse", mid(word, false, true, 44));
        assertNull(mid(TalkWord.NONE, false, true, 44), "until the server ends it");
    }
}
