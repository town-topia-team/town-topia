package com.alex.test.village.golem;

/** Whose magic woke a golem. Saved and sent by name; NONE is a golem from before, or one woken without magic. */
public enum GolemWaker {
    NONE, DRUID, MAGE;

    public static GolemWaker byName(String name) {
        for (GolemWaker waker : values()) if (waker.name().equals(name)) return waker;
        return NONE;
    }
}
