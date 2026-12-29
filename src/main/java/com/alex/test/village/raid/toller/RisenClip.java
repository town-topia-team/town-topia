package com.alex.test.village.raid.toller;

/**
 * What a Risen does, chosen by the server; the clips are made by tools/toller/risen (never edited by hand). How it walks is no
 * clip of its own: standing, each client lays its walk in by how fast it goes.
 */
public enum RisenClip {
    STAND("stand", true, 80),
    /** Out of the ground, two ways: hand over hand, or back first. */
    CLIMB("climb", true, 60),
    HEAVE("heave", true, 60),
    CHOP("chop", false, 38),
    SWEEP("sweep", false, 40),
    SHOOT("shoot", false, 38),
    RELOAD("reload", false, 46),
    /** Off its feet, flat on its back, and up again. */
    THROWN("thrown", true, 96),
    /** Falling to pieces, two ways. The ground takes what is left. */
    COLLAPSE("collapse", true, 60),
    CRUMBLE("crumble", true, 60),
    SINK("sink", true, 46);

    private final String id;
    private final boolean byKind;
    private final int ticks;

    RisenClip(String id, boolean byKind, int ticks) {
        this.id = id;
        this.byKind = byKind;
        this.ticks = ticks;
    }

    /** Its name in the animation file; what the hands hold makes two of most of them. */
    public String id(boolean bow) {
        return byKind ? id + (bow ? "_bow" : "_axe") : id;
    }

    public int ticks() {
        return ticks;
    }

    public boolean isClimb() {
        return this == CLIMB || this == HEAVE;
    }

    public boolean isBlow() {
        return this == CHOP || this == SWEEP;
    }

    public boolean isEnd() {
        return this == COLLAPSE || this == CRUMBLE;
    }

    static RisenClip byIndex(int index) {
        return index >= 0 && index < values().length ? values()[index] : STAND;
    }

    static RisenClip byName(String name) {
        for (RisenClip one : values()) if (one.name().equals(name)) return one;
        return STAND;
    }
}
