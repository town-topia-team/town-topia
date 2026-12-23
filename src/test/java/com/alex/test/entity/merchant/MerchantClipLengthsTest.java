package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MerchantClipLengthsTest {

    @Test
    void readsEachClipsLengthInTicks() {
        String json = "{\"format_version\": \"1.8.0\", \"animations\": {"
                + "\"unpack_full\": {\"loop\": false, \"animation_length\": 4.5, \"bones\": {\"a\": {\"rotation\": {\"0.0\": [0, 0, 0]}}}},"
                + "\"idle\": {\n  \"loop\": true,\n  \"animation_length\": 4.0, \"bones\": {}}}}";
        Map<String, Integer> t = MerchantClipLengths.parse(json);
        assertEquals(90, t.get("unpack_full"));
        assertEquals(80, t.get("idle"));
        assertEquals(2, t.size(), "bone names are not clips");
    }

    @Test
    void anUnknownClipFallsBackToTheGivenLength() {
        assertEquals(37, MerchantClipLengths.ticks(MerchantKind.MINI, "no_such_clip", 37));
    }
}
