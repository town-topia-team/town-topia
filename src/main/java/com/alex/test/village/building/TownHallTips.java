package com.alex.test.village.building;

import java.util.ArrayList;
import java.util.List;

/** What is wrong with a Town Hall and what would help, worked out from plain numbers: no Minecraft types, so it has a unit test. */
public final class TownHallTips {
    private TownHallTips() {}

    /** In the order they are shown: what stops the Mayor from sleeping well first, then ideas. */
    public enum Kind {
        /** The room or its door is broken: nothing else about it can be told. */
        NOT_READY(true),
        /** No bed anybody can get into stands in the hall. */
        NO_BED(true),
        /** The Mayor's bed was broken or is no longer in the room. */
        BED_GONE(true),
        /** The Mayor's bed stands, but every side of it is taken. */
        BED_BLOCKED(true),
        /** It sleeps on the hall floor tonight. */
        ON_FLOOR(true),
        /** It has not even a floor tile and waits standing. */
        STANDING(true),
        /** Too many were inside at once during the last day. */
        CROWDED(false),
        /** Enough of the ceiling is low to make the room feel small. */
        LOW_CEILING(false);

        private final boolean broken;

        Kind(boolean broken) { this.broken = broken; }

        /** Something that is wrong, not only something that would help. */
        public boolean broken() { return broken; }
    }

    /** {@code ready}: the room and its door are whole; {@code beds}: beds that stand there; {@code crowded}: how many were inside when it was too many, else 0. */
    public record Facts(boolean ready, int beds, boolean gone, boolean blocked, boolean onFloor, boolean standing, int crowded,
                        int lowTiles, int floorTiles) {}

    /** One low tile under a stair is nothing to tell: only from this share of the floor on, one in four. */
    private static final int LOW_SHARE = 4;

    public static List<Kind> of(Facts facts) {
        if (!facts.ready()) return List.of(Kind.NOT_READY);
        List<Kind> tips = new ArrayList<>();
        if (facts.beds() <= 0) {
            // Says why it lies on the floor, too.
            tips.add(Kind.NO_BED);
        } else {
            if (facts.gone()) tips.add(Kind.BED_GONE);
            if (facts.blocked()) tips.add(Kind.BED_BLOCKED);
            else if (facts.onFloor()) tips.add(Kind.ON_FLOOR);
        }
        if (facts.standing()) tips.add(Kind.STANDING);
        if (facts.crowded() > 0) tips.add(Kind.CROWDED);
        if (facts.lowTiles() > 0 && (facts.crowded() > 0 || facts.lowTiles() * LOW_SHARE >= facts.floorTiles())) tips.add(Kind.LOW_CEILING);
        return List.copyOf(tips);
    }
}
