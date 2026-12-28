package com.alex.test.animation;

import javax.annotation.Nullable;

/**
 * Client: a greeting made in passing: a clip of torso, head and arms once over the plain walk, on the gesture track. It is
 * let go at once while the arm comes down, or the legs would stand still for half a second; {@link HandBack} takes the
 * arms from there into the walk's swing.
 *
 * <p>No Minecraft types in here: it is unit tested (PassingMoveTest).
 */
public final class PassingMove {

    public static final int BLEND = 7;
    /** Let go so many ticks before the clip's end: the arm is nearly down and still moving. */
    static final int EARLY = 5;

    private enum Step { NONE, ON, DROP }

    private Step step = Step.NONE;
    private int ticks, drops;
    @Nullable private String clip;
    private boolean anew;

    public boolean idle() {
        return step == Step.NONE;
    }

    /** @param pace how fast it is made: 1 as the clip is */
    public void begins(String clip, int length, float pace) {
        this.clip = clip;
        drops = (int) Math.ceil((BLEND + length - EARLY) / pace - 1.0E-3);
        step = Step.ON;
        ticks = 0;
        anew = true;
    }

    /**
     * One client tick.
     *
     * @param walkPhase where the plain walk is in its loop, 0 to 1; NaN while nothing walks: the track eases out into the stand
     */
    public void tick(double walkPhase, boolean canShow) {
        if (step == Step.NONE) return;
        if (!canShow || Double.isNaN(walkPhase)) {
            step = Step.NONE;
            return;
        }
        ticks++;
        if (step == Step.DROP) {
            if (ticks >= 3) step = Step.NONE;               // let go, but not drawn
        } else if (ticks >= drops) {
            step = Step.DROP;
            ticks = 0;
        }
    }

    /** The clip over the walk now, or null. */
    @Nullable
    public String clip() {
        return step == Step.NONE ? null : clip;
    }

    /** Whether the greeting itself shows, not only the arms going down after it. */
    public boolean shows() {
        return step == Step.ON;
    }

    /** Once, on the first frame it is drawn: from its first picture. */
    public boolean takeAnew() {
        boolean was = anew;
        anew = false;
        return was;
    }

    /** Once, when it is to be let go with no easing out. */
    public boolean takeDrop() {
        if (step != Step.DROP) return false;
        step = Step.NONE;
        return true;
    }
}
