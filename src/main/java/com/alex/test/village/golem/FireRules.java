package com.alex.test.village.golem;

/** When a snow golem puts out a fire. No Minecraft types, so it can be tested. */
public final class FireRules {

    private FireRules() {}

    /** Who burns this near, in sight, gets a snowball. */
    static final double SAVES = 14;
    /** It throws at a fire from here, and never goes nearer than {@link #KEEPS_AWAY}. */
    static final double THROWS = 10, KEEPS_AWAY = 3;
    /** How far it goes for a fire, and how near a building or field that fire is. */
    static final double GOES = 32;
    static final int NEAR_BUILDING = 4;
    /** Golems at one fire, and how far apart two flames still are one fire. */
    static final int AT_ONE_FIRE = 2;
    static final double ONE_FIRE = 6;
    /** Ticks after which a golem that says nothing any more has left the fire. */
    static final int LEFT = 20;
    /** Ticks after which a flame that did not tell of itself again is out: Minecraft's own tell every 30 to 40. */
    static final int STILL_BURNS = 60;
    /** Ticks between two balls; in a fight the monster comes first again for so long. */
    static final int NEXT = 20, NEXT_IN_A_FIGHT = 60;

    static boolean mayJoin(int alreadyThere) { return alreadyThere < AT_ONE_FIRE; }

    static boolean goesNearer(double away, boolean sees) { return away > KEEPS_AWAY + 0.5 && (away > THROWS || !sees); }

    static boolean throwsFrom(double away, boolean sees) { return sees && away <= THROWS + 1; }
}
