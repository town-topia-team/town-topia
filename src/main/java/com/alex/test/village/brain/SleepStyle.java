package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * How one villager lies in bed for one night: which poses, in which order,
 * when it turns over, and whether it snores.
 *
 * <p>Everything is rolled from the villager's UUID plus the day number, each
 * roll with its own hash salt ({@link EveningSchedule#sharedRoll}): the same
 * all night and across reloads, different the next night, and no two rolls
 * moving together. Nothing is saved. The pose is read from the time of day
 * ({@link #poseAt}), so a late bedtime, a reload or a changed clock all get
 * the pose the night's timetable says for that moment.
 *
 * <p>The day number to ask with is the one of the evening the night began on;
 * after midnight that is yesterday's. {@link #nightDay} works it out.
 *
 * <p>Two rules come from the bed and the body. Under a block right above the
 * bed only two poses are used ({@link #isFlat}): such a night is asked for
 * with {@code flatOnly}. And lying on the right side and lying on the belly
 * are 270 degrees of body roll apart, a showy barrel roll when the game
 * blends from one to the other, so those two never follow each other in any
 * night ({@link #ring}).
 *
 * <p>Kept free of Minecraft types so the rules can be unit tested.
 */
public final class SleepStyle {

    /** Ways to lie in a bed. */
    public enum Pose { BACK, SIDE_L, SIDE_R, CURLED, SPRAWL, BELLY }

    /** How the villager felt when it lay down: decides how often it turns over. */
    public enum Mood { CONTENT, ORDINARY, RESTLESS }

    /** Hunger under this (0 to 100, 100 = full) makes a restless night. */
    public static final float HUNGRY_BELOW = 30f;
    /** Wellbeing under this (0 to 100) makes a restless night. */
    public static final float UNHAPPY_BELOW = 35f;
    /** Wellbeing from this up makes a content night. */
    public static final float CONTENT_FROM = 70f;

    /**
     * Turns happen inside this stretch of the night (times of day, both ends
     * included). It starts once nearly everybody is in bed, so the pose a
     * villager lies down in is the night's first one and no turn goes unseen.
     */
    public static final int TURN_WINDOW_START = 16_000;
    public static final int TURN_WINDOW_END = 22_600;
    /** Two turns of one night are at least this far apart. */
    public static final int MIN_TURN_GAP = 400;
    /**
     * A villager still in bed before this time of day is finishing last
     * night: after a player sleeps through it the village is held asleep
     * into the new morning, past time of day 0.
     */
    public static final int MORNING_END = 12_000;
    /**
     * Added to the day time for a villager who sleeps by day (the night watch,
     * in bed from dawn to dusk): the world's dawn, 23,200, becomes 12,000 on
     * its sleep clock, so its turns fall between 3,200 and 9,800.
     */
    public static final int DAY_REST_SHIFT = (int) EveningSchedule.DAY_TICKS - EveningSchedule.WAKE_TIME + MORNING_END;

    public static final int CONTENT_TURNS = 1;
    public static final int ORDINARY_TURNS_MIN = 1;
    public static final int ORDINARY_TURNS_MAX = 2;
    public static final int RESTLESS_TURNS_MIN = 4;
    public static final int RESTLESS_TURNS_MAX = 6;

    /** One villager in this many snores. */
    public static final int SNORER_ONE_IN = 4;
    public static final int SNORE_GAP_MIN = 160;
    public static final int SNORE_GAP_MAX = 240;

    /**
     * The poses a night is drawn from. Six nights pass before a falling-asleep
     * pose may come back: every pose once.
     */
    private static final Pose[] POSES = Pose.values();
    /**
     * The two poses for a bed with a block right above it, taken in turns ({@link #flatPoses}). Not the belly,
     * though it lies as flat: waking from it is half a turn of the body, through that block and the mattress.
     */
    private static final Pose[] FLAT = {Pose.BACK, Pose.SPRAWL};

    /**
     * The pairs of poses a sleeper does not turn between directly ({@link #far}), either way round: the game blends
     * every bone in a straight line, and between these two a hand or a leg swings out of the bed or into the
     * mattress (measured on the clips, tools/bed). One line per pair; to change the rule, change only this table.
     */
    private static final Pose[][] FAR = {
            {Pose.BACK, Pose.BELLY},
            {Pose.SPRAWL, Pose.BELLY},
            {Pose.SIDE_R, Pose.BELLY},
            {Pose.CURLED, Pose.BELLY},
            {Pose.SIDE_R, Pose.CURLED},
    };
    /** A turn between two far poses goes over this one. It is far from no pose. */
    public static final Pose VIA = Pose.SIDE_L;
    /** How long {@link #VIA} shows in between: the 20-tick blend onto the side, then about half a second there. */
    public static final int VIA_TICKS = 30;
    /** The same before waking: the 20-tick blend onto the side, then the wake move at once. */
    public static final int VIA_WAKE_TICKS = 20;
    /** The clock went further than time passed by more than this many ticks: it was set, or a night was skipped. */
    public static final int CLOCK_JUMP = 100;
    /** {@link #nextTurn}: no turn is left in this night. */
    public static final long NO_TURN = Long.MAX_VALUE;

    // Salts that take "+ step" leave room for it: nothing else within 0x100 of them.
    private static final long SALT_TURNS      = 0x5EED_51EE_0100L;
    private static final long SALT_TURN_AT    = 0x5EED_51EE_0200L;
    private static final long SALT_BAG        = 0x5EED_51EE_0300L;
    private static final long SALT_BAG_SEAM   = 0x5EED_51EE_0400L;
    private static final long SALT_REST       = 0x5EED_51EE_0500L;
    private static final long SALT_SNORER     = 0x5EED_51EE_0600L;
    private static final long SALT_SNORE_GAP  = 0x5EED_51EE_0700L;
    private static final long SALT_MORE       = 0x5EED_51EE_1000L;
    /** Which of the two flat poses a villager falls asleep in on even nights: rolled once, for good. */
    private static final long SALT_FLAT       = 0x5EED_51EE_0800L;
    /** Inside one ring's salt, clear of the shuffle's steps: where the right side and the belly go (two rolls). */
    private static final long STEP_APART      = 0x10L;

    private SleepStyle() {}

    /**
     * One night: the poses in order, and the time of day (0 to 23,999) each
     * later pose starts at. {@code poses.size() == turnAt.length + 1}.
     */
    public record Night(List<Pose> poses, int[] turnAt) {

        public Night {
            poses = List.copyOf(poses);
            turnAt = turnAt.clone();
            if (poses.size() != turnAt.length + 1) {
                throw new IllegalArgumentException(poses.size() + " poses need " + (poses.size() - 1)
                        + " turns, not " + turnAt.length);
            }
        }

        /** A copy: the night itself cannot be changed. */
        @Override
        public int[] turnAt() { return turnAt.clone(); }

        /** How often the villager turns over this night. */
        public int turns() { return turnAt.length; }

        @Override
        public boolean equals(Object other) {
            return other instanceof Night n && poses.equals(n.poses) && Arrays.equals(turnAt, n.turnAt);
        }

        @Override
        public int hashCode() { return 31 * poses.hashCode() + Arrays.hashCode(turnAt); }

        @Override
        public String toString() { return "Night[poses=" + poses + ", turnAt=" + Arrays.toString(turnAt) + "]"; }
    }

    /**
     * How a villager with these needs sleeps. Hunger and wellbeing are 0 to
     * 100, hunger 100 = full. Meant to be read once, when it lies down.
     */
    public static Mood mood(float hunger, float wellbeing) {
        if (hunger < HUNGRY_BELOW || wellbeing < UNHAPPY_BELOW) return Mood.RESTLESS;
        if (wellbeing >= CONTENT_FROM) return Mood.CONTENT;
        return Mood.ORDINARY;
    }

    /**
     * This villager's night {@code day}. The mood only decides how often it
     * turns and when; which poses come in which order is the same for every
     * mood, so a mood read again in the middle of a night never swaps the
     * order under a sleeper.
     */
    public static Night night(UUID villager, long day, Mood mood) {
        return night(villager, day, mood, false);
    }

    /**
     * As {@link #night(UUID, long, Mood)}; with {@code flatOnly} for a bed with
     * a block right above it, where only the {@link #isFlat flat} poses fit.
     * Such a night turns as often and at the same times as the normal one
     * would, but only between the back and the sprawl: it falls asleep in one
     * of them one night and in the other the next.
     */
    public static Night night(UUID villager, long day, Mood mood, boolean flatOnly) {
        int turns = turns(villager, day, mood);
        return new Night(flatOnly ? flatPoses(villager, day, turns + 1) : poses(villager, day, turns + 1),
                turnTimes(villager, day, turns));
    }

    /** Whether a pose is used under a block right above the bed: the back and the sprawl are. */
    public static boolean isFlat(Pose pose) {
        for (Pose p : FLAT) if (p == pose) return true;
        return false;
    }

    /**
     * The pose at a time of day. Before the first turn (an early sleeper at
     * 13,000) it is the first pose, after the last turn the last one, and so
     * it stays through the morning: a villager still in bed at 23,500 or at
     * 200 the next day does not jump back to its first pose.
     */
    public static Pose poseAt(Night night, long dayTime) {
        int t = (int) EveningSchedule.timeOfDay(dayTime);
        int[] at = night.turnAt;
        if (t < MORNING_END) return night.poses.get(at.length);
        int turned = 0;
        while (turned < at.length && t >= at[turned]) turned++;
        return night.poses.get(turned);
    }

    /** As {@link #poseAt(Night, long)}; with {@code dayRest} for a villager who sleeps from dawn to dusk. */
    public static Pose poseAt(Night night, long dayTime, boolean dayRest) {
        return poseAt(night, dayRest ? dayTime + DAY_REST_SHIFT : dayTime);
    }

    /** Whether a turn from one of these poses to the other goes over {@link #VIA}; the same both ways round. */
    public static boolean far(Pose a, Pose b) {
        for (Pose[] pair : FAR) {
            if (pair[0] == a && pair[1] == b || pair[0] == b && pair[1] == a) return true;
        }
        return false;
    }

    /** What shows {@code since} ticks after a turn from {@code from} to {@code to} began. */
    private static Pose turning(Pose from, Pose to, long since) {
        return since < VIA_TICKS && far(from, to) ? VIA : to;
    }

    /**
     * What the villager shows at a time of day: {@link #poseAt(Night, long, boolean)}, but for the first
     * {@link #VIA_TICKS} after a turn between two {@link #far} poses it lies on its left side on the way. Like
     * {@code poseAt} it hangs on nothing but the night and the time, so a reload in between changes nothing.
     *
     * @param flatOnly a bed with a block right above it: the side does not fit there, so never a way round
     */
    public static Pose shownAt(Night night, long dayTime, boolean dayRest, boolean flatOnly) {
        Pose now = poseAt(night, dayTime, dayRest);
        if (flatOnly) return now;
        int t = (int) EveningSchedule.timeOfDay(dayRest ? dayTime + DAY_REST_SHIFT : dayTime);
        int[] at = night.turnAt;
        for (int i = 0; i < at.length; i++) {
            // Turns are MIN_TURN_GAP apart: at most one of them is under way.
            if (t >= at[i] && t - at[i] < VIA_TICKS) return turning(night.poses.get(i), now, t - at[i]);
        }
        return now;
    }

    /**
     * The first turn of the night strictly after {@code dayTime}, as a day time to hold the world's against (so it
     * needs no care at 24,000), or {@link #NO_TURN}: after the last one, and in the morning.
     */
    public static long nextTurn(Night night, long dayTime, boolean dayRest) {
        int t = (int) EveningSchedule.timeOfDay(dayRest ? dayTime + DAY_REST_SHIFT : dayTime);
        if (t < MORNING_END) return NO_TURN;
        for (int at : night.turnAt) {
            if (at > t) return dayTime + (at - t);
        }
        return NO_TURN;
    }

    /**
     * Whether the clock jumped between two looks, forward or back. The ticks that really passed are allowed for:
     * two looks may lie far apart (it sat startled in its bed meanwhile), and a stopped clock is no jump.
     */
    public static boolean clockJumped(long dayTimeMoved, long ticksPassed) {
        return Math.abs(dayTimeMoved) > ticksPassed + CLOCK_JUMP;
    }

    /** How long a sleeper that shows {@code shown} (null: not known) lies on {@link #VIA} before its wake move, which starts on the back. */
    public static int ticksOverSideBeforeWaking(Pose shown) {
        return shown != null && far(Pose.BACK, shown) ? VIA_WAKE_TICKS : 0;
    }

    /**
     * One sleeper as it is looked at every few ticks: {@link #shownAt}, and the two things the night's timetable
     * cannot know. It may come out of a move that ended flat on its back ({@link #cameFromBack}), or out of a pose
     * it was kept in: the way from there goes over the side too if it is far. And when the clock jumps it keeps the
     * pose it shows until the next turn comes in the ordinary way; without that a skipped night turned half the
     * village over in one tick.
     */
    public static final class Lying {
        /** What the last look answered; null: nothing is shown yet. */
        private Pose shown;
        private long lookDayTime, lookGameTime;
        /** The pose kept since the clock jumped, and the day time of the turn that ends that; null: none. */
        private Pose kept;
        private long keptUntil;
        /** The pose it is on its way from, unknown to the timetable, and since when (game time); null: none. */
        private Pose from;
        private long fromAt;

        /** What it shows now. The first look after {@link #clear} is never a jump. */
        public Pose look(Night night, long dayTime, long gameTime, boolean dayRest, boolean flatOnly) {
            if (shown != null && clockJumped(dayTime - lookDayTime, gameTime - lookGameTime)) {
                kept = shown;
                keptUntil = nextTurn(night, dayTime, dayRest);
            }
            lookDayTime = dayTime;
            lookGameTime = gameTime;
            if (kept != null && dayTime >= keptUntil) {
                kept = null;
                from = shown;
                fromAt = gameTime;
            }
            Pose pose = kept != null ? kept : shownAt(night, dayTime, dayRest, flatOnly);
            if (from != null && gameTime - fromAt >= VIA_TICKS) from = null;
            if (from != null && !flatOnly) pose = turning(from, pose, gameTime - fromAt);
            shown = pose;
            return pose;
        }

        /** It lies flat on its back this tick, at the end of a move: ask {@link #look} next. */
        public void cameFromBack(long gameTime) {
            from = Pose.BACK;
            fromAt = gameTime;
        }

        /** What it showed at the last look; null: nothing yet. */
        public Pose shown() { return shown; }

        /** Out of the bed, or newly in it: nothing is shown, nothing kept. */
        public void clear() {
            shown = null;
            kept = null;
            from = null;
        }
    }

    /**
     * The day number to ask {@link #night} with for a villager in bed now.
     * {@code today} is the day number at {@code dayTime} ({@link EveningSchedule#dayIndex}).
     * Day numbers change at time of day 0, in the middle of the sleep, so
     * before {@link #MORNING_END} the night is still yesterday's.
     */
    public static long nightDay(long today, long dayTime) {
        return EveningSchedule.timeOfDay(dayTime) < MORNING_END ? today - 1 : today;
    }

    /**
     * As {@link #nightDay(long, long)}; with {@code dayRest} for a villager who
     * sleeps from dawn to dusk: a rest that begins at dawn (23,200 or later)
     * counts as the coming day's, so one rest is one night and the next rest
     * is the next one.
     */
    public static long nightDay(long today, long dayTime, boolean dayRest) {
        if (!dayRest) return nightDay(today, dayTime);
        return EveningSchedule.timeOfDay(dayTime) >= EveningSchedule.WAKE_TIME ? today + 1 : today;
    }

    /** One villager in four snores: always the same ones. */
    public static boolean snores(UUID villager) {
        return EveningSchedule.sharedRoll(villager, 0L, SALT_SNORER, SNORER_ONE_IN) == 0;
    }

    /** Ticks until this snorer's next snore, for the n-th snore of the night: 8 to 12 seconds. */
    public static int snoreGap(UUID villager, long n) {
        return EveningSchedule.timeInWindow(villager, n, SALT_SNORE_GAP, SNORE_GAP_MIN, SNORE_GAP_MAX);
    }

    // -------------------------------------------------------------------------

    private static int turns(UUID villager, long day, Mood mood) {
        return switch (mood) {
            case CONTENT -> CONTENT_TURNS;
            case ORDINARY -> EveningSchedule.timeInWindow(villager, day, SALT_TURNS, ORDINARY_TURNS_MIN, ORDINARY_TURNS_MAX);
            case RESTLESS -> EveningSchedule.timeInWindow(villager, day, SALT_TURNS + 1, RESTLESS_TURNS_MIN, RESTLESS_TURNS_MAX);
        };
    }

    /**
     * The window is cut into one equal share per turn and each turn is rolled
     * inside its own share, kept {@link #MIN_TURN_GAP} clear of the next one:
     * spread over the whole night, rising, never two close together.
     */
    private static int[] turnTimes(UUID villager, long day, int turns) {
        int[] at = new int[turns];
        int window = TURN_WINDOW_END - TURN_WINDOW_START;
        for (int i = 0; i < turns; i++) {
            int from = TURN_WINDOW_START + window * i / turns;
            int to = i == turns - 1
                    ? TURN_WINDOW_END
                    : TURN_WINDOW_START + window * (i + 1) / turns - MIN_TURN_GAP;
            at[i] = EveningSchedule.timeInWindow(villager, day, SALT_TURN_AT + i, from, to);
        }
        return at;
    }

    /**
     * The first {@code count} poses of a night in a low bed. Two poses can only take turns, and they do: within a
     * night, and from one night's start to the next's. So none comes twice in a row and nobody falls asleep the same
     * way two nights running. Which of the two falls on even nights is each villager's own roll: over all villagers
     * both are equally likely, on any night and at any place in it.
     */
    private static List<Pose> flatPoses(UUID villager, long day, int count) {
        long first = day + EveningSchedule.sharedRoll(villager, 0L, SALT_FLAT, FLAT.length);
        List<Pose> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) out.add(FLAT[(int) Math.floorMod(first + i, (long) FLAT.length)]);
        return out;
    }

    /**
     * The first {@code count} poses of the night, from all six (a low bed:
     * {@link #flatPoses}). The falling-asleep pose comes from the bag. The
     * night then goes once round a {@link #ring} that starts with it, so every
     * pose comes once before one comes back; a restless night that needs more
     * goes on round a fresh ring that starts with the pose it is lying in. So
     * no pose comes twice in a row, the right side and the belly are never
     * neighbours, and each pose is equally likely in each place of the night.
     * A shorter night is the start of the longer one: the mood changes
     * nothing here.
     */
    private static List<Pose> poses(UUID villager, long day, int count) {
        long nights = POSES.length;
        List<Pose> out = new ArrayList<>(count);
        out.add(bag(villager, Math.floorDiv(day, nights))[(int) Math.floorMod(day, nights)]);

        for (int round = 0; out.size() < count; round++) {
            long salt = round == 0 ? SALT_REST : SALT_MORE + (round - 1) * 0x100L;
            Pose[] ring = ring(out.get(out.size() - 1), villager, day, salt);
            for (int i = 1; i < ring.length && out.size() < count; i++) out.add(ring[i]);
        }
        return out;
    }

    /**
     * Every pose once: {@code first}, then the others in a
     * rolled order. Allowed are the orders in which the right side and the
     * belly (270 degrees of roll apart) are not side by side and are not the
     * first and the last one either; each allowed order is equally likely.
     * That second half is what keeps the chances equal: every pose opens as
     * many allowed orders as any other and the allowed orders stay allowed
     * when turned like a ring, so each pose is as likely second as sixth.
     * What the rule costs shows in the pairs only: after the right side or
     * the belly each of the other four comes 1 time in 4; after one of those
     * four the right side and the belly come 1 time in 4 each and the other
     * three 1 time in 6 each.
     *
     * <p>Made by shuffling the poses the rule leaves alone and slipping the
     * right side and the belly into gaps between them.
     */
    private static Pose[] ring(Pose first, UUID villager, long day, long salt) {
        // The poses the rule leaves alone, without the first one, shuffled.
        Pose[] loose = new Pose[POSES.length];
        int n = 0;
        for (Pose p : POSES) {
            if (p != first && p != Pose.SIDE_R && p != Pose.BELLY) loose[n++] = p;
        }
        loose = Arrays.copyOf(loose, n);
        shuffle(loose, villager, day, salt);

        // After how many of those the right side and the belly come in (-1: not slipped in).
        int sideR = -1, belly = -1;
        if (first == Pose.SIDE_R) {
            // Not straight after the first pose and not last: both are beside it in the ring.
            belly = 1 + EveningSchedule.sharedRoll(villager, day, salt + STEP_APART, n - 1);
        } else if (first == Pose.BELLY) {
            sideR = 1 + EveningSchedule.sharedRoll(villager, day, salt + STEP_APART, n - 1);
        } else {
            // Any two different gaps: a loose pose always lies between them.
            sideR = EveningSchedule.sharedRoll(villager, day, salt + STEP_APART, n + 1);
            belly = EveningSchedule.sharedRoll(villager, day, salt + STEP_APART + 1, n);
            if (belly >= sideR) belly++;
        }

        Pose[] ring = new Pose[POSES.length];
        int at = 0;
        ring[at++] = first;
        for (int i = 0; i <= n; i++) {
            if (sideR == i) ring[at++] = Pose.SIDE_R;
            if (belly == i) ring[at++] = Pose.BELLY;
            if (i < n) ring[at++] = loose[i];
        }
        return ring;
    }

    /**
     * The falling-asleep poses for one block of six nights: all of them, shuffled.
     * A bag never opens with the pose the bag before it closed with, so a
     * villager does not fall asleep the same way two nights running. The swap
     * that sees to it leaves the last place alone, so every bag's last pose
     * is its own roll and one look back is enough.
     */
    private static Pose[] bag(UUID villager, long block) {
        Pose[] bag = rolledBag(villager, block);
        Pose before = rolledBag(villager, block - 1)[POSES.length - 1];
        if (bag[0] == before) {
            swap(bag, 0, 1 + EveningSchedule.sharedRoll(villager, block, SALT_BAG_SEAM, POSES.length - 2));
        }
        return bag;
    }

    private static Pose[] rolledBag(UUID villager, long block) {
        Pose[] bag = POSES.clone();
        shuffle(bag, villager, block, SALT_BAG);
        return bag;
    }

    /** Fisher-Yates, each step its own roll for this id and key. */
    private static void shuffle(Pose[] poses, UUID id, long key, long salt) {
        for (int i = poses.length - 1; i > 0; i--) {
            swap(poses, i, EveningSchedule.sharedRoll(id, key, salt + i, i + 1));
        }
    }

    private static void swap(Pose[] poses, int a, int b) {
        Pose p = poses[a];
        poses[a] = poses[b];
        poses[b] = p;
    }
}
