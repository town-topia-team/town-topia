package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The small things a villager does at home in the evening, and what a household remembers for one night
 * (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md, rounds 8 and 9).
 *
 * <p>Every 20 to 40 seconds a villager settled in its own house does one thing the house allows: it reads on its chair
 * (a bookshelf), warms its hands (a lit campfire or furnace) or looks out of a window. Every kind is as likely as the
 * others; a shuffled round goes through all of them before one comes again, and none comes twice in a row. A housemate
 * that goes to bed is waved good night once, and a child that has lain down is tucked in by one adult, once.
 *
 * <p>What the house has is {@link HomeThings}; the walking, sitting and animating is {@code EveningActivity}'s HOME mode.
 * Here are only the rules, without Minecraft types so they can be unit tested ({@code HomeMomentsTest}). Nothing in here
 * is saved: a world loaded in the middle of an evening starts its rounds again, and may wave or tuck in a second time.
 * Called from the server thread only.
 */
public final class HomeMoments {

    /** What a villager at home can do, each only where the house has the thing for it. */
    public enum Kind {
        /** On its chair with a book: the house has a bookshelf. */
        READ,
        /** One block from a lit campfire or furnace, hands held to it. */
        WARM,
        /** At a window in the outer wall, looking out. */
        WINDOW,
        /** On its chair at a table a whole block high (these and the next ones): writes in a book. */
        WRITE,
        /** Carves a stick. */
        CARVE,
        /** Mends a piece of leather. */
        MEND,
        /** Tells a child of the house at the table a story. */
        STORY,
        /** Only the evening after somebody of the house has died: sits there and looks at the empty place. */
        ALONE;

        /** Done on the chair it sits on, no walk. */
        public boolean seated() {
            return this != WARM && this != WINDOW;
        }
    }

    /** The pause between two of them: 20 to 40 seconds. */
    public static final int GAP_MIN = 400, GAP_MAX = 800;
    /** Reading goes on for 15 to 25 seconds. */
    public static final int READ_MIN = 300, READ_MAX = 500;
    /** Standing at the fire: the blend into the clip, then the clip ({@code bed_home_warm}). */
    public static final int WARM_TICKS = BedMoves.HOME_BLEND + BedMoves.HOME_WARM;
    /** Standing at the window: the blend into the clip, then the clip ({@code bed_home_window}). */
    public static final int WINDOW_TICKS = BedMoves.HOME_BLEND + BedMoves.HOME_WINDOW;
    /**
     * Bent over a child's bed: the blend into the clip, then the clip ({@code bed_tuck_in}). About 5 seconds, the same
     * for everybody: like the fire and the window it is not slowed for a sad villager.
     */
    public static final int TUCK_IN_TICKS = BedMoves.HOME_BLEND + BedMoves.TUCK_IN;

    /** Nothing begins that would not be over this long before the villager leaves for bed or goes out: about 10 seconds. */
    public static final int LEAVE_MARGIN = 200;
    /** What the walk to a fire, a window or a bed and back is reckoned to take when asking whether there is time. */
    public static final int WALK_ALLOWANCE = 160;
    /** A walk inside the house that has not arrived after this long is given up. */
    public static final int WALK_MAX = 300;

    /** An adult that had to give up on the way to a child's bed: nobody tries again before this. */
    public static final int TUCK_RETRY = 200;
    /** Adults that set off for one child in one night, at most. */
    public static final int TUCK_TRIES = 2;
    /** An adult that set off and never said how it ended (its body unloaded) holds the child no longer than this. */
    public static final int TUCK_HOLD_MAX = 600;

    private static final long SALT_GAP = 0x40E5_0001L, SALT_READ = 0x40E5_0002L, SALT_PICK = 0x40E5_0003L;

    private HomeMoments() {}

    // -------------------------------------------------------------------------
    // When, and how long
    // -------------------------------------------------------------------------

    /**
     * Ticks until {@code villager}'s next moment, {@link #GAP_MIN} to {@link #GAP_MAX}, rolled the way the evening
     * timetable rolls ({@link EveningSchedule#sharedRoll}): the same villager and {@code n} give the same gap.
     *
     * @param n anything that differs from one roll to the next (the game time it is rolled at)
     */
    public static int nextGap(UUID villager, long n) {
        return EveningSchedule.timeInWindow(villager, n, SALT_GAP, GAP_MIN, GAP_MAX);
    }

    /** How long {@code villager} reads this time, {@link #READ_MIN} to {@link #READ_MAX} ticks. */
    public static int readTicks(UUID villager, long n) {
        return EveningSchedule.timeInWindow(villager, n, SALT_READ, READ_MIN, READ_MAX);
    }

    /** How long a moment of {@code kind} lasts once the villager is in place. */
    public static int ticks(Kind kind, UUID villager, long n) {
        return switch (kind) {
            case READ -> readTicks(villager, n);
            case WARM -> WARM_TICKS;
            case WINDOW -> WINDOW_TICKS;
            // Whole rounds of their 8 seconds: two or three.
            case WRITE, CARVE, MEND, STORY, ALONE -> TABLE_ROUND * (readTicks(villager, n) < (READ_MIN + READ_MAX) / 2 ? 2 : 3);
        };
    }

    /**
     * Whether a moment of {@code kind} lasting {@code length} ticks is over, the walk there and back included, at least
     * {@link #LEAVE_MARGIN} before the villager leaves.
     *
     * @param ticksUntilLeave ticks until it heads out or goes to bed
     */
    public static boolean fits(Kind kind, int length, int ticksUntilLeave) {
        int walk = kind.seated() ? 0 : WALK_ALLOWANCE;
        return ticksUntilLeave > 0 && (long) length + walk + LEAVE_MARGIN <= ticksUntilLeave;
    }

    /** One round of the clips at the table. */
    public static final int TABLE_ROUND = 160;

    /**
     * How long it is busy at the table: two or three rounds, or as many as there is time for before it leaves; 0 when not
     * even one fits. (With two at the least hardly anybody was ever seen at it: most sit down not long before bed.)
     */
    public static int tableTicks(UUID villager, long n, int ticksUntilLeave) {
        for (int length = ticks(Kind.WRITE, villager, n); length >= TABLE_ROUND; length -= TABLE_ROUND) {
            if (fits(Kind.WRITE, length, ticksUntilLeave)) return length;
        }
        return 0;
    }

    /** As {@link #fits} for the walk to a child's bed and the bend over it. */
    public static boolean tuckInFits(int length, int ticksUntilLeave) {
        return ticksUntilLeave > 0 && (long) length + WALK_ALLOWANCE + LEAVE_MARGIN <= ticksUntilLeave;
    }

    // -------------------------------------------------------------------------
    // Which one
    // -------------------------------------------------------------------------

    /**
     * One villager's choices for one night. Each call picks among the kinds that are possible right now and were not
     * done yet in this round, every one of them as likely as the others; when none is left a new round begins, which
     * never opens with what was done last if there is anything else.
     */
    public static final class Round {
        private final UUID villager;
        private final long day;
        private final EnumSet<Kind> done = EnumSet.noneOf(Kind.class);
        private Kind last;
        private int picks;
        private boolean told;

        public Round(UUID villager, long day) {
            this.villager = villager;
            this.day = day;
        }

        /** The next kind out of {@code allowed}, or null when nothing is allowed. A null uses nothing up. */
        public Kind next(Set<Kind> allowed) {
            if (allowed == null || allowed.isEmpty()) return null;
            List<Kind> open = new ArrayList<>(Kind.values().length);
            for (Kind kind : Kind.values()) if (allowed.contains(kind) && !done.contains(kind)) open.add(kind);
            if (open.isEmpty()) {
                done.clear();
                for (Kind kind : Kind.values()) {
                    if (allowed.contains(kind) && (kind != last || allowed.size() == 1)) open.add(kind);
                }
            }
            Kind kind = open.get(EveningSchedule.sharedRoll(villager, day * 4096L + picks, SALT_PICK, open.size()));
            picks++;
            began(kind);
            return kind;
        }

        private void began(Kind kind) {
            done.add(kind);
            last = kind;
            told |= kind == Kind.STORY;
        }

        /** Whether it told a story this evening. */
        public boolean toldStory() {
            return told;
        }

        /** A child sat down at the table: the story comes at once, out of turn, and counts as this round's. */
        public void tellStory() {
            began(Kind.STORY);
        }

        /** What it did last, or null before the first. */
        public Kind last() {
            return last;
        }

        private long nextAt;
        private boolean timed;

        /**
         * Whether the pause since the last moment is over at game time {@code now}. The first ask of a night starts the
         * first pause, so nobody does something the moment it sits down.
         */
        public boolean due(long now) {
            if (!timed) {
                rest(now);
                return false;
            }
            return now >= nextAt;
        }

        /** A moment ended at {@code now}, or none was possible: the next one comes {@link #nextGap} later. */
        public void rest(long now) {
            timed = true;
            nextAt = now + nextGap(villager, now);
        }
    }

    // -------------------------------------------------------------------------
    // What a household remembers for one night
    // -------------------------------------------------------------------------

    private record Pair(UUID waver, UUID goer) {}

    /** One child's tucking in tonight. */
    private static final class Tuck {
        final long day;
        /** Who is on the way to the bed, or null. */
        UUID adult;
        long since, retryAt;
        int tries;
        boolean done;

        Tuck(long day) {
            this.day = day;
        }
    }

    private static final Map<UUID, Round> ROUNDS = new HashMap<>();
    private static final Map<Pair, Long> GOOD_NIGHTS = new HashMap<>();
    private static final Map<UUID, Tuck> TUCKS = new HashMap<>();
    private static long knownDay = Long.MIN_VALUE;

    /** A new day: whatever is older than last night is dropped. */
    private static void turnTo(long day) {
        if (day == knownDay) return;
        knownDay = day;
        ROUNDS.values().removeIf(round -> old(round.day, day));
        GOOD_NIGHTS.values().removeIf(night -> old(night, day));
        TUCKS.values().removeIf(tuck -> old(tuck.day, day));
    }

    private static boolean old(long itsDay, long day) {
        return itsDay != day && itsDay != day - 1;
    }

    /**
     * {@code villager}'s round of this night, kept from one evening activity to the next (a chat, a meal or a guest at
     * the door ends the activity and a new one begins afterwards).
     */
    public static Round round(UUID villager, long day) {
        turnTo(day);
        Round round = ROUNDS.get(villager);
        if (round == null || round.day != day) {
            round = new Round(villager, day);
            ROUNDS.put(villager, round);
        }
        return round;
    }

    /** The first of the house waves so long after somebody goes to bed, and up to so much later; the next ones each so long after that one. */
    public static final int WAVE_FIRST = 6, WAVE_FIRST_MORE = 14, WAVE_NEXT = 12, WAVE_NEXT_MORE = 26;
    /** How long one who wants to wave waits for a look at them, from how far, and within how far up or down. */
    public static final int WAVE_PATIENCE = 200;
    public static final double WAVE_RANGE = 10, WAVE_HEIGHT = 2.5;

    /** One going to bed, and when the next of the house may begin to wave it: they may all get to see it on one tick, and still wave one after another. */
    public static final class Farewell {
        private long nextAt;

        /** Whether a housemate may begin now; if so, the next one a little later. */
        public boolean begin(long now, java.util.function.IntUnaryOperator random) {
            if (now < nextAt) return false;
            nextAt = now + WAVE_NEXT + random.applyAsInt(WAVE_NEXT_MORE + 1);
            return true;
        }
    }

    /** When each of {@code count} housemates means to begin its good night, in ticks from now ({@link Farewell} keeps them apart if they have to wait). */
    public static int[] waveTimes(int count, java.util.function.IntUnaryOperator random) {
        int[] at = new int[count];
        for (int i = 0; i < count; i++)
            at[i] = i == 0 ? WAVE_FIRST + random.applyAsInt(WAVE_FIRST_MORE + 1) : at[i - 1] + WAVE_NEXT + random.applyAsInt(WAVE_NEXT_MORE + 1);
        return at;
    }

    /** Whether {@code waver} has not yet waved {@code goer} good night tonight. Asking counts as the wave, also when it never gets to see it: a second ask says no. */
    public static boolean firstGoodNight(UUID waver, UUID goer, long day) {
        turnTo(day);
        Long before = GOOD_NIGHTS.put(new Pair(waver, goer), day);
        return before == null || before != day;
    }

    /** Whether an adult may set off for {@code child}'s bed now: not tucked in tonight, nobody on the way, tries left. */
    public static boolean tuckInOpen(UUID child, long day, long now) {
        turnTo(day);
        Tuck tuck = TUCKS.get(child);
        if (tuck == null || tuck.day != day) return true;
        if (tuck.done) return false;
        if (tuck.adult != null && now - tuck.since <= TUCK_HOLD_MAX) return false;
        return tuck.tries < TUCK_TRIES && now >= tuck.retryAt;
    }

    /** {@code adult} sets off for {@code child}'s bed. False when somebody else already did or the child is done for tonight. */
    public static boolean takeTuckIn(UUID child, UUID adult, long day, long now) {
        if (!tuckInOpen(child, day, now)) return false;
        Tuck tuck = TUCKS.get(child);
        if (tuck == null || tuck.day != day) {
            tuck = new Tuck(day);
            TUCKS.put(child, tuck);
        }
        tuck.adult = adult;
        tuck.since = now;
        tuck.tries++;
        return true;
    }

    /** {@code adult} bends over the bed: {@code child} is tucked in for tonight. Only who set off can say so. */
    public static void tuckedIn(UUID child, UUID adult, long day) {
        Tuck tuck = TUCKS.get(child);
        if (tuck == null || tuck.day != day || !adult.equals(tuck.adult)) return;
        tuck.done = true;
        tuck.adult = null;
    }

    /** {@code adult} did not get to the bed. Another one (or the same) may try after {@link #TUCK_RETRY}, {@link #TUCK_TRIES} in all. */
    public static void gaveUpTuckIn(UUID child, UUID adult, long day, long now) {
        Tuck tuck = TUCKS.get(child);
        if (tuck == null || tuck.day != day || tuck.done || !adult.equals(tuck.adult)) return;
        tuck.adult = null;
        tuck.retryAt = now + TUCK_RETRY;
    }

    /**
     * An adult looked and found no place to stand beside {@code child}'s pillow (both tiles blocked, or somebody on
     * them): nobody sets off. The look counts as one of the night's {@link #TUCK_TRIES} and nobody looks again before
     * {@link #TUCK_RETRY}, so a bed whose pillow can never be reached is looked at twice in a night, not all evening,
     * and one whose tile was only taken for a moment gets its second chance.
     */
    public static void noPlaceForTuckIn(UUID child, long day, long now) {
        if (!tuckInOpen(child, day, now)) return;
        Tuck tuck = TUCKS.get(child);
        if (tuck == null || tuck.day != day) {
            tuck = new Tuck(day);
            TUCKS.put(child, tuck);
        }
        tuck.adult = null;
        tuck.tries++;
        tuck.retryAt = now + TUCK_RETRY;
    }

    /** Everything kept right now (tests, and a look at whether it grows). */
    public static int remembered() {
        return ROUNDS.size() + GOOD_NIGHTS.size() + TUCKS.size();
    }

    /** Forget everything (tests, and a server that stops). */
    public static void forgetAll() {
        ROUNDS.clear();
        GOOD_NIGHTS.clear();
        TUCKS.clear();
        knownDay = Long.MIN_VALUE;
    }

    // -------------------------------------------------------------------------
    // Where
    // -------------------------------------------------------------------------

    /** Whether the house has a floor tile whose feet are at (x, y, z). */
    @FunctionalInterface
    public interface Floor {
        boolean at(int x, int y, int z);
    }

    /** Whether the tile (x, z), on the level the villager stands on, is one its body may be in. */
    @FunctionalInterface
    public interface Tiles {
        boolean at(int x, int z);
    }

    /**
     * Whether glass one step ({@code dx}, {@code dz}) from the floor tile at (x, y, z) is in the house's outer wall:
     * the house has no floor in the glass's own column nor in the one behind it, one level up or down included. Glass
     * between two rooms of the house, or standing in a room, is no window to look out of.
     */
    public static boolean inOuterWall(int x, int y, int z, int dx, int dz, Floor floor) {
        for (int dy = -1; dy <= 1; dy++) {
            if (floor.at(x + dx, y + dy, z + dz) || floor.at(x + 2 * dx, y + dy, z + 2 * dz)) return false;
        }
        return true;
    }

    /**
     * Where an adult stands to tuck a sleeper in, as (x, z) steps from the bed's HEAD block: the two tiles on either
     * side of the pillow, and no others. The clip ({@code bed_tuck_in}) is made for standing there, square to the bed
     * (tools/bed/CONTRACT.md); from beside the legs, past the pillow or past the foot end the hands would miss the child.
     *
     * @param stepX the step from the bed's foot block to its head block (a bed's facing), x part
     * @param stepZ and its z part
     */
    public static int[][] bedsideTiles(int stepX, int stepZ) {
        int sideX = -stepZ, sideZ = stepX;
        return new int[][] {{sideX, sideZ}, {-sideX, -sideZ}};
    }

    /** The last straight step onto a tile's middle is taken from this far at most, in blocks; further off the walk did not get there. */
    public static final double LAST_STEP_MAX = 2.0;

    /**
     * Whether a body {@code half} wide to each side, walking straight from (fromX, fromZ) to the middle of the tile
     * (toX, toZ), touches only tiles that are {@code safe}: so the last step after a walk never cuts a corner over a
     * campfire. A body that ends exactly on the line between two tiles is not in the next one.
     */
    public static boolean stepIsSafe(double fromX, double fromZ, int toX, int toZ, double half, Tiles safe) {
        double dx = toX + 0.5 - fromX, dz = toZ + 0.5 - fromZ;
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far > LAST_STEP_MAX) return false;
        double reach = Math.max(0.0, half - 1.0E-4);
        int steps = Math.max(1, (int) Math.ceil(far / 0.125));
        for (int i = 0; i <= steps; i++) {
            double x = fromX + dx * i / steps, z = fromZ + dz * i / steps;
            int x0 = (int) Math.floor(x - reach), x1 = (int) Math.floor(x + reach);
            int z0 = (int) Math.floor(z - reach), z1 = (int) Math.floor(z + reach);
            for (int cx = x0; cx <= x1; cx++) {
                for (int cz = z0; cz <= z1; cz++) if (!safe.at(cx, cz)) return false;
            }
        }
        return true;
    }
}
