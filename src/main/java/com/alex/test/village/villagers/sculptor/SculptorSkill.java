package com.alex.test.village.villagers.sculptor;

/**
 * How a Golem Sculptor learns. What each level gives is in {@link com.alex.test.village.golem.SculptorBalance}.
 * Minecraft-free (JUnit runs without the game).
 */
public final class SculptorSkill {

    private SculptorSkill() {}

    public static final int MAX_LEVEL = 100;
    /** In-game days to level 100 learning at 1x, with a full day's work every day. */
    public static final int DAYS_TO_MAX = 80;
    /** Points a day that pay in full: one whole golem. */
    public static final int FULL_DAY_POINTS = 12;
    /** What each point past the day's full ones still pays: a fifth. */
    public static final float OVER_FULL_DAY_SHARE = 0.2f;
    /** Raw experience per point at 1x. */
    public static final float EXPERIENCE_PER_POINT = experienceForLevel(MAX_LEVEL) / (DAYS_TO_MAX * (float) FULL_DAY_POINTS);

    /** One golem from the first block to the face, however long it takes. Pay it in parts as the work goes on. */
    public static final float POINTS_GOLEM = 12f;
    /** One iron ingot hammered into a hurt golem: a day of only mending is a full day. */
    public static final float POINTS_MEND_INGOT = 0.3f;
    /** Putting a crumbled golem together again. */
    public static final float POINTS_REBUILD = 4f;
    /** One turn of cutting practice stone, with no golem to make or mend. */
    public static final float POINTS_PRACTICE = 0.5f;

    /** The rancher's, the Delver's and the Cartographer's curve: about 1,281 experience to level 100. */
    public static float experienceForLevel(int level) {
        int steps = Math.max(1, Math.min(MAX_LEVEL, level)) - 1;
        return 7f * steps + 0.06f * steps * steps;
    }
}
