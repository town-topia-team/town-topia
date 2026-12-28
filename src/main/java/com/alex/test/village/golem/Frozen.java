package com.alex.test.village.golem;

/**
 * How long somebody is frozen, counted in its own age, so a game that stands still thaws nobody. Kept on both sides:
 * the server for who may move, the client to hold the picture still. No Minecraft types, so it can be tested.
 */
public final class Frozen {

    private int from = Integer.MIN_VALUE, until = Integer.MIN_VALUE;
    /** Ticks its clips have lost to earlier times in the ice. */
    private int lost;
    private boolean clear;

    public void freeze(int age, int ticks, boolean clearIce) {
        lost += stoodStill(age);
        from = age;
        until = age + Math.max(0, ticks);
        clear = clearIce;
    }

    /** Out of the ice now, whatever was left of it. */
    public void thaw(int age) {
        if (isFrozen(age)) until = age;
    }

    public boolean isFrozen(int age) {
        return age >= from && age < until;
    }

    public int left(int age) {
        return isFrozen(age) ? until - age : 0;
    }

    public int since(int age) {
        return isFrozen(age) ? age - from : 0;
    }

    public boolean isClear() {
        return clear;
    }

    /** Out of the ice for less than this: it cannot be frozen again yet. False for one that never was. */
    public boolean thawedWithin(int age, int ticks) {
        return until != Integer.MIN_VALUE && age - until < ticks;
    }

    private int stoodStill(int age) {
        return from == Integer.MIN_VALUE ? 0 : Math.max(0, Math.min(age, until) - from);
    }

    /** Its age as its moves count it: standing still while it is frozen, going on from there. */
    public int clock(int age) {
        return age - lost - stoodStill(age);
    }
}
