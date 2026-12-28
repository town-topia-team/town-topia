package com.alex.test.village.brain;

/**
 * Two who move, a player and a villager: how long the villager will still have the player where it can greet them, if both go
 * on as they do now. So it knows whether there is time for a whole greeting, a quick one, or only a look.
 *
 * @param ticks   for so long, up to {@value #AHEAD}
 * @param right   on which side of it the player is for most of that
 * @param closing how fast they come nearer, blocks a tick (below 0: further apart)
 *
 * <p>No Minecraft types in here: it is unit tested (PassageTest).
 */
public record Passage(int ticks, boolean right, double closing) {

    /** No further ahead than this, in ticks. */
    static final int AHEAD = 80;
    /** Nearer than this there is nothing to raise a hand at any more: they are past, or bump into it. */
    private static final double TOUCH = 0.7;

    /**
     * @param x    the player seen from the villager, blocks
     * @param dx   how that changes, blocks a tick
     * @param yaw  where the villager's body faces, Minecraft's degrees
     * @param turn how far round from its front the player may be; 180 for one that turns after them
     * @param far  they are gone further off than this
     */
    public static Passage of(double x, double z, double dx, double dz, float yaw, float turn, double far) {
        double off = Math.sqrt(x * x + z * z), closing = off < 1.0E-3 ? 0 : -(x * dx + z * dz) / off;
        int ticks = 0;
        double side = 0;
        for (; ticks < AHEAD; ticks++) {
            double px = x + dx * ticks, pz = z + dz * ticks, d = Math.sqrt(px * px + pz * pz);
            float round = round(px, pz, yaw);
            // One that turns after them has them on the other side then.
            boolean past = turn < 180 && d < TOUCH && ticks > 0;
            if (Math.abs(round) > turn || past || d > far && ticks > 0 && px * dx + pz * dz >= 0) break;
            side += Math.sin(Math.toRadians(round));
        }
        return new Passage(ticks, ticks == 0 ? round(x, z, yaw) > 0 : side > 0, closing);
    }

    /**
     * The same for somebody who stands or sits: it can turn, but a player on the move sees it only until they are past.
     *
     * @param far they are gone further off than this
     */
    public static Passage standing(double x, double z, double dx, double dz, double far) {
        double off = Math.sqrt(x * x + z * z), pace = Math.sqrt(dx * dx + dz * dz);
        double closing = off < 1.0E-3 ? 0 : -(x * dx + z * dz) / off;
        int ticks = AHEAD;
        if (pace > STANDS) {
            double nearest = -(x * dx + z * dz) / (pace * pace);
            double misses = Math.abs(x * dz - z * dx) / pace;
            if (nearest <= 0) ticks = (int) Math.max(0, (far - off) / pace);        // going away, and still looking
            else if (misses > COMES) ticks = (int) nearest + STILL_SEEN;            // or else they come to it
        }
        return new Passage(Math.min(AHEAD, ticks), false, closing);
    }

    /** Slower than this, blocks a tick, is standing about; passing it nearer than this they are coming to it. */
    private static final double STANDS = 0.06, COMES = 1.0;
    /** Beside them it is still at the edge of their view for a moment. */
    private static final int STILL_SEEN = 6;

    /** How far round from the front, in degrees to its right. */
    static float round(double x, double z, float yaw) {
        double to = Math.toDegrees(Math.atan2(z, x)) - 90 - yaw;
        return (float) (to - 360 * Math.floor((to + 180) / 360));
    }

    /** From how far off it greets: further when they come fast, or they would be past before the hand is up. */
    public static double reach(double closing, double usual, double most) {
        return Math.max(usual, Math.min(most, closing * 45));
    }
}
