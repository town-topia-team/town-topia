package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The merchants' answers in the animation files the game loads. A file written afresh by tools/merchant/MerchantClips.java
 * has none: run tools/trade/merchant/Splice.java after it.
 */
class MerchantTalkClipsTest {

    private static String text(MerchantKind kind) throws IOException {
        return Files.readString(Path.of("src/main/resources/assets/towntopia/geckolib/animations/entity/" + kind.model() + ".animation.json"));
    }

    @Test
    void everyAnswerIsAsLongAsTheSellersCountOn() throws IOException {
        for (MerchantKind kind : MerchantKind.values()) {
            Map<String, Integer> ticks = MerchantClipLengths.parse(text(kind));
            for (MerchantTalk talk : MerchantTalk.values()) {
                assertEquals(talk.ticks(), ticks.get(talk.clip()), kind + " " + talk.clip());
                String standing = talk.clip() + TalkWord.STANDING;
                assertEquals(kind == MerchantKind.MINI ? talk.ticks() : null, ticks.get(standing), kind + " " + standing);
            }
        }
    }

    @Test
    void noAnswerLoops() throws IOException {
        Pattern loop = Pattern.compile("\"(" + MerchantTalk.CLIP_PREFIX + "[a-z_]+)\"\\s*:\\s*\\{\\s*\"loop\"\\s*:\\s*(true|false)");
        for (MerchantKind kind : MerchantKind.values()) {
            int seen = 0;
            for (Matcher m = loop.matcher(text(kind)); m.find(); seen++) assertEquals("false", m.group(2), kind + " " + m.group(1));
            assertEquals(MerchantTalk.values().length * (kind == MerchantKind.MINI ? 2 : 1), seen, kind + "");
        }
    }
}
