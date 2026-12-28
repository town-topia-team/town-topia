package com.alex.test.village.brain;

/**
 * How often one player is greeted in a village: the first few as they come, then, in a crowd, one now and then, until it has
 * been quiet round them for a minute. Whoever has to wait still owes its greeting. All in game ticks.
 *
 * <p>No Minecraft types in here: it is unit tested (GreetPaceTest).
 */
final class GreetPace {

    /** So many as they come, then no sooner after each other than this. */
    private static final int FIRST = 3, CROWD = 300;
    /** So long without any, and it begins anew. */
    private static final int QUIET = 1200;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private long last = NEVER;
    private int soFar;

    boolean may(long now) {
        return soFar < FIRST || now - last >= CROWD;
    }

    void greeted(long now) {
        soFar = now - last >= QUIET ? 1 : soFar + 1;
        last = now;
    }

    /** One villager's nod to one player after it has let them go first. */
    static final class Nod {

        /** Not again for five minutes. */
        private static final int AGAIN = 6000;
        private long last = NEVER;

        boolean may(long now) {
            return now - last >= AGAIN;
        }

        void nodded(long now) {
            last = now;
        }
    }
}
