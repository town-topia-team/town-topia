package com.alex.test.village.villagers.tradesman.behavior;

/**
 * From where he reaches into a barrel of the sell box. No Minecraft in here, so it can be tested.
 *
 * <p>A walk ends as soon as his feet are over the edge of the cell he was sent to ({@code MoveActivity}, exact cell).
 * Two over and two across, the middle of a cell is 13 cm within reach, but the edge he comes in over is out of it: he
 * stopped there, did not reach, was "there already" at the next try, and gave the box up for five minutes. So a cell he
 * reaches from wherever in it he stops goes first.
 */
final class BoxReach {

    private static final double REACH_SQ = 9.0;

    private BoxReach() {}

    /** With his feet at {@code x, y, z} he reaches into the barrel in block {@code barrelX, barrelY, barrelZ}. */
    static boolean from(double x, double y, double z, int barrelX, int barrelY, int barrelZ) {
        double dx = barrelX + 0.5 - x, dy = barrelY + 0.5 - y, dz = barrelZ + 0.5 - z;
        return dx * dx + dy * dy + dz * dz <= REACH_SQ;
    }

    /** He does so from every place in the cell {@code x, z}, also from its farthest corner. */
    static boolean fromAnywhereIn(int x, double standY, int z, int barrelX, int barrelY, int barrelZ) {
        return from(x < barrelX ? x : x + 1, standY, z < barrelZ ? z : z + 1, barrelX, barrelY, barrelZ);
    }

    /** A cell is better than the best so far: first one he reaches from anywhere in it, then the nearer one. */
    static boolean better(boolean anywhere, double distance, boolean bestAnywhere, double bestDistance) {
        return anywhere == bestAnywhere ? distance < bestDistance : anywhere;
    }
}
