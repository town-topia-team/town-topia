package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StallCuesTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");

    @Test
    void everyPieceHasItsSound() throws Exception {
        String json = Files.readString(ASSETS.resolve("sounds.json"));
        for (StallCues.Piece piece : StallCues.PIECES) {
            Matcher m = Pattern.compile("\"merchant_" + piece.name() + "\": .*\"towntopia:(merchant/\\w+)\"").matcher(json);
            assertTrue(m.find(), piece.name() + " in sounds.json");
            assertTrue(Files.exists(ASSETS.resolve("sounds/" + m.group(1) + ".ogg")), piece.name() + " file");
        }
    }

    @Test
    void soundsComeInOrderAndNoneIsLate() {
        for (MerchantKind kind : MerchantKind.values())
            for (String layout : new String[] {"full", "smaller", "smallest"})
                for (String variant : new String[] {null, "hang", "lean"})
                    for (boolean unpack : new boolean[] {true, false}) {
                        List<StallCues.Cue> cues = StallCues.of(kind, unpack, layout, variant);
                        assertTrue(cues.size() >= 4);
                        for (int i = 0; i < cues.size(); i++) {
                            StallCues.Cue c = cues.get(i);
                            assertTrue(StallCues.PIECES.contains(c.piece()));
                            assertTrue(i == 0 || c.clip() > cues.get(i - 1).clip());
                            // a piece that would have to start before the clip does is heard late
                            assertTrue(Math.abs(c.startTick() / 20.0 + c.piece().hit() - c.clip()) <= 0.0251, c.toString());
                        }
                    }
    }
}
