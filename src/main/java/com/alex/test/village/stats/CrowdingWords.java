package com.alex.test.village.stats;

import com.alex.test.Tr;
import net.minecraft.network.chat.MutableComponent;

/**
 * What the player reads about a crowded room, in their own language. Simple enough for a child: what is wrong, that it
 * makes them unhappy, and what to do. Never a number of how many "fit": the player read that as beds that would not be
 * used, when every bed is still slept in.
 */
public final class CrowdingWords {
    private CrowdingWords() {}

    /** More villagers live here than fit. */
    public static MutableComponent cramped(int living) {
        return Tr.c("screen.dynamicvillages.crowded.living", "Too crowded! The %s villagers living here are unhappy.", living);
    }

    /** More villagers were inside at once than fit. */
    public static MutableComponent busy(int bodies) {
        return Tr.c("screen.dynamicvillages.crowded.inside", "Too crowded! %s villagers were inside at once and got unhappy.", bodies);
    }

    /** Its beds would crowd it once all are taken. */
    public static MutableComponent beds(int beds) {
        return Tr.c("screen.dynamicvillages.crowded.beds", "This house is too small for %s villagers, so they will be unhappy.", beds);
    }

    /** What to do about it, naming the ceiling only when the room has low ones. */
    public static MutableComponent fix(int lowCeilingTiles) {
        return lowCeilingTiles > 0
                ? Tr.c("screen.dynamicvillages.crowded.fix_ceiling", "Make the room bigger, or make the ceiling at least 3 blocks high.")
                : Tr.c("screen.dynamicvillages.crowded.fix", "Make the room bigger.");
    }
}
