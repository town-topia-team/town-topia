package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MerchantTalkTest {

    @Test
    void eachAnswerNamesItsClipAndLength() {
        assertAnswer("talk_greet", 40, MerchantTalk.GREET);
        assertAnswer("talk_look", 48, MerchantTalk.LOOK);
        assertAnswer("talk_doubt", 48, MerchantTalk.DOUBT);
        assertAnswer("talk_refuse", 44, MerchantTalk.REFUSE);
        assertAnswer("talk_agree", 76, MerchantTalk.AGREE);
        assertAnswer("talk_agree_short", 44, MerchantTalk.AGREE_SHORT);
        assertAnswer("talk_nod", 32, MerchantTalk.NOD);
        assertEquals(7, MerchantTalk.values().length);
    }

    private static void assertAnswer(String clip, int ticks, MerchantTalk talk) {
        assertEquals(clip, talk.clip());
        assertEquals(ticks, talk.ticks(), clip);
    }

    @Test
    void hisBubblePicksTheAnswer() {
        assertEquals(MerchantTalk.GREET, MerchantTalk.forIcon("emote_greeting"));
        assertEquals(MerchantTalk.LOOK, MerchantTalk.forIcon("emote_question"));
        assertEquals(MerchantTalk.LOOK, MerchantTalk.forIcon("emote_surprised"));
        assertEquals(MerchantTalk.DOUBT, MerchantTalk.forIcon("emote_doubt"));
        assertEquals(MerchantTalk.DOUBT, MerchantTalk.forIcon("emote_confusion"));
        assertEquals(MerchantTalk.REFUSE, MerchantTalk.forIcon("emote_disagree"));
        assertEquals(MerchantTalk.NOD, MerchantTalk.forIcon("emote_agree"), "no toss to catch from the other sellers");
        assertEquals(MerchantTalk.NOD, MerchantTalk.forIcon("emote_gratitude"));
    }

    @Test
    void anyOtherBubbleHasNoAnswer() {
        assertNull(MerchantTalk.forIcon("topic_trading"));
        assertNull(MerchantTalk.forIcon("status_happy"));
        assertNull(MerchantTalk.forIcon(""));
    }
}
