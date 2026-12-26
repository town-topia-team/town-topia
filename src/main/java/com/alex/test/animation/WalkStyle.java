package com.alex.test.animation;

import java.util.Locale;

/**
 * How a villager walks: by its character (the one its diary and its talks have), so it walks that way for life; the watch
 * marches while it has that job, a child patters or skips until it is grown. The clips are made by tools/gaits out of
 * mixamo_walk and keep its beat, so whatever plays over the walk still fits: one round of it is two steps, and a clip has
 * {@link #rounds} of them.
 *
 * <p>No Minecraft types in here: it is unit tested (WalkStyleTest). The place in the list is what is synced: add at the end.
 */
public enum WalkStyle {
    /** Today's walk: nature lovers, everybody whose character is not known, and wherever the walk's own clip is missing. */
    PLAIN("mixamo_walk", 1, 4.3f, -38.6f, 8.8f, -32.6f),
    FOODIE("walk_foodie", 1, 3.3f, -43.6f, 7.8f, -37.6f),
    /** Only while it has something to worry about ({@link #now}). */
    WORRIER("walk_worrier", 1, -3.7f, -58.6f, 0.8f, -52.6f),
    GRUMBLER("walk_grumbler", 1, 1.3f, -28.6f, 5.8f, -22.6f), DREAMER("walk_dreamer", 1, 5.3f, -34.6f, 9.8f, -28.6f),
    JOKER("walk_joker", 4, 2.3f, -42.6f, 6.8f, -36.6f), GOSSIP("walk_gossip", 1, 0.3f, -51.6f, 4.8f, -45.6f),
    PROUD("walk_proud", 1, 7.3f, -31.6f, 11.8f, -25.6f),
    MARCH("walk_march", 1, 3.3f, -27.6f, 7.8f, -21.6f),
    PATTER("walk_patter", 1, -0.7f, -47.6f, 3.8f, -41.6f), SKIP("walk_skip", 1, -8f, -38f, -8f, -38f);

    /** Its own clips; mixamo_walk is in base_villager. */
    public static final String FILE = "animations/walks.animation.json";
    /** One round of every walk, in seconds. */
    public static final double ROUND = 1.0333;
    /** Of three children one skips. */
    private static final int SKIPS = 3;
    private static final WalkStyle[] ALL = values();
    /** A skip: down on one foot, a hop on it, and at once over onto the other. The hop is too small a way to be heard ({@link FootSteps}). */
    private static final float[] STEP_HOP = {0.23f, 0.3f, 0.73f, 0.8f};

    public final String clip;
    public final int rounds;
    /** The middle of the arms' swing, the file's degrees: left upper and lower arm, right ones ("run.sh means" prints them). */
    public final float[] arms;

    WalkStyle(String clip, int rounds, float... arms) {
        this.clip = clip;
        this.rounds = rounds;
        this.arms = arms;
    }

    /**
     * @param temper its diary character's name, "" for none ({@code DiaryTemper})
     * @param number its id's hash: the same for life
     */
    public static WalkStyle of(String temper, boolean watch, boolean child, int number) {
        if (child) return Math.floorMod(mix(number, 11), SKIPS) == 0 ? SKIP : PATTER;
        if (watch) return MARCH;
        for (WalkStyle style : ALL) if (style.byCharacter() && style.name().equals(temper)) return style;
        return PLAIN;
    }

    /** What it walks like just now: a worrier walks like anybody else until there is a reason to worry. */
    public WalkStyle now(boolean worried) {
        return this == WORRIER && !worried ? PLAIN : this;
    }

    /** A reason to worry: the alarm, a blow not long ago, or things going badly for it (once worried, until they go clearly better). */
    public static boolean worries(boolean already, float wellbeing, boolean alarm, boolean hurtLately) {
        return alarm || hurtLately || wellbeing < (already ? 52f : 45f);
    }

    private boolean byCharacter() {
        return this != PLAIN && ordinal() < MARCH.ordinal();
    }

    public static WalkStyle byNumber(int place) {
        return place > 0 && place < ALL.length ? ALL[place] : PLAIN;
    }

    /** Where in a round of the walk the clip is, 0 to 1, from where it is in all of it. */
    public double round(double phase) {
        double r = phase * rounds;
        return r - Math.floor(r);
    }

    /** Where in a round a foot comes down. */
    public float[] lands() {
        return this == SKIP ? STEP_HOP : FootSteps.lands(PLAIN.clip);
    }

    /** Two of one character do not walk alike: this one's steps are up to 5% slower (never quicker) ... */
    public static double stepsOf(int number) {
        return 1 - 0.05 * share(number, 23);
    }

    /** ... and its arms swing up to 12% less or more. */
    public static float swingOf(int number) {
        return (float) (0.88 + 0.24 * share(number, 37));
    }

    private static double share(int number, int salt) {
        return Math.floorMod(mix(number, salt), 1000) / 999.0;
    }

    private static int mix(int number, int salt) {
        long h = (number + salt * 0x9E3779B9L) * 0xBF58476D1CE4E5B9L;
        return (int) ((h ^ h >>> 31) >>> 7);
    }

    public String word() {
        return name().toLowerCase(Locale.ROOT);
    }
}
