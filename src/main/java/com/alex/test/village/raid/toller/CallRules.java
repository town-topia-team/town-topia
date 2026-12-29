package com.alex.test.village.raid.toller;

/** Whom his toll calls, in numbers. No Minecraft in here, so it is tested. */
public final class CallRules {

    /** Blocks a second a called villager walks: one dragged step a beat. */
    public static final double PACE = 0.7;
    /** The way to him takes this long (seconds). */
    static final double SOONEST = 15, LATEST = 25;
    static final int MOST = 5;
    /** The mouse button held this long on a called villager wakes it (ticks); let go for longer than the gap, it counts from new. */
    public static final int HOLD = 20, HOLD_GAP = 8;
    /** The best of its trade is only known for it from this level on. */
    private static final int KNOWN_LEVEL = 10;

    private CallRules() {}

    /** One for each started ten, five at most. */
    static int howMany(int villagers) {
        return villagers <= 0 ? 0 : Math.min(MOST, (villagers + 9) / 10);
    }

    static double seconds(double blocks) {
        return blocks / PACE;
    }

    /** 0: as far as wanted; else how many seconds too near or too far. */
    static double offBy(double blocks) {
        double seconds = seconds(blocks);
        return seconds < SOONEST ? SOONEST - seconds : Math.max(0, seconds - LATEST);
    }

    /** How well the village knows somebody: 0 to 2. */
    static int known(int level, int bestOfTrade, boolean family) {
        return (level >= KNOWN_LEVEL && level >= bestOfTrade ? 1 : 0) + (family ? 1 : 0);
    }

    /** One player's hold on a called villager. A second player's counts only once the first has let go. */
    public static final class Hold {
        private Object by;
        private long since, last = Long.MIN_VALUE / 2;
        private final int needs;

        public Hold() {
            this(HOLD);
        }

        public Hold(int needs) {
            this.needs = needs;
        }

        /** The button is down for {@code who} at {@code now}; true once it was held long enough. */
        public boolean press(Object who, long now) {
            boolean going = now - last <= HOLD_GAP;
            if (going && !who.equals(by)) return false;
            if (!going) {
                by = who;
                since = now;
            }
            last = now;
            return now - since >= needs;
        }

        public boolean isHeld(long now) {
            return now - last <= HOLD_GAP;
        }
    }
}
