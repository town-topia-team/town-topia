package com.alex.test.village.golem;

/**
 * What a snow golem of a village does with its whole body, asked for by the server and drawn by the clients
 * ({@code SnowGolemPoses}, which a test holds against these numbers). In ticks. Sent by number: only add at the end.
 */
public enum SnowMove {
    NONE(0, 0),
    /** Three ways to throw a snowball; {@code does} is the tick it leaves the hand. */
    THROW_OVER(5, 14),
    THROW_UNDER(6, 15),
    THROW_TURN(7, 18),
    /** The ice block, lifted with both arms and thrown from over the head. */
    ICE(14, 28),
    /** Its first moments: a shiver, a stretch, a look at its own arms. */
    WAKE(0, 70),
    /** It holds still while snow is patted onto it; goes round until it is let go. */
    PATTED(0, 40),
    /** Good as new: a shake and a hop. */
    MENDED(0, 30);

    public final int does, ticks;

    SnowMove(int does, int ticks) {
        this.does = does;
        this.ticks = ticks;
    }

    public boolean isThrow() {
        return this == THROW_OVER || this == THROW_UNDER || this == THROW_TURN;
    }

    public static SnowMove byNumber(int number) {
        return number >= 0 && number < values().length ? values()[number] : NONE;
    }
}
