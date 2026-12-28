package com.alex.test.village.golem;

/**
 * Who lent a hand when a golem was made; it takes after that villager. Beside whose magic woke it ({@link GolemWaker}).
 * Saved by name, sent by number: only ever add at the end.
 */
public enum GolemHelper {
    NONE, BLACKSMITH, ENCHANTER, CLERIC, BARD;

    public static GolemHelper byName(String name) {
        for (GolemHelper helper : values()) if (helper.name().equals(name)) return helper;
        return NONE;
    }

    public static GolemHelper byNumber(int number) {
        return number >= 0 && number < values().length ? values()[number] : NONE;
    }
}
