package com.alex.test.animation;

/**
 * Server: one villager greets somebody, in the order a body does it. The eyes find them (the head turns), the body comes
 * round, only then the move begins, and when it is over the eyes stay a moment longer. On the way somewhere
 * ({@link #passing}) nothing turns but the head, and the walk is not held.
 *
 * <p>Degrees, ticks. No Minecraft types in here: it is unit tested (GreetingTest).
 */
public final class Greeting {

    public enum Phase { FIND, TURN, MOVE, LINGER, OVER }

    /** The head has them before anything else moves. */
    static final int FIND = 7, FIND_QUICK = 3;
    /** Turned to them, near enough for the move to begin; and it begins after so long whatever comes. */
    static final float FACES = 14f;
    static final int TURN_MOST = 30, TURN_QUICK = 9;
    /** While it greets the body goes after them, but not for every small step they take. */
    static final float LETS = 12f;
    /** The eyes stay for so long after the move, and up to so much longer. */
    public static final int LINGER = 14, LINGER_MORE = 20;
    /** The most the body turns in a tick, slow at first; and startled. */
    private static final float PACE = 11f, STARTLED = 14f;

    private final int linger;
    private int moveTicks;
    private final boolean turns, held, atOnce, quick;
    private Phase phase;
    private int ticks;
    private boolean begins, follows;

    private Greeting(int moveTicks, int linger, boolean turns, boolean held, boolean atOnce, boolean quick) {
        this.moveTicks = moveTicks;
        this.linger = linger;
        this.turns = turns;
        this.held = held;
        this.atOnce = atOnce;
        this.quick = quick;
        this.phase = atOnce ? Phase.TURN : Phase.FIND;
    }

    /**
     * Where it stands or sits.
     *
     * @param moveTicks how long the move lasts, its blend too
     * @param turns     the body comes round (not on a chair, not over the shoulder)
     * @param atOnce    startled: the move begins at once and the body turns meanwhile
     * @param quick     they are gone in a moment: a short look first, and the move does not wait for the whole turn
     */
    public static Greeting onTheSpot(int moveTicks, int linger, boolean turns, boolean atOnce, boolean quick) {
        return new Greeting(moveTicks, linger, turns, true, atOnce, quick);
    }

    /** As it walks by. */
    public static Greeting passing(int moveTicks, int linger, boolean quick) {
        return new Greeting(moveTicks, linger, false, false, false, quick);
    }

    /** Only the head goes after them for so long; nothing else waits or moves. */
    public static Greeting look(int ticks) {
        Greeting look = new Greeting(0, ticks, false, false, false, false);
        look.phase = Phase.LINGER;
        return look;
    }

    /** The move has begun and lasts so long: each one has its own pace. */
    public void lasts(int moveTicks) {
        this.moveTicks = moveTicks;
    }

    /**
     * One tick.
     *
     * @param off  how far round from its front they are, to its right
     * @param more the move goes on whatever its length (a wave of the talks has its own)
     * @return how far the body turns now, to its right
     */
    public float tick(float off, boolean more) {
        begins = false;
        ticks++;
        switch (phase) {
            case FIND -> {
                if (ticks < (quick ? FIND_QUICK : FIND)) return 0;
                if (turns && Math.abs(off) > FACES) go(Phase.TURN);
                else begin();
            }
            case TURN -> {
                if (atOnce || Math.abs(off) <= FACES || ticks >= (quick ? TURN_QUICK : TURN_MOST)) begin();
                return turn(off, atOnce ? STARTLED : Math.min(PACE, (quick ? 5f : 2f) + 2f * ticks));
            }
            case MOVE -> {
                if (ticks >= moveTicks && !more) {
                    go(Phase.LINGER);
                    return 0;
                }
                if (!turns) return 0;
                if (atOnce) return turn(off, STARTLED);
                if (Math.abs(off) > LETS) follows = true;
                else if (Math.abs(off) < 3f) follows = false;
                return follows ? turn(off, quick ? PACE : PACE * 0.6f) : 0;
            }
            case LINGER -> {
                if (ticks >= linger) go(Phase.OVER);
            }
            default -> {}
        }
        return 0;
    }

    /** Quick while it is far off, slower as it gets there. */
    private static float turn(float off, float most) {
        float step = Math.min(most, Math.max(2f, Math.abs(off) * 0.35f));
        return Math.signum(off) * Math.min(step, Math.abs(off));
    }

    private void begin() {
        go(Phase.MOVE);
        begins = true;
        follows = true;             // the last few degrees
    }

    private void go(Phase next) {
        phase = next;
        ticks = 0;
    }

    /** Whether the move begins on the tick just done. */
    public boolean begins() {
        return begins;
    }

    /** Whether walking off waits for it. */
    public boolean holds() {
        return held && phase != Phase.LINGER && phase != Phase.OVER;
    }

    /** Whether the move has yet to begin: when they go away now, there is nothing to greet. */
    public boolean beforeMove() {
        return phase == Phase.FIND || phase == Phase.TURN;
    }

    public Phase phase() {
        return phase;
    }
}
