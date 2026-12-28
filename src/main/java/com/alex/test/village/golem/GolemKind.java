package com.alex.test.village.golem;

import java.util.List;

/**
 * The kinds of golem a Golem Sculptor makes, each with its blocks in the order they are stacked. Saved by name; anything
 * written before there were kinds is iron. No Minecraft types, so it can be tested.
 */
public enum GolemKind {
    IRON(GolemPart.Cell.IRON, GolemPart.LEGS, GolemPart.BODY, GolemPart.RIGHT_ARM, GolemPart.LEFT_ARM, GolemPart.HEAD),
    SNOW(GolemPart.Cell.SNOW, GolemPart.LEGS, GolemPart.BODY, GolemPart.HEAD),
    /** One block high, with the pumpkin right on top: as small as the golem that comes out of it. */
    COPPER(GolemPart.Cell.COPPER, GolemPart.LEGS, GolemPart.LOW_HEAD);

    /** What all of it but the head is made of. */
    public final GolemPart.Cell body;
    public final List<GolemPart> parts;

    GolemKind(GolemPart.Cell body, GolemPart... parts) {
        this.body = body;
        this.parts = List.of(parts);
    }

    /** The how manieth block this one is, counted from 0; below 0 for one this kind does not have. */
    public int index(GolemPart part) {
        return parts.indexOf(part);
    }

    /** The pumpkin. */
    public GolemPart head() {
        return parts.get(parts.size() - 1);
    }

    public static GolemKind byName(String name) {
        for (GolemKind kind : values()) if (kind.name().equals(name)) return kind;
        return IRON;
    }

    public static GolemKind byNumber(int number) {
        return number > 0 && number < values().length ? values()[number] : IRON;
    }
}
