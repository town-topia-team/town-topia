package com.alex.test.entity.merchant;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How long each of a merchant's clips is, in ticks, read from his animation file (the clip tool sets the lengths;
 * the routine waits them out). Read once on the server ({@link #load}); without it a caller's fallback length holds.
 */
public final class MerchantClipLengths {

    private static final Pattern CLIP = Pattern.compile(
            "\"([a-z0-9_]+)\"\\s*:\\s*\\{\\s*\"loop\"\\s*:\\s*(?:true|false)\\s*,\\s*\"animation_length\"\\s*:\\s*([0-9.]+)");
    private static final Map<MerchantKind, Map<String, Integer>> LENGTHS = new EnumMap<>(MerchantKind.class);

    private MerchantClipLengths() {}

    /** Every clip's length in ticks (20 a second) in an animation file's text. */
    public static Map<String, Integer> parse(String json) {
        Map<String, Integer> out = new HashMap<>();
        Matcher m = CLIP.matcher(json);
        while (m.find()) out.put(m.group(1), (int) Math.round(Double.parseDouble(m.group(2)) * 20));
        return out;
    }

    /** Reads each kind's file through {@code text} (model name to file text, or null when missing). */
    public static synchronized void load(Function<String, String> text) {
        for (MerchantKind k : MerchantKind.values()) {
            String json = text.apply(k.model());
            if (json != null) LENGTHS.put(k, parse(json));
        }
    }

    /** The clip's length in ticks, or {@code fallback} when the file was not read or has no such clip. */
    public static synchronized int ticks(MerchantKind kind, String clip, int fallback) {
        Map<String, Integer> m = LENGTHS.get(kind);
        Integer t = m == null ? null : m.get(clip);
        return t == null ? fallback : t;
    }
}
