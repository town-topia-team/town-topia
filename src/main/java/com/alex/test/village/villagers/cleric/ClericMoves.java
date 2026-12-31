package com.alex.test.village.villagers.cleric;

import com.alex.test.animation.VillagerAnimationState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * The cleric's clips in ticks: how long each is, when something happens in it,
 * how one goes over into the next, and which throw comes up. Server and client
 * ask here, so the bottle leaves the hand that is drawn.
 *
 * <p>No Minecraft classes, so the JUnit tests can reach it; ClericClipsTest
 * holds the lengths against the shipped clips.
 */
public final class ClericMoves {

    /** Into a clip from anything else. */
    public static final int BLEND = WORK_BLEND_TICKS;
    /** Between two clips that meet in the same pose (the kneeling pair): only enough to hide a rounding. */
    public static final int JOIN = 2;

    /** Ticks into a throw's clip at which the bottle leaves the hand (0.9 s). */
    public static final int THROW_RELEASE = 18;
    /** Ticks into drinking at which the bottle is empty and the health comes (1.34 s). */
    public static final int DRINK_GULP = 27;
    /** Ticks into the blessing at which the arm sweeps over the guards (1.5 s). */
    public static final int BLESSING_SWEEP = 30;
    /** Ticks into pouring at which it runs into the stand (1.15 s), and for how long. */
    public static final int POUR_RUNS = 23, POUR_LASTS = 16;
    /** Ticks into packing at which the first and the second bottle are in the satchel. */
    public static final int PACK_FIRST = 16, PACK_SECOND = 33;
    /** Ticks into handing over at which the bottle is the other one's (1.5 s). */
    public static final int GIVE_GONE = 30;
    /** Ticks into the other one's taking it at which he has drunk it (2.75 s). */
    public static final int TAKE_GULP = 55;
    /** Ticks into the end of the prayer at which his arms are wide open (1.55 s). */
    public static final int PRAYER_OPEN = 31;
    /** Ticks into dropping things in the stand at which the wart and the melon are in it (1.06 s, 1.8 s). */
    public static final int DROP_FIRST = 21, DROP_SECOND = 36;
    /** Ticks into putting a potion away at which the lid goes up, it stands on the shelf (1.92 s), and the lid is pushed shut. */
    public static final int SHELF_OPEN = 26, SHELF_SET = 38, SHELF_SHUT = 51;
    /** Ticks into the angry throw at which the bottle leaves the hand (0.62 s). */
    public static final int HARD_RELEASE = 12;
    /** Ticks into drinking a potion of strength at which it is down (1.2 s). */
    public static final int GULP_DOWN = 24;
    /** Ticks into feeding somebody in bed at which the food is his (1.7 s), and at which he takes his first bite (2.7 s). */
    public static final int FEED_GONE = 34, FEED_BITE = 54;

    /**
     * The two sides of a pair start this far apart: the one that comes from standing needs the long blend, the other
     * already waits in its pose, and both clips must begin on the same tick (the kneeling patient first, then the
     * cleric taking him over; the cleric over somebody on the ground first, then that one).
     */
    public static final int PAIR_LAG = BLEND - JOIN;

    private static final List<VillagerAnimationState> THROWS = List.of(CLERIC_THROW_LOB, CLERIC_THROW_TOSS, CLERIC_THROW_HOP);
    /** Between pouring and packing, as often as the brew takes. */
    private static final List<VillagerAnimationState> BREWING = List.of(CLERIC_BREW_SHAKE, CLERIC_BREW_SNIFF, CLERIC_BREW_LIGHT);
    /** Awake in a sick bed, as long as it takes. */
    private static final List<VillagerAnimationState> IN_BED = List.of(PATIENT_BED_LOOK, PATIENT_BED_SIGH, PATIENT_BED_TRY);

    private ClericMoves() {}

    /** The clip's own length, without the blend into it. */
    public static int ticks(VillagerAnimationState state) {
        return switch (state) {
            case CLERIC_READY, DOWN_HOLD -> 80;
            case CLERIC_THROW_LOB, CLERIC_THROW_TOSS, CLERIC_THROW_HOP, CLERIC_TEND_CALL, CLERIC_TEND_DONE, PATIENT_UP -> 40;
            case CLERIC_TEND_TAKE, PATIENT_KNEEL -> 32;
            case CLERIC_TEND_WRAP, CLERIC_TEND_PRESS, PATIENT_HOLD, CLERIC_ANGEL, CLERIC_RESCUE_UP, DOWN_UP -> 48;
            case CLERIC_DRINK, CLERIC_BREW_SHAKE -> 52;
            case CLERIC_BREW_POUR, CLERIC_BREW_POUR_HIGH, CLERIC_BREW_SNIFF, CLERIC_BREW_LIGHT, CLERIC_BREW_PACK, CLERIC_BREW_PACK_HIGH, CLERIC_GIVE -> 56;
            case CLERIC_BLESSING -> 60;
            case CLERIC_FLINCH -> 26;
            case CLERIC_RESCUE_WORK, DOWN_TENDED, CLERIC_EXAMINE, CLERIC_PRAYER_BLESS -> 72;
            case PATIENT_TAKE -> 84;
            case DOWN_FALL -> 30;
            case DOWN_LIFTED_A, DOWN_LIFTED_B -> 24;
            case DOWN_CARRIED_A, DOWN_CARRIED_B -> 40;
            case DOWN_LAID_A, DOWN_LAID_B -> 18;
            case CLERIC_BED_TEND_L, CLERIC_BED_TEND_R, PATIENT_BED_TENDED_L, PATIENT_BED_TENDED_R -> 136;
            case CLERIC_BED_TEND_F, PATIENT_BED_TENDED_F -> 112;
            case CLERIC_BED_FEED, PATIENT_BED_SIGH -> 92;
            case PATIENT_BED_FED_L, PATIENT_BED_FED_R, PATIENT_BED_FED_F -> 156;
            case CLERIC_BREW_DROP, CLERIC_BREW_DROP_HIGH -> 72;
            case CLERIC_SHELF -> 64;
            case CLERIC_THROW_HARD -> 38;
            case PATIENT_GULP -> 60;
            case PATIENT_BED_IN, PATIENT_BED_OUT -> 40;
            case PATIENT_BED_LOOK -> 100;
            case PATIENT_BED_TRY -> 108;
            default -> 0;
        };
    }

    public static boolean isThrow(VillagerAnimationState state) {
        return THROWS.contains(state);
    }

    /** Whether {@code next} begins in the pose {@code last} ends in. */
    public static boolean meets(VillagerAnimationState last, VillagerAnimationState next) {
        return switch (next) {
            case CLERIC_TEND_TAKE -> last == CLERIC_TEND_CALL;
            case CLERIC_TEND_WRAP, CLERIC_TEND_PRESS, CLERIC_TEND_DONE ->
                    last == CLERIC_TEND_TAKE || last == CLERIC_TEND_WRAP || last == CLERIC_TEND_PRESS;
            case PATIENT_HOLD, PATIENT_UP -> last == PATIENT_KNEEL || last == PATIENT_HOLD;
            case CLERIC_RESCUE_UP -> last == CLERIC_RESCUE_WORK;
            // Taken up, carried and laid down take the long way in, on the same tick as the golem's own (tools/cleric, Carried.LATE).
            case DOWN_HOLD -> last == DOWN_FALL || last == DOWN_LAID_A || last == DOWN_LAID_B;
            case DOWN_TENDED -> last == DOWN_HOLD;
            case DOWN_UP -> last == DOWN_TENDED;
            case PATIENT_BED_LOOK, PATIENT_BED_SIGH, PATIENT_BED_TRY, PATIENT_BED_OUT -> last.isPatientInBed() && last != PATIENT_BED_OUT;
            default -> false;
        };
    }

    /**
     * Ticks from {@code last} into {@code next}. A visit to a bed breaks into whatever the patient does there, so both
     * take the long way in, on the same tick; lying back begins on the frame the body is laid in the bed.
     */
    public static int blend(VillagerAnimationState last, VillagerAnimationState next) {
        if (next == PATIENT_BED_IN) return 0;
        return meets(last, next) ? JOIN : BLEND;
    }

    /** Ticks {@code next} takes from its start, the blend out of {@code last} in front of it. */
    public static int whole(VillagerAnimationState last, VillagerAnimationState next) {
        return blend(last, next) + ticks(next);
    }

    /** Some moves in a new order each round, never the same one twice running: one deck per cleric. */
    public static final class Deck {
        private final List<VillagerAnimationState> all;
        private final List<VillagerAnimationState> left = new ArrayList<>();
        private VillagerAnimationState last;

        private Deck(List<VillagerAnimationState> all) {
            this.all = all;
        }

        public static Deck ofThrows() {
            return new Deck(THROWS);
        }

        public static Deck ofBrewing() {
            return new Deck(BREWING);
        }

        public static Deck ofLyingAwake() {
            return new Deck(IN_BED);
        }

        /** {@code random}: 0 to one less than it is given. */
        public VillagerAnimationState next(IntUnaryOperator random) {
            if (left.isEmpty()) {
                left.addAll(all);
                left.remove(last);
                VillagerAnimationState first = left.get(random.applyAsInt(left.size()));
                if (last != null) left.add(last);
                left.remove(first);
                return last = first;
            }
            return last = left.remove(random.applyAsInt(left.size()));
        }
    }
}
