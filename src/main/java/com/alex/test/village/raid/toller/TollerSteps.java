package com.alex.test.village.raid.toller;

/** How hard he is: a step from 1 to {@link #LAST}, up by a win and down by a loss, inside what a village of that size can bear. Never by its defence. No Minecraft in here. */
public final class TollerSteps {

    /** The hardest at release. */
    public static final int LAST = 7;
    private static final int MEDIUM_FROM = 15, LARGE_FROM = 30;

    public enum Size {
        SMALL(1, 3), MEDIUM(2, 5), LARGE(4, LAST);

        public final int least, most;

        Size(int least, int most) {
            this.least = least;
            this.most = most;
        }
    }

    private TollerSteps() {}

    public static Size size(int grown) {
        return grown >= LARGE_FROM ? Size.LARGE : grown >= MEDIUM_FROM ? Size.MEDIUM : Size.SMALL;
    }

    /**
     * The step of the raid after one of {@code step}. Everybody meets him at step 1; a village too big for its step climbs there two at a
     * time, not in one leap. A village that has shrunk meets no more than its size can bear.
     */
    public static int next(int step, boolean won, int grown) {
        Size size = size(grown);
        int next = won ? step + (step + 1 < size.least ? 2 : 1) : step - 1;
        // Below its range nobody is pulled up by losing.
        return Math.max(won ? 1 : Math.min(step, size.least), Math.min(size.most, next));
    }

    /** The step he really comes at now, whatever was saved: 1 with too few people left. */
    public static int now(int step, int grown) {
        return grown < TollerSchedule.GROWN ? 1 : Math.max(1, Math.min(size(grown).most, step));
    }

    /** Called by a Bad Omen of that level (from 1): two harder, three from the third level on. The village's own step stays as it is. */
    public static int omen(int step, int level) {
        return Math.min(LAST, step + (level >= 3 ? 3 : 2));
    }
}
