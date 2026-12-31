package com.alex.test.village.raid.toller;

/** What each step of his has more than the one before (docs/features/raids/2026-12-27-toller-raid.plan.md, the ten steps). No Minecraft in here, so it is tested. */
public final class TollerHarder {

    /** From these steps on: the Chain Catch, Under the Ground (once a raid), defenders among the called, two tolls in a row, false swings. */
    static final int CATCH_FROM = 3, UNDER_FROM = 5, DEFENDERS_FROM = 5, TWO_FROM = 6, FAKES_FROM = 7;
    /** From this step on a blow of his makes a player's ears ring ({@link TollerRinging}); at his first visit it only hurts. */
    private static final int RINGS_FROM = 2;
    /** One more is called from this step on. */
    private static final int ONE_MORE_FROM = 4;
    /** Health for one player. Step 1 has no health to lose, it is only written here. */
    private static final int[] HEALTH = {60, 80, 110, 180, 260, 380, 480};
    /** Of the tolls that may be followed at once by another so many are. Never after one that was followed or follows. */
    private static final float TWO_IN = 0.35F;
    /** Of all tolls so many are false swings first; the kind the village stopped most last time twice as often. Never two running. */
    private static final float FAKES = 0.22F;

    private TollerHarder() {}

    static double health(int step) {
        return HEALTH[Math.max(1, Math.min(HEALTH.length, step)) - 1];
    }

    /** Half hearts at that step for a blow that takes {@code first} at step 1 and {@code last} at step 7: the same bit more each time. */
    static float hurts(float first, float last, int step) {
        return first + (last - first) * (Math.max(1, Math.min(TollerSteps.LAST, step)) - 1) / (TollerSteps.LAST - 1);
    }

    static boolean rings(int step) {
        return step >= RINGS_FROM;
    }

    static int called(int most, int step) {
        return step >= ONE_MORE_FROM ? most + 1 : most;
    }

    /** Whether another toll comes right behind this one, which has rung. {@code wasSecond}: it came right behind one itself. */
    static boolean another(int step, boolean wasSecond, float luck) {
        return step >= TWO_FROM && !wasSecond && luck < TWO_IN;
    }

    /** Whether he stops short once in this swing. {@code feared}: the kind stopped most in his last raid here; {@code lastWas}: he did it the time before. */
    static boolean isFake(int step, boolean lastWas, boolean feared, float luck) {
        return step >= FAKES_FROM && !lastWas && luck < (feared ? 2 * FAKES : FAKES);
    }
}
