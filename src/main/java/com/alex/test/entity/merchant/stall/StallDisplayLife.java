package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.StallRoutine;

/** How long a stall display (and his sign) lasts: while its merchant is there and his goods are out, no longer. */
public final class StallDisplayLife {

    /**
     * Ticks a display or sign lingers past its time (he still there): a phase change reaches the client a tick after a
     * removal sent the same tick, so taking it away at once left a moment with it drawn nowhere (goods) or gone too
     * early (sign). Unseen meanwhile: their renderers go by his client-side phase.
     */
    public static final int LINGER_TICKS = 5;

    private StallDisplayLife() {}

    public static boolean shouldStay(boolean ownerPresent, StallRoutine.Phase ownerPhase) {
        return ownerPresent && ownerPhase.ordinal() >= StallRoutine.Phase.TRADING.ordinal()
                && ownerPhase.ordinal() <= StallRoutine.Phase.CLOSING.ordinal();
    }

    /** His sign by the door: from when he hangs it (SIGN_UP) until he has taken it down (SIGN_DOWN), while he is there. */
    public static boolean signShouldStay(boolean ownerPresent, StallRoutine.Phase ownerPhase) {
        return ownerPresent && ownerPhase.ordinal() >= StallRoutine.Phase.SIGN_UP.ordinal()
                && ownerPhase.ordinal() <= StallRoutine.Phase.SIGN_DOWN.ordinal();
    }

    /**
     * Whether his sign is drawn on the wall (client), by his phase as the client has it and the ticks since the client
     * saw that phase begin: from the moment his hand reaches the wall in the hang move ({@code touchTick} into it) until
     * that moment in the take-down move. The sign entity itself exists the whole sign-up move and lingers after.
     */
    public static boolean signOnWall(StallRoutine.Phase phase, int ticksInto, int touchTick) {
        return switch (phase) {
            case SIGN_UP -> ticksInto >= touchTick;
            case SIGN_DOWN -> ticksInto < touchTick;
            default -> phase.ordinal() > StallRoutine.Phase.SIGN_UP.ordinal()
                    && phase.ordinal() < StallRoutine.Phase.SIGN_DOWN.ordinal();
        };
    }
}
