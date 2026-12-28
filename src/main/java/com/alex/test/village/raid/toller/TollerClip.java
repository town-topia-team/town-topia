package com.alex.test.village.raid.toller;

/** What the Toller's body is doing, chosen by the server. The clips are made by tools/toller (never edited by hand). */
public enum TollerClip {
    IDLE("idle", 80, true),
    TOLL("toll", TollClock.LENGTH, false),
    CLANG("clang", 60, false),
    CLANG_PERFECT("clang_perfect", 100, false),
    WALK("walk", 2 * TollClock.BEAT, true),
    SINK("sink", 3 * TollClock.BEAT, false),
    RISE("rise", 3 * TollClock.BEAT, false),
    /** Out of the ground for the first time. */
    CLIMB("climb", 6 * TollClock.BEAT, false),
    /** The fourth wrong note: down on one knee, a last look at who struck it, and the ground takes him. */
    BEATEN("beaten", 5 * TollClock.BEAT, false),
    /** Half the way is his: one toll nobody can stop, and he laughs. */
    WON("won", 5 * TollClock.BEAT, false),
    /** The staff drawn back over his shoulder, then swept through before him ({@link TollerBlows#FALLS}). */
    STRIKE("strike", 2 * TollClock.BEAT, false),
    /** A finger taps the bell, and a pale ring flies from it. */
    BOLT("bolt", 2 * TollClock.BEAT, false),
    /** The other toll: he strikes the staff on the ground first, and if nobody stops him a ring runs out from it ({@link TollerWave}). */
    WAVE("wave", TollClock.LENGTH, false);

    /** That toll sounds so far into {@link #WON}. */
    public static final int WON_RINGS = 2 * TollClock.BEAT;
    /** He looks up at who struck it from here to here in {@link #BEATEN}. */
    public static final int LAST_LOOK = 42, LAST_LOOK_ENDS = 62;

    /** The shove is laid over the start of a toll and never chosen on its own: the toll goes on under it. */
    static final String SHOVE = "shove";
    static final int SHOVE_TICKS = 20;
    /** Its wind-up is left out: the player it is meant for is already flying. */
    static final int SHOVE_FROM = 4;
    /** The walk is mixed out of these by how fast he goes and whether something hangs low over him. */
    static final String TREAD = "tread", DUCK = "duck", DUCK_TREAD = "duck_tread";

    private static final TollerClip[] ALL = values();

    private final String id;
    private final int ticks;
    private final boolean loop;

    TollerClip(String id, int ticks, boolean loop) {
        this.id = id;
        this.ticks = ticks;
        this.loop = loop;
    }

    public String id() {
        return id;
    }

    public int ticks() {
        return ticks;
    }

    public boolean loops() {
        return loop;
    }

    /** His bell was struck and he is reeling. */
    public boolean isStruck() {
        return this == CLANG || this == CLANG_PERFECT || this == BEATEN;
    }

    /** One of his two tolls: the bell hangs open for a beat, and a blow on it stops him. */
    public boolean isToll() {
        return this == TOLL || this == WAVE;
    }

    /** He is going into the ground or coming out of it: nobody reaches the bell. */
    public boolean isInGround() {
        return this == SINK || this == RISE || this == CLIMB;
    }

    static TollerClip byIndex(int index) {
        return index >= 0 && index < ALL.length ? ALL[index] : IDLE;
    }
}
