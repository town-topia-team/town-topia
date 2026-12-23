package com.alex.test.village.raid;

/**
 * What the Raiding Thief is up to (docs/features/raids/2026-12-22-raiding-thief.plan.md). Saved by name on the thief.
 *
 * <p>No Minecraft types: unit-tested on a plain JVM.
 */
public enum ThiefMood {
    /** At the camp, biding its time. */
    WAITING,
    /** On its way, still far from the houses: at a jog. */
    JOGGING,
    /** Near the houses: on tiptoe to a storage room. */
    SNEAKING,
    /** At a container, filling its bag. */
    STUFFING,
    /** Back to the camp at a run, fighting nobody. */
    FLEEING,
    /** Caught out: hands up, then the knife. */
    FOUND,
    /** Knife out, after whoever noticed it. */
    FIGHTING;

    /** Nobody has noticed it: guards, golems and pets leave it alone, and it makes no sound. */
    public boolean unseen() {
        return this == JOGGING || this == SNEAKING || this == STUFFING;
    }

    /** Someone coming too close starts a fight now. (Once it is filling its bag it only ever runs.) */
    public boolean fightsWhenSpotted() {
        return this == WAITING || this == JOGGING || this == SNEAKING;
    }

    /** Reads a saved name; WAITING when unknown. */
    public static ThiefMood byName(String name) {
        for (ThiefMood mood : values()) {
            if (mood.name().equals(name)) return mood;
        }
        return WAITING;
    }
}
