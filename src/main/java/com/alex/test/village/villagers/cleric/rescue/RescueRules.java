package com.alex.test.village.villagers.cleric.rescue;

import java.util.List;

/**
 * The rules of a rescue: somebody a monster struck down lies on the ground for
 * a while instead of dying at once, and the cleric can still get him up.
 * Plain numbers and choices without a game class, so the simulator
 * ({@code tools/cleric/sim/RescueSim}) and the tests use the very rules the
 * game does. The numbers were chosen there; run it again after changing one.
 */
public final class RescueRules {

    /** How long somebody lies on the ground, and what every further hit takes off that. */
    public static final int GROUND_TICKS = 20 * 30;
    public static final int HIT_COST_TICKS = 20 * 3;
    /** Whether that clock stands still while the cleric is at work on him. */
    public static final boolean CLOCK_STOPS_FOR_CLERIC = true;
    /** Hits closer together than this count once, as for anybody else in Minecraft. */
    public static final int HIT_PAUSE_TICKS = 10;
    /** He only falls (and does not die) while a cleric could be with him in this time. */
    public static final int REACH_TICKS = 20 * 12;
    /** A cleric asleep comes from this near, in blocks: it has to wake and find its feet first. Counted as so much farther off. */
    public static final double ASLEEP_REACH = 25.0, ASLEEP_FARTHER = 15.0;
    /** The cleric's work on him until he is safe (the length of its clip), and the health he gets up with. */
    public static final int WORK_TICKS = 20 * 4;
    public static final float UP_HEALTH = 10f;
    /** Struck down by the Toller and got up with nobody's help. */
    public static final float SPARED_HEALTH = 6f;

    /** A cleric on the ground lies this long before it drinks a bottle of its own and gets up, if nothing stands over it. */
    public static final int BY_ITSELF_TICKS = 20 * 6;

    /** With somebody on his feet this close to him the monsters leave the fallen alone, as they would a dead man. */
    public static final double TURN_AWAY = 20.0;
    /** Monsters this close to the fallen count for the guards around him. */
    public static final double NEAR = 8.0;
    /** The guard over him stands this far out, on the side they come from, and hits what comes this close to the fallen. */
    public static final double STAND_OUT = 3.5;
    public static final double STAND_REACH = 4.0;
    /** From this many monsters near on, two guards stand over him. */
    public static final int TWO_GUARDS_FROM = 3;
    /** At most every third defender stands over somebody, but one always does while this many are on their feet: he fights from there. */
    public static final int DEFENDERS_PER_STANDER = 3, DEFENDERS_FOR_ONE = 2;
    /** Below this share of his health a guard is not picked for it, and below the second one another takes over. */
    public static final float FIT_TO_STAND = 0.5f, RELIEVED_AT = 0.3f;

    /** With nobody standing guard the cleric goes in once no monster is this close to the fallen. */
    public static final double CLEAR = 5.0;
    /** Never with one this close, unless it is busy hitting somebody else: then this close to the fallen, or nearer. */
    public static final double TOO_CLOSE = 4.0, BUSY_TOO_CLOSE = 2.0;

    private static final int DAY_TICKS = 24000;

    private RescueRules() {}

    /** Blocks a running cleric covers in a tick, and how much longer its way is than the straight line. */
    private static final double RUN = 0.28, DETOUR = 1.3;

    /** How long a cleric {@code distance} blocks off, as the crow flies, runs to somebody. */
    public static int routeTicks(double distance) {
        return (int) Math.ceil(distance * DETOUR / RUN);
    }

    public static boolean isNearEnough(double distance) {
        return routeTicks(distance) <= REACH_TICKS;
    }

    public static boolean isNearEnough(double distance, boolean asleep) {
        return isNearEnough(distance) && (!asleep || distance <= ASLEEP_REACH);
    }

    /** Ticks left on the ground after another hit. */
    public static int afterHit(int ticksLeft) {
        return ticksLeft - HIT_COST_TICKS;
    }

    /** How many guards should stand over one of the fallen. */
    public static int standersWanted(int monstersNear, int defendersUp, int standingElsewhere) {
        if (monstersNear <= 0 || defendersUp < DEFENDERS_FOR_ONE) return 0;
        int wanted = monstersNear >= TWO_GUARDS_FROM ? 2 : 1;
        return Math.max(0, Math.min(wanted, Math.max(1, defendersUp / DEFENDERS_PER_STANDER) - standingElsewhere));
    }

    /** A guard who might stand over the fallen. */
    public record Guard(double distance, float healthShare, boolean foeHasAnother) {}

    /** The one to send: near, fit, and best one whose own monster somebody else fights too. -1 when nobody fits. */
    public static int pickStander(List<Guard> guards) {
        int best = -1;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < guards.size(); i++) {
            Guard g = guards.get(i);
            if (g.healthShare() < FIT_TO_STAND) continue;
            double cost = g.distance() + (g.foeHasAnother() ? 0 : 10);
            if (cost < least) {
                least = cost;
                best = i;
            }
        }
        return best;
    }

    /**
     * Whether the cleric kneels down beside the fallen now.
     *
     * @param nearest the nearest monster to the fallen that has its hands free, in blocks
     * @param busy    the nearest one that is fighting somebody on his feet
     * @param guarded somebody stands over him
     */
    public static boolean mayGoIn(double nearest, double busy, boolean guarded) {
        return nearest >= (guarded ? TOO_CLOSE : CLEAR) && busy >= BUSY_TOO_CLOSE;
    }

    /** One of the fallen as the cleric sees him. {@code open}: it could kneel down beside him now. */
    public record Fallen(int ticksLeft, int routeTicks, boolean open) {
        public Fallen(int ticksLeft, int routeTicks) {
            this(ticksLeft, routeTicks, true);
        }
    }

    /** The one with the least time who can still be got up in time, or -1. One with a monster over him comes after all it can get at. */
    public static int pickFallen(List<Fallen> fallen) {
        int best = -1;
        for (int i = 0; i < fallen.size(); i++) {
            Fallen f = fallen.get(i);
            if (f.routeTicks() < 0 || f.routeTicks() + (CLOCK_STOPS_FOR_CLERIC ? 0 : WORK_TICKS) > f.ticksLeft()) continue;
            Fallen b = best < 0 ? null : fallen.get(best);
            if (b == null || (f.open() != b.open() ? f.open() : f.ticksLeft() < b.ticksLeft())) best = i;
        }
        return best;
    }

    /** Whether something of day {@code dayThen}, at game time {@code then}, still counts as today's: with the sun standing still a day ends all the same. */
    public static boolean isSameDay(long dayThen, long dayNow, long then, long now) {
        return dayThen == dayNow && now >= then && now - then < DAY_TICKS;
    }
}
