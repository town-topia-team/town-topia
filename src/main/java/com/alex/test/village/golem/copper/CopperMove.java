package com.alex.test.village.golem.copper;

/**
 * What a copper golem does with its whole body, asked for by the server and played by the clients (clip {@link #clip} in
 * {@code animations/copper_golem.animation.json}, which a test holds against these numbers). In ticks. Sent by number: only
 * add at the end. No Minecraft types, so it can be tested.
 */
public enum CopperMove {
    NONE(0, 0, Kind.ONCE),
    /** What it does when it has nothing to do, all equally likely. */
    LOOK_ROUND(0, 60, Kind.IDLE), HEAD_SPIN(0, 44, Kind.IDLE), POLISH(0, 70, Kind.IDLE), TAP_ROD(0, 50, Kind.IDLE),
    STRETCH(0, 50, Kind.IDLE), HOP(0, 30, Kind.IDLE), SIT(0, 140, Kind.IDLE),
    WAVE(0, 36, Kind.ONCE),
    /** Hands at a chest or at somebody; {@code does} is the tick the thing changes hands. */
    PICK_UP(12, 26, Kind.ONCE), PUT_IN(12, 26, Kind.ONCE), HAND_OVER(18, 40, Kind.ONCE), PRESS(10, 24, Kind.ONCE),
    /** Its first moments after the magic. */
    WAKE(0, 80, Kind.ONCE),
    /** It holds still while the Sculptor works on it; goes round until it is let go. */
    MEND_HOLD(0, 40, Kind.LOOP), MENDED(0, 36, Kind.ONCE),
    /** The scraper tickles; goes round until it is let go. */
    SCRAPED(0, 40, Kind.LOOP),
    /** A joint has got stuck and it knocks it loose; only when it {@link CopperAge#isStiff}. */
    STIFF(0, 50, Kind.IDLE),
    /** It gets slower, stiffens and stays so; the clip's last picture is one of {@link #POSES} statues ({@code freeze_0} ..). */
    FREEZE(0, 60, Kind.HOLD), THAW(0, 50, Kind.ONCE),
    /** Alarm: small, with its arms over its head; goes round. */
    COWER(0, 40, Kind.LOOP),
    /** Both arms up to somebody who hands it goods. */
    TAKE(26, 44, Kind.ONCE);

    public enum Kind { ONCE, IDLE, LOOP, HOLD }

    /** In how many ways it can freeze. */
    public static final int POSES = 4;

    public final int does, ticks;
    public final Kind kind;

    CopperMove(int does, int ticks, Kind kind) {
        this.does = does;
        this.ticks = ticks;
        this.kind = kind;
    }

    /** The clip's name; for {@link #FREEZE} one of its poses. */
    public String clip(int pose) {
        String name = name().toLowerCase(java.util.Locale.ROOT);
        return this == FREEZE ? name + "_" + pose : name;
    }

    /** Whether it ends by itself. */
    public boolean ends() {
        return kind == Kind.ONCE || kind == Kind.IDLE;
    }

    public static CopperMove byNumber(int number) {
        return number >= 0 && number < values().length ? values()[number] : NONE;
    }
}
