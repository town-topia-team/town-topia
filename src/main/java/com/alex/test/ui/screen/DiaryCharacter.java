package com.alex.test.ui.screen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What kind of diary writer a villager is, for life (diary characters round 4,
 * docs/features/village-life/2026-12-21-diary-characters.plan.md). Worked out from its lasting number, so nothing is
 * saved or sent; its words are in {@link DiaryCharacterWords}. Children have none: they keep their own voice.
 */
enum DiaryCharacter {
    FOODIE, WORRIER, GRUMBLER, DREAMER, JOKER, GOSSIP, NATURE, PROUD;

    /**
     * The character that goes with this hash. Someone who keeps to themselves is never a gossip, and someone easygoing
     * is never proud of its work: it would argue with the rest of their words.
     */
    @Nullable
    static DiaryCharacter of(long hash, boolean child, boolean keepsToItself, boolean easygoing) {
        if (child) return null;
        List<DiaryCharacter> fitting = new ArrayList<>(List.of(values()));
        if (keepsToItself) fitting.remove(GOSSIP);
        if (easygoing) fitting.remove(PROUD);
        return fitting.get((int) Math.floorMod(hash, (long) fitting.size()));
    }
}
