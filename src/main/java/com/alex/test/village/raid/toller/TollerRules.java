package com.alex.test.village.raid.toller;

/** How a raid of the Toller is won and lost, in numbers. No Minecraft in here, so it is tested. */
public final class TollerRules {

    /** He has won after so many beats of walking (ten rounds of eight, two minutes with the tolls between), whatever the village's size. */
    static final int WALKS_TO_WIN = 80;
    /** Blocks a beat he may walk: less looks like standing, more like running. */
    static final double STEP_LEAST = 0.5, STEP_MOST = 0.7;
    /** The longest way to the bell (blocks) he looks for when he rises: half of it takes him just that long. */
    public static final double WAY_MOST = 2 * WALKS_TO_WIN * STEP_MOST;
    /** So near the bell (blocks) his two minutes end in the smallest village, and so far from it in a wide one. */
    private static final double ENDS_NEAREST = 8, ENDS_FURTHEST = WALKS_TO_WIN * STEP_LEAST;
    /** So near the bell he has won in any case. */
    private static final double BELL = 3;
    /** Ticks after a CLANG in which a blow does all it can; and after a perfect one. */
    public static final int STAGGER = 60, STAGGER_PERFECT = 100;
    static final float OUTSIDE = 0.05F, PLAYER = 2;

    private TollerRules() {}

    /**
     * The shortest way to the bell he looks for when he rises, by how far from it the village's houses reach (blocks). His two
     * minutes must end among them: from further out his toll reaches nobody, and a small village would never be in danger.
     */
    public static double wayLeast(double spread) {
        return WALKS_TO_WIN * STEP_LEAST + Math.max(ENDS_NEAREST, Math.min(ENDS_FURTHEST, spread));
    }

    /** And the longest. */
    public static double wayMost(double spread) {
        double ends = wayLeast(spread) - WALKS_TO_WIN * STEP_LEAST;
        return Math.min(WAY_MOST, wayLeast(spread) + 12 + ends / 2);
    }

    /** Blocks he has to walk to win: half his way; from too near more than half, so that it still takes him two minutes. */
    public static double toWin(double way) {
        double half = Math.max(WALKS_TO_WIN * STEP_LEAST, Math.min(WALKS_TO_WIN * STEP_MOST, way / 2));
        return Math.max(1, Math.min(half, way - BELL));
    }

    /** Blocks a beat, for so many to walk. */
    public static double step(double toWin) {
        return Math.max(STEP_LEAST, Math.min(STEP_MOST, toWin / WALKS_TO_WIN));
    }

    /** His health for so many players near him: a fifth more for each beyond the first. Used from step 2 on. */
    public static double health(double alone, int players) {
        return alone * (1 + 0.2 * Math.max(0, players - 1));
    }

    /** What a blow on him (not the bell) takes from his health; used from step 2 on. {@code sinceClang}: ticks, below 0 when there was none. */
    public static float hurt(float blow, double sinceClang, boolean perfect, boolean byPlayer) {
        boolean reeling = sinceClang >= 0 && sinceClang < (perfect ? STAGGER_PERFECT : STAGGER);
        return blow * (reeling ? 1 : OUTSIDE) * (byPlayer ? PLAYER : 1);
    }
}
