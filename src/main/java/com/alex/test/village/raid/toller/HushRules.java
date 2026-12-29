package com.alex.test.village.raid.toller;

/** The Hush, in numbers: a toll that swallows every sound, and his defenders stand still in it. No Minecraft in here, so it is tested. */
public final class HushRules {

    /** So long at most (ticks). A blow on his bell, or any bell of the village, ends it before. */
    public static final int LASTS = 200;
    /** A defender is told to stand still for so long at a time and told again while it lasts: nobody can stay behind in it. */
    static final int TOLD_FOR = 3;

    private HushRules() {}

    /** Whom it takes: a defender on its feet. Whoever has its arms round a called one goes on holding; golems have no ears. */
    static boolean takes(boolean defender, boolean holds, boolean down, boolean called, boolean asleep) {
        return defender && !holds && !down && !called && !asleep;
    }

    /** What is left of it, read from a saved world: never more than it can last. */
    static int left(int saved) {
        return Math.max(0, Math.min(LASTS, saved));
    }
}
