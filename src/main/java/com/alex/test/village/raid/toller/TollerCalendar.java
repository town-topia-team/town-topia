package com.alex.test.village.raid.toller;

import java.util.function.DoubleSupplier;

/**
 * One village's days with him: which day he comes, the tolls from noon to dusk, and how hard he is. Asked about once a second
 * ({@link #ask}); whoever asks does what it answers. No Minecraft in here.
 */
public final class TollerCalendar {

    public enum Answer {
        NOTHING,
        /** One more toll from far off: {@link #tolled}. */
        TOLL,
        /** Dusk: he climbs out now. Answered until {@link #risen} or {@link #waitsADay}. */
        RISE
    }

    /** What holds at the moment of asking. {@code allowed}: raids are on, not peaceful, the Mayor was met; {@code free}: no other village has him, and no other raid is on here. */
    public record Now(long day, long clock, boolean playerInside, int grown, boolean allowed, boolean free) {}

    private static final long NONE = -1;

    private long nextDay = NONE;
    /** The day he was first due and could not come; kept while he is put off from day to day. */
    private long due = NONE;
    /** The day whose noon tolls have begun, and how many have rung. */
    private long tollDay = NONE;
    private int tolled;
    private int step = 1, wins, losses;
    /** The day and the clock when it was asked last, and whether the clock stands still; not saved. */
    private long lastDay = NONE, lastClock = NONE;
    private boolean stands;
    /** He does not wait for dusk this time ({@link #comesNow}); not saved. */
    private boolean hurried;

    public Answer ask(Now now, DoubleSupplier dice) {
        // The day goes on while the clock stands (no daylight cycle): noon never comes, so any time is as good.
        if (now.day() != lastDay && lastDay != NONE) stands = now.clock() == lastClock;
        else if (now.clock() != lastClock) stands = false;
        lastDay = now.day();
        lastClock = now.clock();
        if (nextDay == NONE) {
            if (!now.allowed() || now.grown() < TollerSchedule.GROWN) return Answer.NOTHING;
            nextDay = TollerSchedule.begins(now.day(), dice.getAsDouble());
        }
        if (isTolling()) return goesOn(now);
        if (now.day() < nextDay) return Answer.NOTHING;
        if (due == NONE) due = nextDay;
        // The day has come. Noon is one hour long; who is not there then is not visited today.
        if (now.clock() < TollerSchedule.NOON && !stands) return Answer.NOTHING;
        boolean noon = stands || now.clock() < TollerSchedule.NOON + TollerSchedule.HOUR;
        if (noon && now.playerInside() && now.allowed() && now.free() && now.grown() > 0) {
            tollDay = now.day();
            tolled = 1;
            return Answer.TOLL;
        }
        if (!noon) nextDay = TollerSchedule.waits(now.day());
        return Answer.NOTHING;
    }

    /** From the first toll on he comes, whether anybody stays or not. */
    private Answer goesOn(Now now) {
        if (!now.allowed()) {
            // Peaceful, or switched off: this time is off, not a win.
            waitsADay(now.day());
            return Answer.NOTHING;
        }
        // The night was skipped, or the clock set on: he does not miss it.
        if (hurried || now.day() > tollDay || now.clock() >= TollerSchedule.DUSK && !stands) return now.free() ? Answer.RISE : Answer.NOTHING;
        int due = TollerSchedule.tolls(now.clock());
        if (due <= tolled) return Answer.NOTHING;
        // After a jump of the clock only the last of them sounds.
        tolled = due;
        return Answer.TOLL;
    }

    /** He is here. The next day is set when it is decided. */
    public void risen() {
        hurried = false;
        due = NONE;
        tollDay = NONE;
        tolled = 0;
        nextDay = Long.MAX_VALUE;
    }

    /** He could not come today after all. */
    public void waitsADay(long today) {
        hurried = false;
        tollDay = NONE;
        tolled = 0;
        nextDay = TollerSchedule.waits(today);
    }

    /** A raid of his is over. {@code own}: his fixed day; one called by a Bad Omen leaves step and day alone. */
    public void decided(long today, boolean won, int grown, boolean own, double dice) {
        if (won) wins++;
        else losses++;
        if (!own) return;
        step = TollerSteps.next(step, won, grown);
        nextDay = TollerSchedule.next(today, dice);
    }

    /** Off without an end (called off by an operator, no way to the village): a full gap, the step stays. */
    public void calledOff(long today, double dice) {
        hurried = false;
        due = NONE;
        tollDay = NONE;
        tolled = 0;
        nextDay = TollerSchedule.next(today, dice);
    }

    /** Days nobody lived through do not bring him nearer. */
    public void shift(long days) {
        if (days <= 0) return;
        if (nextDay != NONE && nextDay != Long.MAX_VALUE) nextDay += days;
        if (tollDay != NONE) tollDay += days;
        if (due != NONE) due += days;
    }

    public boolean isTolling() {
        return tollDay != NONE;
    }

    /** He was on his way or here when it was saved, and is not here any more: nothing of his is lost, he comes again after a gap. */
    public boolean isAwaiting() {
        return nextDay == Long.MAX_VALUE;
    }

    /** The day he tolls from noon on. */
    public long tollDay() {
        return tollDay;
    }

    /** For trying it out: his next day is this one. */
    public void comesOn(long day) {
        if (isTolling() || isAwaiting()) return;
        due = NONE;
        nextDay = day;
    }

    /** For trying it out: today is his day, and dusk for him whatever the clock says. The next {@link #ask} says RISE; all after it is as on a day of his own. */
    public void comesNow(long day) {
        due = NONE;
        nextDay = day;
        tollDay = day;
        tolled = TollerSchedule.tolls(TollerSchedule.DUSK);
        hurried = true;
    }

    /** He was due already and has only been put off. */
    public boolean isDue() {
        return due != NONE;
    }

    /** Since when this village waits for him: of two, the longer one goes first. */
    public long due() {
        return due == NONE ? nextDay : due;
    }

    public int tolled() {
        return tolled;
    }

    public long nextDay() {
        return nextDay;
    }

    public int step(int grown) {
        return TollerSteps.now(step, grown);
    }

    public int wins() {
        return wins;
    }

    public int losses() {
        return losses;
    }

    public long[] save() {
        return new long[] {nextDay, tollDay, tolled, step, wins, losses, due};
    }

    public void load(long[] was) {
        if (was.length < 6) return;
        nextDay = was[0];
        tollDay = was[1];
        tolled = (int) was[2];
        step = Math.max(1, Math.min(TollerSteps.LAST, (int) was[3]));
        wins = (int) was[4];
        losses = (int) was[5];
        due = was.length > 6 ? was[6] : NONE;
    }
}
