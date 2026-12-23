package com.alex.test.village.villagers.rancher;

import java.util.ArrayList;
import java.util.List;

/**
 * The sums behind {@link RanchStepUp}: where beside an animal a rancher may
 * stand, best first, and which way it turns there. Whether a spot can really
 * be stood on is not known here.
 *
 * <p>Yaws are Minecraft's: 0 looks along +z, 90 along -x.
 *
 * <p>Must load without Minecraft (JUnit).
 */
final class RanchStand {

    /**
     * A place to stand, in blocks.
     *
     * @param atSide square to the animal's side; from any other spot the animal has to turn its side to him
     */
    record Spot(double x, double z, boolean atSide) {}

    /**
     * The longest step to a spot round the animal (its far side, its face):
     * about as far as {@link RanchStepUp}'s time limit reaches.
     */
    static final double MAX_ROUND_STEP = 2.75;

    /** Nearer the animal's middle than this there is no line between them to stand on. */
    private static final double ON_TOP = 0.05;
    /** Degrees between two spots tried round the animal, and how far round he looks. */
    private static final int ROUND_STEP = 30;
    private static final int MOST_ROUND = 90;
    /** The way to the animal is blocked: he tries for this much less of it at a time (4 px). */
    private static final double LESS_NEAR = 0.25;

    private RanchStand() {}

    /**
     * The spots to try, best first: for a job at its side the side the rancher
     * is on, then the other one; for a job at its head ({@code headOn}) in
     * front of its face, then the sides. After those on the straight line
     * between them, and as near the animal a little round it from there: beside
     * a post or a wall the first ones are often half inside it. For a job at its
     * side last of all further out on that line, nearest first: in a narrow pen
     * he gets as near as he can. For one at its head the line itself is last. A
     * spot is left out when the way to it leads through the animal ({@code girth}:
     * how near its middle the rancher may pass) or is more than the last little step.
     *
     * @param bodyYaw which way the animal's body points
     * @param away    from the animal's middle to the rancher's, in blocks
     */
    static List<Spot> spots(double animalX, double animalZ, float bodyYaw, double x, double z,
                            double away, double girth, boolean headOn) {
        double yaw = Math.toRadians(bodyYaw);
        double frontX = -Math.sin(yaw);
        double frontZ = Math.cos(yaw);
        double rightX = -frontZ;
        double rightZ = frontX;
        double fromX = x - animalX;
        double fromZ = z - animalZ;
        double side = fromX * rightX + fromZ * rightZ >= 0 ? away : -away;

        List<Spot> spots = new ArrayList<>(12);
        if (headOn) addRound(spots, animalX, animalZ, fromX, fromZ, frontX * away, frontZ * away, girth, false);
        spots.add(new Spot(animalX + rightX * side, animalZ + rightZ * side, true));
        addRound(spots, animalX, animalZ, fromX, fromZ, -rightX * side, -rightZ * side, girth, true);
        double apart = Math.hypot(fromX, fromZ);
        if (apart > ON_TOP) {
            double lineX = fromX / apart;
            double lineZ = fromZ / apart;
            Spot onLine = new Spot(animalX + lineX * away, animalZ + lineZ * away, false);
            if (!headOn) spots.add(onLine);
            for (int round = ROUND_STEP; round <= MOST_ROUND; round += ROUND_STEP) {
                double cos = Math.cos(Math.toRadians(round)) * away;
                double sin = Math.sin(Math.toRadians(round)) * away;
                addRound(spots, animalX, animalZ, fromX, fromZ, lineX * cos - lineZ * sin, lineZ * cos + lineX * sin, girth, false);
                addRound(spots, animalX, animalZ, fromX, fromZ, lineX * cos + lineZ * sin, lineZ * cos - lineX * sin, girth, false);
            }
            if (headOn) spots.add(onLine);
            for (double from = away + LESS_NEAR; !headOn && from < apart; from += LESS_NEAR) {
                spots.add(new Spot(animalX + lineX * from, animalZ + lineZ * from, false));
            }
        }
        return spots;
    }

    /** Adds a spot the rancher may have to go round the animal for, if the straight way there is short and clear of it. */
    private static void addRound(List<Spot> spots, double animalX, double animalZ, double fromX, double fromZ,
                                 double toX, double toZ, double girth, boolean atSide) {
        if (Math.hypot(toX - fromX, toZ - fromZ) > MAX_ROUND_STEP) return;
        // Already nearer than the girth (it wandered up to him): then no nearer than he is now.
        double allowed = Math.min(girth, Math.min(Math.hypot(fromX, fromZ), Math.hypot(toX, toZ)));
        if (nearest(fromX, fromZ, toX, toZ) < allowed - 1.0E-6) return;
        spots.add(new Spot(animalX + toX, animalZ + toZ, atSide));
    }

    /** How near the straight way from one point to another passes 0, 0. */
    static double nearest(double fromX, double fromZ, double toX, double toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        double lengthSqr = dx * dx + dz * dz;
        double along = lengthSqr < 1.0E-9 ? 0.0 : com.alex.test.compat.J21.clamp(-(fromX * dx + fromZ * dz) / lengthSqr, 0.0, 1.0);
        return Math.hypot(fromX + dx * along, fromZ + dz * along);
    }

    /** The yaw that looks from one point at another. */
    static float yawTo(double fromX, double fromZ, double toX, double toZ) {
        return (float) Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
    }

    /** The way an animal faces with its side toward yaw {@code toward}: of the two, the one nearer to {@code yaw}. */
    static float sideOn(float yaw, float toward) {
        return Math.abs(off(yaw, toward + 90f)) <= Math.abs(off(yaw, toward - 90f)) ? toward + 90f : toward - 90f;
    }

    /** The short way round from one yaw to another, -180 to 180 degrees. */
    static float off(float from, float to) {
        float turn = (to - from) % 360f;
        if (turn >= 180f) turn -= 360f;
        if (turn < -180f) turn += 360f;
        return turn;
    }

    /** {@code from} turned the short way toward {@code to} by at most {@code most} degrees. */
    static float turn(float from, float to, float most) {
        return from + com.alex.test.compat.J21.clamp(off(from, to), -most, most);
    }
}
