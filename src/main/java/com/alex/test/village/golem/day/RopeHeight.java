package com.alex.test.village.golem.day;

/** How high the rope is, for the client that draws it. */
public final class RopeHeight {

    private RopeHeight() {}

    /** Blocks above the ground. {@code clock}: ticks since the hands went down for it; {@code dropped}: ticks since it was let go, or less than 0. */
    public static double at(double clock, double dropped) { return TugPull.high(clock, dropped); }
}
