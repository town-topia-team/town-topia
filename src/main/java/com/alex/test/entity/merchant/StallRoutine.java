package com.alex.test.entity.merchant;

/**
 * The stall routine's steps (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md): at a room stall he
 * hangs his sign by the door first; he walks to his stand, unpacks, trades; with nobody near for a while he gets up
 * (the Mini off his box) and wanders, and comes back when someone comes near; told to close, he walks back to his
 * stand, packs up, takes his sign down and walks off. Not saved: a figure loaded from a save starts packed
 * ({@link Phase#NONE}).
 */
public final class StallRoutine {

    public enum Phase {
        NONE, TO_SIGN, SIGN_UP, WALK_IN, UNPACK, TRADING, RISE, WANDER, RETURN, CLOSING, PACK_UP, TO_SIGN_DOWN,
        SIGN_DOWN, WALK_OFF
    }

    /** Walking anywhere longer than this (30 s) counts as arrived: a spot he cannot reach never hangs the routine. */
    public static final int WALK_LIMIT_TICKS = 600;
    /** Nobody near for this long (5 s) and he leaves his stand to stroll. */
    public static final int IDLE_BEFORE_WANDER = 100;

    /**
     * Whether a beat still playing (a walking stumble, a trading wave) is stopped as this step begins: every step that
     * plays its own clip (sign, unpack, pack-up, getting up) or ends trading (the stroll).
     */
    public static boolean clearsBeats(Phase p) {
        return switch (p) {
            case SIGN_UP, SIGN_DOWN, UNPACK, PACK_UP, RISE, WANDER -> true;
            default -> false;
        };
    }

    /** Steps that wait while a seller talks to him: he is on his way, and stays where the seller caught him. */
    public static boolean waitsForTalk(Phase p) {
        return switch (p) {
            case TO_SIGN, WALK_IN, RETURN -> true;
            default -> false;
        };
    }

    private Phase phase = Phase.NONE;
    private Phase afterRise = Phase.WANDER;
    private int ticks, idle;
    private boolean sign, seated;
    /** A clip of his is playing at the counter (a tidy, a game's coin flip): he does not leave for a stroll till it ends. */
    private boolean busy;

    /** Set each tick before {@link #tick}: while busy he stays at his counter (he still strolls once it ends). */
    public void setBusy(boolean busy) { this.busy = busy; }

    public Phase phase() { return phase; }

    /** Ticks since the phase began. */
    public int ticksInPhase() { return ticks; }

    /** Whether his goods are out on the stall display (the pieces are not on him). */
    public boolean goodsOut() {
        return phase.ordinal() >= Phase.TRADING.ordinal() && phase.ordinal() <= Phase.CLOSING.ordinal();
    }

    /** Whether he is closing up: told to, and on his way through the steps that end his visit. */
    public boolean closing() {
        return phase == Phase.RISE ? afterRise == Phase.CLOSING : phase.ordinal() >= Phase.CLOSING.ordinal();
    }

    /**
     * Starts the visit.
     *
     * @param sign   a room stall with a wall for his sign: he hangs it first and takes it down last
     * @param seated he trades sitting (the Mini on his box), so he gets up before he walks
     */
    public void start(boolean sign, boolean seated) {
        this.sign = sign;
        this.seated = seated;
        set(sign ? Phase.TO_SIGN : Phase.WALK_IN);
    }

    /** The stall command again: closes up if his goods are out and he is not already; false (nothing changes) otherwise. */
    public boolean command() {
        switch (phase) {
            case TRADING -> leaveTrading(Phase.CLOSING);
            case RISE -> afterRise = Phase.CLOSING;
            case WANDER, RETURN -> set(Phase.CLOSING);
            default -> { return false; }
        }
        return true;
    }

    /**
     * Once a tick.
     *
     * @param arrived     he reached the spot he is walking to
     * @param someoneNear a player (or, later, the Tradesman) is near his stand
     * @param unpackTicks the length of this layout's unpack clip
     * @param packTicks   the length of this layout's pack-up clip
     */
    public void tick(boolean arrived, boolean someoneNear, MerchantKind kind, int unpackTicks, int packTicks) {
        ticks++;
        boolean walked = arrived || ticks >= WALK_LIMIT_TICKS;
        switch (phase) {
            case NONE -> { }
            case TO_SIGN -> { if (walked) set(Phase.SIGN_UP); }
            case SIGN_UP -> { if (ticks >= kind.signTicks()) set(Phase.WALK_IN); }
            case WALK_IN -> { if (walked) set(Phase.UNPACK); }
            case UNPACK -> { if (ticks >= unpackTicks) { idle = 0; set(Phase.TRADING); } }
            case TRADING -> {
                idle = someoneNear ? 0 : idle + 1;
                if (idle >= IDLE_BEFORE_WANDER && !busy) leaveTrading(Phase.WANDER);
            }
            case RISE -> { if (ticks >= kind.riseTicks()) set(afterRise); }
            case WANDER -> { if (someoneNear) set(Phase.RETURN); }
            case RETURN -> { if (walked) { idle = 0; set(Phase.TRADING); } }
            case CLOSING -> { if (walked) set(Phase.PACK_UP); }
            case PACK_UP -> { if (ticks >= packTicks) set(sign ? Phase.TO_SIGN_DOWN : Phase.WALK_OFF); }
            case TO_SIGN_DOWN -> { if (walked) set(Phase.SIGN_DOWN); }
            case SIGN_DOWN -> { if (ticks >= kind.signTicks()) set(Phase.WALK_OFF); }
            case WALK_OFF -> { if (walked) set(Phase.NONE); }
        }
    }

    private void leaveTrading(Phase next) {
        if (seated) {
            afterRise = next;
            set(Phase.RISE);
        } else {
            set(next);
        }
    }

    private void set(Phase next) {
        phase = next;
        ticks = 0;
    }
}
