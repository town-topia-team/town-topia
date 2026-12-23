package com.alex.test.village.villagers.relichunter;

import java.util.List;
import java.util.Objects;

/**
 * What the merchant pays for one decorated pot, by its four faces: 1 for a
 * plain brick pot, 1 more for every sherd, and 6 for four of the same sherd.
 *
 * <pre>
 *   sherds   0   1   2   3   4 mixed   4 matching
 *   price    1   2   3   4   5         6
 * </pre>
 *
 * Minecraft-free: a face is a sherd's item id, or "" (or null) for a brick.
 */
public final class PotPrice {

    private PotPrice() {}

    public static final int PLAIN = 1;
    public static final int MATCHING_SET = 6;
    public static final int FACES = 4;

    /** The price for these faces; missing faces count as bricks. */
    public static int of(List<String> faces) {
        int sherds = 0;
        String first = null;
        boolean allSame = true;
        for (int i = 0; i < FACES; i++) {
            String face = i < faces.size() ? faces.get(i) : null;
            if (face == null || face.isEmpty()) {
                allSame = false;
                continue;
            }
            sherds++;
            if (first == null) first = face;
            else if (!Objects.equals(first, face)) allSame = false;
        }
        if (sherds == FACES && allSame) return MATCHING_SET;
        return PLAIN + sherds;
    }
}
