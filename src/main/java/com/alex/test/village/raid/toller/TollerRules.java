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

    /** Just as long as he is seen to reel: in act one that goes to its slower beat. */
    public static int reels(TollerAct act, boolean perfect) {
        return act == TollerAct.ONE ? (perfect ? TollerClip.CLANG_PERFECT : TollerClip.CLANG).lasts() : perfect ? STAGGER_PERFECT : STAGGER;
    }

    /** Act two: he has won after so long (ticks); no CLANG stops that clock. Act one may end a few steps from the bell in a small village: there he fights on before it. */
    public static final int SECOND_LASTS = 100 * 20;
    /** Blocks a beat then, and in about so many beats of walking he would be at the bell. */
    static final double SECOND_LEAST = 0.6, SECOND_MOST = 0.8;
    private static final int SECOND_WALKS = 30;

    private TollerRules() {}

    /** Blocks a beat in act two, with so many left to the bell. */
    public static double secondStep(double left) {
        return Math.max(SECOND_LEAST, Math.min(SECOND_MOST, left / SECOND_WALKS));
    }

    /** The bar of a raid of more than one act: how many plates are cracked and his health (0 to 1) in the one number a bar has. */
    public static float barOf(int notes, double health) {
        return (float) ((notes + 0.9 * Math.max(0, Math.min(1, health))) / (TollerMath.CLANGS + 1));
    }

    /** The bar of act three: tolls that rang and his health. */
    public static float barOfTolls(int tolls, double health) {
        return (float) ((tolls + 0.9 * Math.max(0, Math.min(1, health))) / (ThirdRules.TOLLS_TO_WIN + 1));
    }

    public static int tollsIn(float bar) {
        return Math.min(ThirdRules.TOLLS_TO_WIN, (int) (bar * (ThirdRules.TOLLS_TO_WIN + 1) + 0.02));
    }

    public static double thirdHealthIn(float bar) {
        return Math.max(0, Math.min(1, (bar * (ThirdRules.TOLLS_TO_WIN + 1) - tollsIn(bar)) / 0.9));
    }

    public static int notesIn(float bar) {
        return Math.min(TollerMath.CLANGS, (int) (bar * (TollerMath.CLANGS + 1) + 0.02));
    }

    public static double healthIn(float bar) {
        return Math.max(0, Math.min(1, (bar * (TollerMath.CLANGS + 1) - notesIn(bar)) / 0.9));
    }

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

    /** What is left of his health after such a blow: act one cannot take him under two thirds, act two not under one third. That is for act three. */
    static float left(float health, float most, float hurt, TollerAct act, double sinceClang) {
        if (act == TollerAct.THREE) return ThirdRules.left(health, hurt, sinceClang);
        float least = most * (act == TollerAct.TWO ? 1 : 2) / 3;
        return Math.min(health, Math.max(least, health - Math.max(0, hurt)));
    }

    /** What a blow on him (not the bell) takes from his health; used from step 2 on. {@code sinceClang}: ticks, below 0 when there was none; {@code reels}: {@link #reels}. */
    public static float hurt(float blow, double sinceClang, int reels, boolean byPlayer) {
        boolean reeling = sinceClang >= 0 && sinceClang < reels;
        return blow * (reeling ? 1 : OUTSIDE) * (byPlayer ? PLAYER : 1);
    }
}
