package com.alex.test.village.golem.day;

/**
 * When a village has its golem day, and which of the two games is next. It is due every {@link #EVERY} village days and then waits for the first
 * good one ({@link GolemDay#isQuiet}). No Minecraft types, so it can be tested.
 */
public final class GolemCalendar {

    static final int EVERY = 10;

    public enum Game { TUG, SNOW }

    /** The day the next one is due, or -1: this village has had no golem yet. */
    private long next = -1;
    /** The last day a raid was seen here, or -1. */
    private long raid = -1;
    /** The day it was announced for, or -1. */
    private long announced = -1;
    private int played;
    private boolean toldNoRoom;
    /** The game announced last, or null; also when it could not be held: then it is the other one's turn. */
    private Game last;

    public GolemCalendar() {}

    public GolemCalendar(long next, long raid, long announced, int played, boolean toldNoRoom, String last) {
        this.next = next;
        this.raid = raid;
        this.announced = announced;
        this.played = Math.max(0, played);
        this.toldNoRoom = toldNoRoom;
        this.last = Game.TUG.name().equals(last) ? Game.TUG : Game.SNOW.name().equals(last) ? Game.SNOW : null;
    }

    public long next() { return next; }
    public long raid() { return raid; }
    public long announced() { return announced; }
    public int played() { return played; }
    public boolean toldNoRoom() { return toldNoRoom; }
    public Game last() { return last; }

    boolean isBegun() { return next >= 0; }

    /** The village has a golem: from now on the days count. */
    void begin(long day) {
        if (next < 0) next = day + EVERY;
    }

    boolean isDue(long day) { return next >= 0 && day >= next; }

    /** Raiders are here today. True when that is news. */
    boolean sawRaid(long day) {
        if (raid == day) return false;
        raid = day;
        return true;
    }

    /** The day of a raid and the one after it. */
    boolean isTiredOfRaiders(long day) { return raid >= 0 && day >= raid && day - raid <= 1; }

    boolean isAnnouncedFor(long day) { return announced == day; }

    void announce(long day, Game game) {
        announced = day;
        last = game;
    }

    void putOff() { announced = -1; }

    /** Today's: the one that was announced, or none any more; before that the one whose turn it is when both can be played, else the one that can. */
    Game choose(long day, boolean tug, boolean snow) {
        if (isAnnouncedFor(day) && last != null) return (last == Game.TUG ? tug : snow) ? last : null;
        if (tug && snow) return last == Game.TUG ? Game.SNOW : Game.TUG;
        return tug ? Game.TUG : snow ? Game.SNOW : null;
    }

    /** It was played to the end. */
    void held(long day) {
        next = day + EVERY;
        announced = -1;
        toldNoRoom = false;
        played++;
    }

    /** True the first time there is no room; again only after a day that was held. */
    boolean tellNoRoom() {
        if (toldNoRoom) return false;
        toldNoRoom = true;
        return true;
    }

    /** Asked for by a test or a player's command: due at once, whatever else is in the way. */
    public void dueNow(long day) {
        next = day;
        raid = -1;
        toldNoRoom = false;
    }
}
