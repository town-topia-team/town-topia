package com.alex.test.village.villagers.cleric;

import com.alex.test.village.VillagerModel;

/**
 * Shared cleric balance (reworked 12-26: bottles and bandages in place of the orb).
 * One skill level, 1 to 100, makes a bottle and a bandage heal more, adds
 * bottles to the belt, and opens four unlocks:
 *
 * <pre>
 *   level   bottle      on the belt   unlocks
 *   1       3 hearts    6             healing bottles, thrown up to 14 blocks, for everyone within 3 blocks
 *   25                                Cleanse: his healing cures poison and the like, and puts out fire
 *   50                                Big Splash: a bottle reaches everyone within 5 blocks
 *   75                                Renewal: Regeneration after each heal, some three hearts more in 8 s,
 *                                     and his battle blessing keeps off twice as much
 *   100     5 hearts    12            Guardian Angel: once a day, saves a villager near it from death
 * </pre>
 *
 * <p>Experience is paid in care points rather than per heal, because a
 * cleric in a safe village has few patients: one point per heart healed, and
 * points for the rest of its day too (bringing food, cheering someone up, the
 * morning prayer, brewing). A day's first
 * {@link #FULL_DAY_POINTS} points pay in full and the rest a fifth, so a full
 * day, not a war, sets the pace: 80 days to level 100 learning at 1x.
 */
public final class ClericBalance {

    public static final int MAX_LEVEL = 100;

    /** First levels of the four unlocks. */
    public static final int CLEANSE_LEVEL = 25;
    public static final int SPLASH_LEVEL = 50;
    public static final int RENEWAL_LEVEL = 75;
    public static final int GUARDIAN_LEVEL = 100;

    /** How far the cleric throws a healing bottle, in blocks. */
    public static final double THROW_RANGE = 14.0;

    /** Everyone this close to where a bottle breaks gets the whole heal; from {@link #SPLASH_LEVEL} on, the wide one. */
    public static final double SPLASH_RADIUS = 3.0;
    public static final double WIDE_SPLASH_RADIUS = 5.0;

    /** Bottles on the belt at level 1 and at 100. */
    public static final int NOVICE_BOTTLES = 6;
    public static final int MASTER_BOTTLES = 12;
    /** One brew: three bottles, in 40 seconds at a stand and twice that by hand. */
    public static final int BREW_BATCH = 3;
    public static final int BREW_TICKS = 20 * 40;
    public static final int BREW_TICKS_BY_HAND = 20 * 80;
    /** Nether wart and melon for this many brews is fetched in one go. */
    public static final int GOODS_BATCHES = 2;
    /** What a healing potion gives more than a herb bottle: two hearts. */
    public static final float POTION_EXTRA = 4f;

    /** Somebody missing this much or less in quiet times is only seen to within so many blocks; nobody sad farther off is visited. */
    public static final float SCRATCH = 4f;
    public static final double SCRATCH_RADIUS = 16.0;
    public static final double CHEER_RADIUS = 48.0;

    /** Under this share of its own health the cleric drinks a bottle... */
    public static final float DRINK_SHARE = 0.6f;
    /** ...and under this one it goes indoors, and comes back out at {@link #DRINK_SHARE}. */
    public static final float HIDE_SHARE = 0.35f;

    /** Renewal: Regeneration II for this long after a heal, about three hearts more. (Regeneration I for 5 s gave one: nobody noticed level 75.) */
    public static final int RENEWAL_TICKS = 160;
    public static final int RENEWAL_POWER = 1;

    /** Guardian Angel: a villager about to die this close to the cleric is saved. */
    public static final double GUARDIAN_RADIUS = 16.0;
    public static final int GUARDIAN_SAVES_PER_DAY = 1;
    /** Health a saved villager is left on, and its Regeneration II afterwards. */
    public static final float GUARDIAN_HEALTH = 6f;
    public static final int GUARDIAN_REGEN_TICKS = 200;

    /**
     * Walking speed while hurrying to a badly hurt patient: about 1.3 times a walk
     * (VillagerModel.WALK_SPEED, 0.55), a little quicker than fleeing (0.7).
     * Written out rather than read from there so the skill tracks stay free of
     * game classes for their tests.
     */
    public static final float RUN_SPEED = 0.725f;
    /** Away from a monster that is after it: 6.9 blocks a second, where a vindicator makes 5.4. */
    public static final float ESCAPE_SPEED = 0.8f;

    /** Food handed over on one visit, and what the cleric keeps for itself. */
    public static final int FOOD_GIVEN = 4;
    public static final int FOOD_KEPT = 4;

    /** In-game days to level 100 learning at 1x, with a full day of care every day. */
    public static final int TARGET_DAYS_TO_MAX = 80;

    /** Care points a day that pay in full, about what a calm day brings; every point after that pays a fifth. */
    public static final int FULL_DAY_POINTS = 15;
    public static final float OVER_FULL_DAY_SHARE = 0.2f;

    /** Care points per job. */
    public static final float POINTS_PER_HEART = 1f;
    public static final float POINTS_FOOD_DELIVERED = 3f;
    public static final float POINTS_CHEERED_UP = 3f;
    public static final float POINTS_MORNING_PRAYER = 5f;
    public static final float POINTS_BREW = 1f;

    /** Cumulative experience for level 100: the scale saved cleric experience is measured on. */
    public static final float EXPERIENCE_FOR_MAX_LEVEL = 4000f;

    /** Raw experience per care point at 1x: 3.33, for 80 days at 15 points a day. */
    public static final float EXPERIENCE_PER_POINT = EXPERIENCE_FOR_MAX_LEVEL
            / (TARGET_DAYS_TO_MAX * (float) FULL_DAY_POINTS);

    /** Share of the total that is linear in the level; the rest is quadratic. */
    private static final double XP_LINEAR_SHARE = 1.0 / 3.0;

    private ClericBalance() {}

    private static double progress(int level) {
        return (Math.clamp(level, 1, MAX_LEVEL) - 1) / (double) (MAX_LEVEL - 1);
    }

    /** Cumulative experience needed for {@code level}. */
    public static float experienceForLevel(int level) {
        double p = progress(level);
        return (float) (EXPERIENCE_FOR_MAX_LEVEL
                * (XP_LINEAR_SHARE * p + (1.0 - XP_LINEAR_SHARE) * p * p));
    }

    /** Health one bottle gives everyone it reaches: 6 (three hearts) at level 1, 10 at 100, in half hearts. */
    public static float healAmount(int level) {
        return Math.round((6.0 + 4.0 * progress(level)) * 2.0) / 2f;
    }

    /** He throws once this much health is missing: at a high level he has bottles enough not to wait until a whole one fits. */
    public static float worthThrowingAt(int level) {
        return Math.min(healAmount(level), healAmount(1));
    }

    /** How far from where it breaks a bottle still heals. */
    public static double splashRadius(int level) {
        return level >= SPLASH_LEVEL ? WIDE_SPLASH_RADIUS : SPLASH_RADIUS;
    }

    /** Bottles on the belt: 6 at level 1, 12 at 100. */
    public static int bottles(int level) {
        return NOVICE_BOTTLES + (int) Math.round((MASTER_BOTTLES - NOVICE_BOTTLES) * progress(level));
    }

    /** How many of them are healing potions while there is nether wart and melon for them: half. */
    public static int potionsWanted(int level) {
        return (bottles(level) + 1) / 2;
    }

    /** Share of the patient's full health one round of bandaging (2.5 s) gives: a quarter at level 1, 35% at 100. */
    public static float tendShare(int level) {
        return (float) (0.25 + 0.10 * progress(level));
    }

    /** Happiness one chat cheering up a sad villager gives: 6 at level 1, 12 at 100. */
    public static float cheerUpAmount(int level) {
        return (float) (6.0 + 6.0 * progress(level));
    }

    /** Battle blessing: guards and archers this close to the cleric are blessed. */
    public static final double BLESSING_RADIUS = 16.0;
    /** With no bell and no raid, this many monsters in one fight call for it too. */
    public static final int BLESSING_FOES = 3;
    /** One cleric blesses at most once in this long: a bell rung again and again does not keep it up. */
    public static final int BLESSING_COOLDOWN_TICKS = 20 * 60 * 5;
    public static final float POINTS_BATTLE_BLESSING = 3f;
    /** For getting somebody up who was knocked down. */
    public static final float POINTS_RESCUE = 5f;

    /** How long the battle blessing's Resistance and Regeneration last: 15 s at level 1, 40 s at 100. */
    public static int blessingTicks(int level) {
        return (int) Math.round(20.0 * (15.0 + 25.0 * progress(level)));
    }

    /** The blessing's Resistance as an effect strength: a fifth less harm, two fifths from {@link #RENEWAL_LEVEL} on. */
    public static int blessingPower(int level) {
        return renews(level) ? 1 : 0;
    }

    /**
     * Strength for the guards in a raid: as strong as a player's, but only for the first clash. Villages with half their
     * guards lost 26 raids in 100 without the rescue and these potions, 15 with both at 15 seconds; at 30 seconds or three
     * minutes they won some more again (12-27). Used only while {@code FightPotions.on}.
     */
    public static final int STRENGTH_TICKS = 20 * 15;
    /** Weakness on a monster: 4 less a blow, for a minute and a half as Minecraft's own potion. */
    public static final int WEAKNESS_TICKS = 20 * 90;
    /** Bottles of weakness one cleric throws in one fight. */
    public static final int WEAKNESS_PER_FIGHT = 2;
    public static final float POINTS_WEAKNESS = 2f;
    public static final float POINTS_STRENGTH = 1f;

    public static boolean cleanses(int level) { return level >= CLEANSE_LEVEL; }

    public static boolean renews(int level) { return level >= RENEWAL_LEVEL; }

    public static boolean guardianAngel(int level) { return level >= GUARDIAN_LEVEL; }
}
