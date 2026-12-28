package com.alex.test.animation;

import com.alex.test.village.villagers.guard.GuardBalance;
import software.bernie.geckolib.animation.RawAnimation;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;

/**
 * Which of a guard's or captain's own clips shows now (guard.animation.json, made in tools/guard, 12-22): the blows, the ready
 * stance, the two shield stances with their raise and jolt, the duty gestures, the run with the sword. One per villager, client
 * side; {@code NpcEntity}'s tracks ask it, several times a frame, so asking twice in one tick must give the same answer.
 *
 * <p>Every clip here keys the sword in the fist ({@code axe_hold}) and the shield on the arm ({@code shield}); anything else a
 * guard plays leaves both to {@code client.GuardHold}, which eases between the two.
 */
public final class GuardClips {
    /** The animation file, next to base_villager's. */
    public static final String FILE = "animations/guard.animation.json";
    /** What every clip name in it starts with. */
    public static final String PREFIX = "guard_";

    public static final RawAnimation READY = RawAnimation.begin().thenLoop("guard_ready");
    public static final RawAnimation STAND_OVER = RawAnimation.begin().thenLoop("guard_stand_over");
    public static final RawAnimation RUN = RawAnimation.begin().thenLoop("guard_run_sword");
    public static final RawAnimation LOOK = once("guard_look");
    public static final RawAnimation SALUTE = once("guard_salute");
    /** The war cry, and the same for one with no shield to beat on. */
    public static final RawAnimation CRY = once("guard_cry"), CRY_BARE = once("guard_cry_bare");
    public static final RawAnimation KICK = once("guard_kick");

    private static final Map<GuardSwing, RawAnimation> SWINGS = new EnumMap<>(GuardSwing.class);
    private static final Map<GuardSwing, RawAnimation> SWINGS_WALKING = new EnumMap<>(GuardSwing.class);
    static {
        for (GuardSwing s : GuardSwing.values()) {
            SWINGS.put(s, once(s.clip));
            if (s.movable) SWINGS_WALKING.put(s, once(s.walkClip()));
        }
    }

    /** What the raised shield is doing: coming up, taking a blow, or just held. */
    private enum Shield { RAISE, JOLT, HOLD }

    /**
     * [close guard, high cover][raise, jolt, hold][standing, walking]. Each a clip of its own, swapped here when it is over:
     * chained in one RawAnimation, GeckoLib blends into the second clip from the pose BEFORE the first, so the shield came up,
     * dropped and came up again.
     */
    private static final RawAnimation[][][] SHIELDS = new RawAnimation[2][3][2];
    static {
        for (int high = 0; high < 2; high++) for (int walk = 0; walk < 2; walk++) {
            String stance = PREFIX + (high == 1 ? "high_" : "close_"), end = walk == 1 ? "_walk" : "";
            SHIELDS[high][Shield.RAISE.ordinal()][walk] = once(stance + "raise" + end);
            SHIELDS[high][Shield.JOLT.ordinal()][walk] = once(stance + "jolt" + end);
            SHIELDS[high][Shield.HOLD.ordinal()][walk] = RawAnimation.begin().thenLoop(stance + "hold" + end);
        }
    }

    /** The coil at his left hip, held alive while the cut back may still follow. */
    private static final RawAnimation LEFT_HOLD = RawAnimation.begin().thenLoop("guard_left_hold");

    private static RawAnimation once(String clip) { return RawAnimation.begin().thenPlayAndHold(clip); }

    // ---- The blow on screen
    private boolean swingSeen;
    private int swingSequence;
    @Nullable private GuardSwing swing;
    private int swingBlend = GuardSwing.BLEND;
    /** He walked off once this blow was over: it does not come back when he stops. */
    private boolean walkedOff;
    /** Tick the blow on screen is over, by its own pace. */
    private double swingEndsAt = Double.NEGATIVE_INFINITY;

    /**
     * The clip of the blow {@code sequence} stands for. A new sequence is a new blow: whether it carries on from the last one
     * is settled there and kept to its end. Null once it is over and he has walked off, so the legs are free to walk.
     *
     * @param pace the clip's speed before {@link #swingPace}, to know when it will be over
     */
    @Nullable
    public RawAnimation swing(int sequence, int tick, boolean moving, double pace) {
        if (!swingSeen || sequence != swingSequence) {
            GuardSwing next = GuardSwing.forSequence(sequence);
            boolean carriesOn = swing != null && !walkedOff && swing.endsLeft == next.startsLeft
                    && Math.abs(tick - swingEndsAt) <= GuardSwing.CHAIN_GAP_TICKS;
            swingSeen = true;
            swingSequence = sequence;
            swing = next;
            walkedOff = false;
            swingBlend = carriesOn ? GuardSwing.CHAIN_BLEND : GuardSwing.BLEND;
            swingEndsAt = tick + (swingBlend + GuardSwing.CLIP_TICKS) / Math.max(0.05, pace * GuardSwing.blendPace(swingBlend));
        }
        if (tick > swingEndsAt) {
            if (moving) walkedOff = true;
            if (walkedOff) return null;
            if (swing.endsLeft) {
                swingBlend = 0;   // it starts on the very pose the blow ended on
                return LEFT_HOLD;
            }
        }
        return GuardSwing.stepsIn(sequence) ? SWINGS_WALKING.get(swing) : SWINGS.get(swing);
    }

    /** The blend in of the blow on screen, in clip ticks. */
    public int swingBlend() { return swingBlend; }

    /** What the blow's speed is multiplied by so its blend in does not make it late. */
    public float swingPace() { return GuardSwing.blendPace(swingBlend); }

    // ---- The raised shield
    private boolean shieldShown, shieldHigh, shieldWalking;
    private Shield shield = Shield.HOLD;
    private int shieldSince, shieldSequence;
    /** The hold came straight from the end of a raise or a jolt. */
    private boolean handedOver;
    /** The jolt clips' length and blend in, in ticks. */
    private static final int JOLT_TICKS = 7, JOLT_BLEND = 1;

    /**
     * The raised shield's clip: the raise, then the living hold; a jolt whenever the work sequence moves on while it is up (a
     * blow landed on it, {@code NpcEntity.joltShield}). Changing stance, or setting off or stopping, goes to the hold alone,
     * so the shield does not dip and come up again.
     */
    public RawAnimation shield(boolean high, boolean walking, int sequence, int tick) {
        if (!shieldShown) {
            shield = Shield.RAISE;
            shieldSince = tick;
        } else if (sequence != shieldSequence) {
            shield = Shield.JOLT;
            shieldSince = tick;
        } else if (shield != Shield.HOLD && tick - shieldSince > (shield == Shield.JOLT ? JOLT_BLEND + JOLT_TICKS
                : GuardBalance.SHIELD_RAISE_SHOW_TICKS)) {
            shield = Shield.HOLD;
            handedOver = high == shieldHigh && walking == shieldWalking;   // the hold starts on the pose the raise ended on
        } else if (high != shieldHigh || walking != shieldWalking) {
            shield = Shield.HOLD;   // up already or on its way: straight to the other stance, or the other legs
            handedOver = false;
        }
        shieldShown = true;
        shieldSequence = sequence;
        shieldHigh = high;
        shieldWalking = walking;
        return SHIELDS[high ? 1 : 0][shield.ordinal()][walking ? 1 : 0];
    }

    /** Whether a shield clip is the one on screen. */
    public boolean shieldUp() { return shieldShown; }

    /** The shield is down: the next time it shows it is raised anew. */
    public void shieldDown() { shieldShown = false; }

    /** The shield clip's blend in, in ticks: quick up, almost none for a jolt, none from the raise's end into the hold. */
    public int shieldBlend() {
        return shield == Shield.JOLT ? JOLT_BLEND : shield == Shield.HOLD && handedOver ? 0 : GuardBalance.SHIELD_BLEND_TICKS;
    }
}
