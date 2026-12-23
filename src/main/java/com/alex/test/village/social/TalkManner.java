package com.alex.test.village.social;

/**
 * The way one villager makes his moves in a talk: how far his arms go, how fast, and what else the client must know to
 * draw them. Sent as one number with every move ({@link #next}), so a move keeps its manner to its end and the same move
 * made twice still starts afresh.
 *
 * @param small he keeps to himself: arms and head go {@link #SMALL_SIZE} of the way
 * @param pace  how fast
 * @param faces his body follows his facing at once: he has turned to the one he talks with
 */
public record TalkManner(boolean small, Pace pace, boolean faces) {

    /** SLOW is {@code WellbeingSystem.SAD_WORK_PACE}, the pace of everything a sad villager does. */
    public enum Pace {
        NORMAL(1f), SLOW(0.75f), LIVELY(1.1f);

        public final float speed;

        Pace(float speed) { this.speed = speed; }
    }

    /** How far from the rest pose the small moves go. Never more than 1: a clip's widest reach is as far as the arms may go. */
    public static final float SMALL_SIZE = 0.7f;

    private static final Pace[] PACES = Pace.values();
    private static final int SMALL = 4, FACES = 8, COUNT = 16;

    /** This manner as one number, another one than {@code before}. */
    public int next(int before) {
        return (before & -COUNT) + COUNT
                | pace.ordinal() | (small ? SMALL : 0) | (faces ? FACES : 0);
    }

    public static float speed(int style) { return PACES[Math.min(style & 3, PACES.length - 1)].speed; }
    public static float size(int style) { return (style & SMALL) != 0 ? SMALL_SIZE : 1f; }
    public static boolean faces(int style) { return (style & FACES) != 0; }
}
