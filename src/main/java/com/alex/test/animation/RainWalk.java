package com.alex.test.animation;

import com.alex.test.village.brain.YawnWalk;

import javax.annotation.Nullable;

/**
 * Client: how somebody walks in the rain: an arm over the head, or shoulders up and fists at the coat, over the plain walk
 * (torso, head and arms only, on the gesture track like the yawn on the way to bed). Nothing is sent, and the walk itself is
 * never touched.
 *
 * <p>Easing such a clip out over the walk holds the legs still for half a second (see {@link YawnWalk}). So once it is dry
 * the arms first go down into {@link #END}, a still picture of the arms at rest, and that is let go as soon as they are down;
 * {@link HandBack} takes them into the walk's swing. Stopping in the rain needs none of that: it eases out into the stand.
 *
 * <p>No Minecraft types in here: it is unit tested (RainWalkTest).
 */
public final class RainWalk {

    public static final String ARM = "rain_walk_arm", HUNCH = "rain_walk_hunch", END = "rain_walk_end";
    /** Blend into each of the three, in ticks. */
    public static final int BLEND = 8;
    /** Walking in the rain for this long before the arm goes up: not for one step between two roofs. */
    static final int AFTER = 12;

    private static final long SALT = 0x57A4_D000_0021L;

    private enum Step { NONE, ON, ENDING, DROP }

    private Step step = Step.NONE;
    private int ticks, wet;
    @Nullable private String kind;
    private boolean anew;

    /** The way it goes in the rain this half minute; null: just walks. A third each, with a tool in the hand no fists at the coat. */
    @Nullable
    static String kind(StandStyle.Who who, long gameTime) {
        if (who.shield() || who.child() || who.sad() || who.bow()) return null;
        return switch ((int) Math.floorMod(StandStyle.roll(who.id(), SALT, StandStyle.slot(who.id(), gameTime)), 3L)) {
            case 0 -> ARM;
            case 1 -> who.tool() ? ARM : HUNCH;
            default -> null;
        };
    }

    /** Nothing on and no rain: asked first, every tick for every villager. */
    public boolean idle(boolean raining) {
        return step == Step.NONE && !raining && wet == 0;
    }

    /**
     * One client tick.
     *
     * @param walkPhase where the plain walk is in its loop, 0 to 1; NaN while something else moves the legs, or nothing does
     * @param canShow   false where nothing else may lie over the walk: it ends there
     */
    public void tick(StandStyle.Who who, long gameTime, double walkPhase, boolean canShow) {
        boolean walks = canShow && !Double.isNaN(walkPhase);
        wet = walks && who.wet() ? Math.min(wet + 1, AFTER) : 0;
        if (!walks) {
            step = Step.NONE;
            return;
        }
        ticks++;
        switch (step) {
            case NONE -> {
                if (wet < AFTER) return;
                wet = 0;                        // this half minute's way is to just walk: asked again a little later
                kind = kind(who, gameTime);
                if (kind == null) return;
                step = Step.ON;
                anew = true;
            }
            case ON -> {
                // A tool came into the hand that held the coat, or a shield onto the arm.
                boolean fits = !who.shield() && !(who.tool() && HUNCH.equals(kind));
                if (who.wet() && fits) return;
                step = Step.ENDING;
                ticks = 0;
            }
            case ENDING -> {
                if (ticks < BLEND) return;
                step = Step.DROP;
                ticks = 0;
            }
            case DROP -> {
                if (ticks >= 3) step = Step.NONE;           // let go, but not drawn
            }
        }
    }

    /** The clip that lies over the walk now, or null. */
    @Nullable
    public String clip() {
        return switch (step) {
            case NONE -> null;
            case ON -> kind;
            case ENDING, DROP -> END;
        };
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
