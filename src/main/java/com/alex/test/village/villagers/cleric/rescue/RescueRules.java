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
    /** He only falls (and does not die) while a cleric could be with him in this time, or with a player near ({@link #falls}). */
    public static final int REACH_TICKS = 20 * 12;
    /** A cleric asleep comes from this near, in blocks: it has to wake and find its feet first. Counted as so much farther off. */
    public static final double ASLEEP_REACH = 25.0, ASLEEP_FARTHER = 15.0;
    /** The cleric's work on him until he is safe (the length of its clip), and the health he gets up with. */
    public static final int WORK_TICKS = 20 * 4;
    public static final float UP_HEALTH = 10f;
    /** Below this share of his health a defender who was got up today does not go back into the fight. */
    public static final float SAVED_FIGHTS_FROM = 0.5f;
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

    /**
     * He falls as well while a player is this near, whatever that one has on him: he could fetch something the village
     * made to help. Whether anybody guards him then is up to {@link #isWorthGuarding}.
     */
    public static final double PLAYER_NEAR = 48.0;

    /** With less time than this left the players are not called any more ({@link #callsPlayers}): none of them would get there. */
    public static final int PLAYER_TICKS = 20 * 5;

    private static final int DAY_TICKS = 24000;

    // ---- an iron golem that carries him to a quiet place (golems release G, 12-30) ----

    /** His clock stands still in its arms, for this long at most. */
    public static final int CARRIED_TICKS = 20 * 15;
    /** Until he is off the ground, and until he lies there again: the golem's clips (GolemMove RESCUE_*). */
    public static final int GOLEM_LIFT = 32, GOLEM_LAY = 26;
    /** Not worth taking up for less than so many blocks: the nearest place it looks for. */
    public static final double CARRY_LEAST = 8.0;
    /** How far it is from monsters where the golem lays him down, and how far off it comes for him. */
    public static final double QUIET = 12.0, GOLEM_COMES = 40.0;
    /** Below this share of its health a golem does not go for him. */
    public static final float GOLEM_FIT = 0.4f;
    /** This many defenders on their feet (or another golem) fight on meanwhile. */
    public static final int FIGHT_ON = 2;
    /** The cleric is as good as there: the golem leaves him to it. */
    public static final int CLERIC_THERE_TICKS = 40;
    /** Blocks a running golem covers in a tick, straight way counted with the same detour as the cleric's. */
    private static final double GOLEM_RUN = 0.16;

    /** How long a golem takes for {@code distance} blocks as the crow flies. */
    public static int golemTicks(double distance) {
        return (int) Math.ceil(distance * DETOUR / GOLEM_RUN);
    }

    /** What is left of his time once a golem {@code toHim} blocks off has carried him {@code carried} blocks and laid him down. */
    public static int leftWhenLaid(int left, double toHim, double carried) {
        return left - golemTicks(toHim) - Math.max(0, GOLEM_LIFT + golemTicks(carried) + GOLEM_LAY - CARRIED_TICKS);
    }

    /**
     * Whether a golem may still take up somebody golems have borne for {@code borneFor} ticks since he fell and had to put down on the way: only while
     * his clock would stand still for a whole short carry. So it never stands still for more than {@link #CARRIED_TICKS} in all, however often that happens.
     */
    public static boolean mayBeBorneAgain(int borneFor) {
        return isBorneInTime(borneFor, CARRY_LEAST);
    }

    /** Whether his clock stands still for a whole carry over {@code carried} blocks, golems having had him for {@code borneFor} ticks before. */
    private static boolean isBorneInTime(int borneFor, double carried) {
        return borneFor + GOLEM_LIFT + golemTicks(carried) + GOLEM_LAY <= CARRIED_TICKS;
    }

    /** Whether the cleric, {@code clericTicks} from the place he is laid down at, is there before his time is up. It sets out when the golem does. */
    public static boolean golemMakesIt(int left, double toHim, double carried, int clericTicks) {
        int then = leftWhenLaid(left, toHim, carried);
        return then > 0 && clericTicks <= golemTicks(toHim) + GOLEM_LIFT + golemTicks(carried) + GOLEM_LAY + then - PLAYER_TICKS;
    }

    /** The same for one golems have borne for {@code borneFor} ticks before: a later carry goes only as far as his clock still stands still for. */
    public static boolean golemMakesIt(int left, double toHim, double carried, int clericTicks, int borneFor) {
        return (borneFor <= 0 || isBorneInTime(borneFor, carried)) && golemMakesIt(left, toHim, carried, clericTicks);
    }

    /** Too far from any cleric to be saved by it alone: whether a golem that brings him to meet it changes that, wherever they meet. */
    public static boolean golemAndClericSave(int left, double golemOff, double clericOff) {
        return golemAndClericSave(left, golemOff, clericOff, 0);
    }

    /** {@code borneFor}: ticks golems have had him before. */
    public static boolean golemAndClericSave(int left, double golemOff, double clericOff, int borneFor) {
        if (golemOff > GOLEM_COMES) return false;
        for (double carried = CARRY_LEAST; carried <= GOLEM_COMES; carried += 4) {
            if (golemMakesIt(left, golemOff, carried, routeTicks(Math.max(0, clericOff - carried)), borneFor)) return true;
        }
        return false;
    }

    /**
     * Whether a golem goes for him: monsters are round him, or the cleric is so far off that without a golem he would not have fallen but died.
     *
     * @param clericTicks how long the cleric runs to him; {@link Integer#MAX_VALUE} for none
     * @param clericBusy  it kneels beside him already
     */
    public static boolean golemGoes(int monstersNear, int clericTicks, boolean clericBusy, int left) {
        if (clericBusy) return false;
        return monstersNear > 0 ? clericTicks > CLERIC_THERE_TICKS || monstersNear > 1 : clericTicks > Math.min(left, REACH_TICKS);
    }

    /** Whether the others can do without it: no monster about, another golem, or enough defenders. */
    public static boolean canBeSpared(boolean monsters, int otherGolems, int defendersUp) {
        return !monsters || otherGolems > 0 || defendersUp >= FIGHT_ON;
    }

    private RescueRules() {}

    /** Whether somebody a monster struck down falls, and does not die at once: somebody could still get him up. */
    public static boolean falls(boolean clericInReach, boolean hasOwnBottle, double nearestPlayer) {
        return clericInReach || hasOwnBottle || nearestPlayer <= PLAYER_NEAR;
    }

    /** Whether guards stand over him and see to the monsters around him first: not over one nobody can save, he would only cost the others their guards. */
    public static boolean isWorthGuarding(boolean fellForCleric, boolean clericInReach, boolean playerCanHelp) {
        return fellForCleric || clericInReach || playerCanHelp;
    }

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

    /** Whether a cleric {@code distance} blocks off could still be with him in the time he has left. */
    public static boolean canStillCome(double distance, boolean asleep, int ticksLeft) {
        return routeTicks(distance) <= ticksLeft && (!asleep || distance <= ASLEEP_REACH);
    }

    /** Whether the players are told that it is up to them after all. */
    public static boolean callsPlayers(boolean clericCanCome, int ticksLeft) {
        return !clericCanCome && ticksLeft >= PLAYER_TICKS;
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
