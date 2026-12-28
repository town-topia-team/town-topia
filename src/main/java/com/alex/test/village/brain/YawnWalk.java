package com.alex.test.village.brain;

import java.util.UUID;

/**
 * A yawn or two on the walk to bed (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, round 7): when one is
 * due, and how each game shows it over the walk. Only the upper body yawns (the clip keys torso, head and arms); the
 * legs keep walking underneath, and the walk itself is never touched: the server side here only reads how far the
 * villager has walked and how much of its route is left.
 *
 * <p>Who may yawn at all (on its way to its own bed for its bedtime or its day rest, walking plainly) is asked by
 * {@code GoHomeActivity.tickYawn}. No Minecraft types in here: it is unit tested (YawnWalkTest).
 */
public final class YawnWalk {

    private YawnWalk() {}

    /** The clip (tools/bed, a walk kind: STAND to STAND for torso, head and both arms). */
    public static final String CLIP = "bed_yawn_walk";
    /** Its length. */
    public static final int TICKS = BedMoves.YAWN_WALK;
    /** It eases in over this many ticks before its own first picture, as the moves beside the bed do. */
    public static final int BLEND = 8;

    /** The first yawn comes after this many ticks of walking towards the bed: rolled per villager per day. */
    public static final int FIRST_MIN = 40, FIRST_MAX = 100;
    /** A second one this many walked ticks after the first began. */
    public static final int SECOND_MIN = 120, SECOND_MAX = 200;
    /** One villager in this many yawns twice on a day; a weary one always does. */
    public static final int SECOND_ONE_IN = 2;
    /**
     * No yawn begins with less than this many ticks of walk left: the clip, its blend and about half of the wait for
     * the right step ({@link #STEP_WAIT}). One that reaches the bed all the same is taken over by the getting-ready
     * move with that move's own blend.
     */
    public static final int WALK_LEFT = 80;
    /** A walking villager covers this many blocks a tick (VillagerModel.WALK_SPEED, measured: village/CLAUDE.md). */
    public static final double BLOCKS_A_TICK = 0.163;

    /**
     * Where in the walk's loop (mixamo_walk, 0 to 1) its own arms are nearest to the stand the yawn ends in: both
     * upper arms within 14 degrees, measured key by key against mixamo_idle's first picture (the other way round, at
     * 0.8, the right arm is 42 degrees off). The yawn is started so that it ends on this step, and let go there.
     */
    public static final double HAND_BACK_PHASE = 0.065;
    /** Let go from this far before that step to this far after it (a tick of walking is about 0.05 of the loop). */
    static final double NEAR_BEFORE = 0.035, NEAR_AFTER = 0.065;
    /** The longest a game waits for the right step, at the start and at the end: one round of the walk and a bit. */
    public static final int STEP_WAIT = 22;
    /** A yawn this game first hears of more than this many ticks after it began is not shown (it came into view late). */
    public static final int LATE = 10;
    /** Let go but not drawn (off screen): forgotten after this many ticks. */
    static final int DROP_TICKS = 3;

    private static final long SALT_FIRST = 0x5EED_BED0_0700L;
    private static final long SALT_TWICE = 0x5EED_BED0_0701L;
    private static final long SALT_GAP = 0x5EED_BED0_0702L;

    // -------------------------------------------------------------------------
    // Server: when
    // -------------------------------------------------------------------------

    /**
     * One villager's yawns for one walk to bed.
     *
     * @param first walked ticks before the first
     * @param gap   walked ticks from the first one's start to the second; 0: only one today
     */
    public record Plan(int first, int gap) {
        public boolean twice() {
            return gap > 0;
        }
    }

    /**
     * Today's plan for {@code villager}: the same all day, another the next day, so no two villagers and no two
     * evenings are alike.
     *
     * @param day   the village day ({@link EveningSchedule#dayIndex})
     * @param weary hurt or hungry ({@link BedMoves#weary}): yawns twice whatever the roll says
     */
    public static Plan plan(UUID villager, long day, boolean weary) {
        int first = FIRST_MIN + EveningSchedule.sharedRoll(villager, day, SALT_FIRST, FIRST_MAX - FIRST_MIN + 1);
        boolean twice = weary || EveningSchedule.sharedRoll(villager, day, SALT_TWICE, SECOND_ONE_IN) == 0;
        int gap = twice ? SECOND_MIN + EveningSchedule.sharedRoll(villager, day, SALT_GAP, SECOND_MAX - SECOND_MIN + 1) : 0;
        return new Plan(first, gap);
    }

    /**
     * Whether the next yawn's moment has come.
     *
     * @param begun   yawns begun on this walk so far
     * @param walked  ticks walked towards the bed so far
     * @param firstAt {@code walked} when the first one began (asked only once one has)
     */
    public static boolean due(Plan plan, int begun, int walked, int firstAt) {
        if (begun <= 0) return walked >= plan.first();
        if (begun == 1) return plan.twice() && walked - firstAt >= plan.gap();
        return false;
    }

    /** Whether enough walk is left for a whole yawn. {@code blocksLeft} NaN: not known, and then it may. */
    public static boolean roomLeft(double blocksLeft) {
        return Double.isNaN(blocksLeft) || blocksLeft >= WALK_LEFT * BLOCKS_A_TICK;
    }

    /**
     * The one number the clients are sent for a yawn: the game time it begins, never 0 (which says "none"). Sent
     * once; every game counts the yawn's ticks by itself ({@link Shown}).
     */
    public static int stamp(long gameTime) {
        int stamp = (int) gameTime;
        return stamp == 0 ? 1 : stamp;
    }

    /** How long after a yawn began the server still counts it as under way: the longest any game shows it. */
    public static int serverTicks() {
        return STEP_WAIT + BLEND + TICKS;
    }

    // -------------------------------------------------------------------------
    // Client: how it is shown
    // -------------------------------------------------------------------------

    /** Whether a number first seen now is a yawn that has only just begun (not one long over, or half done). */
    public static boolean fresh(int stamp, long gameTimeNow) {
        if (stamp == 0) return false;
        int late = (int) gameTimeNow - stamp;
        return late >= -LATE && late <= LATE;
    }

    /** The part after the point, 0 up to 1, for a loop's phase that may have gone round or below nought. */
    static double frac(double phase) {
        double f = phase - Math.floor(phase);
        return f >= 1.0 ? 0.0 : f;
    }

    /**
     * Whether a loop's phase (0 to 1, going up, coming round) passed {@code mark} on its way from {@code before} to
     * {@code now}. Standing still, or a leap of more than half the loop (another clip came in between): no.
     */
    static boolean crossed(double before, double now, double mark) {
        if (Double.isNaN(before) || Double.isNaN(now)) return false;
        double moved = frac(now - before);
        if (moved <= 0 || moved > 0.5) return false;
        double toMark = frac(mark - before);
        return toMark > 0 && toMark <= moved;
    }

    /**
     * The phase of the walk on which a yawn must begin (its blend first) for its last picture to fall on
     * {@link #HAND_BACK_PHASE}, the walk going on by {@code perTick} of its loop a tick.
     */
    static double startPhase(double perTick) {
        return frac(HAND_BACK_PHASE - (BLEND + TICKS) * perTick);
    }

    /** Whether the walk is on the step the yawn may be let go on. */
    public static boolean nearHandBack(double phase) {
        return !Double.isNaN(phase) && frac(phase - (HAND_BACK_PHASE - NEAR_BEFORE)) <= NEAR_BEFORE + NEAR_AFTER;
    }

    /**
     * Client: one villager's yawn as this game shows it, counted by this game's own ticks from the one number the
     * server sent. It waits for the step of the walk on which the yawn will end with the arms where the walk has
     * them ({@link #startPhase}), plays blend and clip, and lets go on that step ({@link #takeDrop}) with no easing
     * out: eased out the usual way (animation/OverlayBlend) the legs stand still for most of a second while the body
     * walks on. Not walking the plain walk (it stands, it has arrived, a sad walk): it begins at once and ends the
     * usual way, eased out over the stand.
     */
    public static final class Shown {

        private enum Step { NONE, WAITING, PLAYING, ENDING, DROP }

        private Step step = Step.NONE;
        private int seen;
        private int ticks;
        private double phase = Double.NaN;
        private boolean anew;

        /** Nothing on and nothing new: asked first, every tick for every villager, before anything else is read. */
        public boolean idle(int stamp) {
            return step == Step.NONE && stamp == seen;
        }

        /**
         * One client tick.
         *
         * @param stamp     the synced number ({@link YawnWalk#stamp}; 0: none, or cut short)
         * @param gameTime  this game's clock
         * @param walkPhase where the plain walk is in its loop, 0 to 1; NaN while something else moves the legs
         * @param canShow   false where no yawn can be drawn (no clip in this game, lying, seated, in water, another
         *                  move has the body): it ends there and does not come back
         */
        public void tick(int stamp, long gameTime, double walkPhase, boolean canShow) {
            double before = phase;
            phase = walkPhase;
            if (stamp != seen) {
                seen = stamp;
                ticks = 0;
                step = canShow && fresh(stamp, gameTime) ? Step.WAITING : Step.NONE;
                return;
            }
            if (step == Step.NONE) return;
            if (!canShow) {
                step = Step.NONE;
                return;
            }
            ticks++;
            switch (step) {
                case WAITING -> {
                    if (ticks >= STEP_WAIT || Double.isNaN(walkPhase)
                            || crossed(before, walkPhase, startPhase(frac(walkPhase - before)))) {
                        step = Step.PLAYING;
                        ticks = 0;
                        anew = true;
                    }
                }
                case PLAYING -> {
                    if (ticks < BLEND + TICKS) return;
                    step = Step.ENDING;
                    ticks = 0;
                    end(walkPhase);
                }
                case ENDING -> end(walkPhase);
                case DROP -> {
                    if (ticks >= DROP_TICKS) step = Step.NONE;
                }
                default -> { }
            }
        }

        /** The clip is over and held on its last picture: let go on the right step, or at once where nothing walks. */
        private void end(double walkPhase) {
            if (Double.isNaN(walkPhase)) {
                step = Step.NONE;
            } else if (ticks >= STEP_WAIT || nearHandBack(walkPhase)) {
                step = Step.DROP;
                ticks = 0;
            }
        }

        /** Whether the yawn's clip is on the gesture track now (its blend, the clip, held on its last picture). */
        public boolean plays() {
            return step == Step.PLAYING || step == Step.ENDING || step == Step.DROP;
        }

        /** Once per yawn, on the first frame it is drawn: the track must start the clip from its first picture. */
        public boolean takeAnew() {
            boolean was = anew;
            anew = false;
            return was;
        }

        /** Once per yawn, when it is to be let go with no easing out: asked by the track on the frame it draws. */
        public boolean takeDrop() {
            if (step != Step.DROP) return false;
            step = Step.NONE;
            return true;
        }
    }
}
