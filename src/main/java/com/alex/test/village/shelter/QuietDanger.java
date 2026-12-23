package com.alex.test.village.shelter;

/**
 * How long one monster has stood still without hurting anyone. Counts from the moment it was first
 * feared; moving, hurting somebody or aiming at somebody it can see starts the count again. Only time
 * that shows something counts: see {@link Body}.
 */
final class QuietDanger {

    /** Still and harmless for this long, and villagers go back to their day (30 s). */
    static final int QUIET_TICKS = 600;
    /** Turning on the spot or being nudged is not moving: it has to get this far from where it stood. */
    private static final double MOVED_SQ = 1.5 * 1.5;
    /** Minecraft stops a monster's wandering once no player has been near it for this long (RandomStrollGoal). */
    private static final int RESTING_TICKS = 100;
    /** Longer than this since the last look, and nobody was watching (the village slept): that time is not counted. */
    private static final int UNWATCHED_TICKS = 40;
    /** Routes keep this many blocks from it... */
    static final int CLEAR_RADIUS = 4;
    /** ...on its own floor. */
    static final int CLEAR_HEIGHT = 2;

    /** What standing still says about a monster. */
    enum Body {
        /** It would have walked off if it could: this time counts. */
        AWAKE,
        /** No player near, so Minecraft lets it stand about, stuck or not: this time does not count, either way. */
        RESTING,
        /** Not moved by Minecraft at all, so it can hurt nobody: this time counts, but only until it wakes. */
        FROZEN;

        /**
         * @param hasAi     false for one switched off (NoAI)
         * @param ticking   whether Minecraft moves creatures where it stands
         * @param idleTicks how long no player has been near it (Minecraft's own count)
         */
        static Body of(boolean hasAi, boolean ticking, int idleTicks) {
            if (!hasAi || !ticking) return FROZEN;
            return idleTicks >= RESTING_TICKS ? RESTING : AWAKE;
        }
    }

    private double x;
    private double y;
    private double z;
    private long since;
    private long lastLook;
    private int lastHit;
    private Body body = Body.AWAKE;

    QuietDanger(double x, double y, double z, int lastHit, long now) {
        stand(x, y, z, now);
        this.lastHit = lastHit;
        this.lastLook = now;
    }

    /**
     * One look at it. {@code lastHit} is any number that changes whenever it hits somebody;
     * {@code aiming} is whether it is after somebody it can see.
     */
    void look(double nx, double ny, double nz, int lastHit, boolean aiming, Body body, long now) {
        double dx = nx - x, dy = ny - y, dz = nz - z;
        boolean woke = this.body == Body.FROZEN && body != Body.FROZEN;
        if (aiming || woke || lastHit != this.lastHit || dx * dx + dy * dy + dz * dz > MOVED_SQ) {
            stand(nx, ny, nz, now);
        } else if (body == Body.RESTING || now - lastLook > UNWATCHED_TICKS) {
            since += now - lastLook; // The count waits: one found stuck before stays so, one that was not gets no nearer.
        }
        this.lastHit = lastHit;
        this.body = body;
        lastLook = now;
    }

    /** It hurt somebody. */
    void hurtSomeone(long now) {
        since = now;
    }

    boolean isQuiet(long now) {
        return now - since >= QUIET_TICKS;
    }

    /** Whether a tile this far from the monster is in the area routes keep clear of. */
    static boolean inClearArea(int dx, int dy, int dz) {
        return Math.abs(dx) <= CLEAR_RADIUS && Math.abs(dy) <= CLEAR_HEIGHT && Math.abs(dz) <= CLEAR_RADIUS;
    }

    private void stand(double nx, double ny, double nz, long now) {
        x = nx;
        y = ny;
        z = nz;
        since = now;
    }
}
