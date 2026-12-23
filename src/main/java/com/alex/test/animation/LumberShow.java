package com.alex.test.animation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * One tree's felling, move by move: he sizes the trunk up, swings in an order of his own with a breather now and
 * then, and the last blow lands on the tick the tree falls; then he steps back and plants a sapling or puts the axe
 * away. One tree in {@link #PROUD_ONE_IN} he calls out first and stands proud with the axe on his shoulder.
 *
 * <p>Nothing of it is sent but one number ({@link #pack}, the synced work sequence) and the axe's speed: the server
 * and every client work out the same show from those and the villager's id. Times are work ticks since the show
 * started: game ticks, or 3 in 4 of them while he is sad ({@link #pace}). No Minecraft in here, so it is unit tested.
 */
public final class LumberShow {

    /** Work ticks of easing from how he stood into the first move: the work clips' blend in. */
    public static final int LEAD_IN = 8;
    /** What follows the fall: he plants a sapling, or there is nothing to replant. */
    public static final int REST = 0, PLANT = 1;
    /** Added to either: first he shouts and stands proud with the axe on his shoulder; without it he just gets on. */
    public static final int PROUD = 2;
    /** One tree in this many ends proud. */
    public static final int PROUD_ONE_IN = 4;

    private static final int FALL_BITS = 13, STAMP_BITS = 14;
    private static final int SAD = 1 << 13, OPENING = 1 << 14, DEMO = 1 << 17, STAMP_SHIFT = 18;
    private static final int STAMP_MASK = (1 << STAMP_BITS) - 1;
    /** The longest a show can take to the fall, in work ticks. */
    public static final int MAX_FALL = (1 << FALL_BITS) - 1;
    /** A sad villager works 3 ticks in 4 (WellbeingSystem.SAD_WORK_PACE). */
    private static final float SAD_PACE = 0.75f;

    /** The chops, each as likely as the others: a tree goes through them in shuffled rounds ({@link #draw}). */
    private static final List<LumberMove> CHOPS = List.of(LumberMove.SIDE, LumberMove.HIGH, LumberMove.RISING,
            LumberMove.QUICK, LumberMove.HACK, LumberMove.STUCK, LumberMove.BAT, LumberMove.NOTCH, LumberMove.SHORT);
    /** At least this many other chops come between a chop and its return in the next round. */
    private static final int APART = 3;
    private static final LumberMove[] BREATHERS = {LumberMove.SPIT, LumberMove.BROW, LumberMove.EDGE};
    /** Work ticks of swinging between two breathers: 10 to 15 seconds. */
    private static final int BREATHER_FROM = 200, BREATHER_SPREAD = 100;
    /** Orders tried until one fills the time to the last blow within {@link #CLOSE_ENOUGH} of the clips' own speed. */
    private static final int TRIES = 60;
    private static final double CLOSE_ENOUGH = 0.015;

    /** One move of the show: when it starts (work ticks) and how fast its clip plays. */
    public record Step(LumberMove move, float start, float pace) {
        public float end() {
            return start + move.ticks / pace;
        }

        /** Where the clip is at this show time, never quite its end (GeckoLib would stop it there). */
        public float clipTick(float show) {
            return Math.max(0f, Math.min((show - start) * pace, move.ticks - 0.001f));
        }

        private float at(float clipTick) {
            return start + clipTick / pace;
        }
    }

    /** Something to see or hear: a blow, a tap, a pat. {@code cut} = how far through the trunk he is by then, 0 to 1. */
    public record Moment(LumberMove.Cue cue, float at, float cut) {}

    private final List<Step> steps;
    private final List<Moment> moments;
    private final float fall, end;
    private final int ending;

    private LumberShow(List<Step> steps, float fall, int ending) {
        this.steps = Collections.unmodifiableList(steps);
        this.fall = fall;
        this.ending = ending;
        this.end = steps.get(steps.size() - 1).end();
        this.moments = Collections.unmodifiableList(momentsOf(steps));
    }

    // ---- the synced number --------------------------------------------------------------------------------------

    /**
     * The number that is synced.
     *
     * @param fall     work ticks from now to the fall; at least {@link #shortest}
     * @param opening  he has not touched this tree yet: size it up first
     * @param ending   {@link #PLANT} or {@link #REST}, with or without {@link #PROUD}
     * @param demo     every move once, for the preview; {@code fall} must then be {@link #demoFall}
     * @param gameTime the game time now
     */
    public static int pack(int fall, boolean sad, boolean opening, int ending, boolean demo, long gameTime) {
        return Math.max(1, Math.min(fall, MAX_FALL)) | (sad ? SAD : 0) | (opening ? OPENING : 0)
                | (ending & 3) << 15 | (demo ? DEMO : 0) | (int) (gameTime & STAMP_MASK) << STAMP_SHIFT;
    }

    /** Work ticks a game tick of this show brings: less than 1 while he is sad. */
    public static float pace(int packed) {
        return (packed & SAD) != 0 ? SAD_PACE : 1f;
    }

    /** The preview's show, every move once; the synced speed then runs the whole of it, slow motion too. */
    public static boolean demo(int packed) {
        return (packed & DEMO) != 0;
    }

    public static boolean sad(int packed) {
        return (packed & SAD) != 0;
    }

    /** Work ticks since the show started, by the game's clock. Slightly negative when this client's clock is behind. */
    public static float elapsed(int packed, long gameTime) {
        int since = (int) (gameTime - (packed >>> STAMP_SHIFT)) & STAMP_MASK;
        if (since > STAMP_MASK - 200) since -= STAMP_MASK + 1;
        return since * pace(packed);
    }

    /** The least time a show can be given before the fall: ease in and the last blow. */
    public static int shortest(float axeSpeed) {
        return LEAD_IN + (int) Math.ceil(LumberMove.LAST.fellTick() / swingPace(axeSpeed)) + 1;
    }

    /** From here on there is room to size the tree up first and still swing a few times. */
    public static int roomForOpening(float axeSpeed) {
        return shortest(axeSpeed) + (int) (LumberMove.SIZES.ticks / calmPace(swingPace(axeSpeed)))
                + (int) (2 * LumberMove.SIDE.ticks / swingPace(axeSpeed));
    }

    /** Work ticks from the fall to the end of the show, near enough (the last blow bends a little to fit). */
    public static int endingTicks(int ending, float axeSpeed) {
        LumberMove last = LumberMove.LAST;
        return Math.round((last.ticks - last.fellTick()) / swingPace(axeSpeed) + backMove(ending).ticks + endMove(ending).ticks);
    }

    // ---- building ----------------------------------------------------------------------------------------------

    /** The show this number stands for. Any number gives one that plays, so a stray one never breaks a frame. */
    public static LumberShow of(int packed, int entityId, float axeSpeed) {
        float swing = swingPace(axeSpeed), calm = calmPace(swing);
        int ending = packed >>> 15 & 3;
        float fall = Math.max(shortest(axeSpeed), packed & MAX_FALL);
        List<LumberMove> order = new ArrayList<>();
        float bend;
        float last = LumberMove.LAST.fellTick() / swing;
        if ((packed & DEMO) != 0) {
            order.addAll(DEMO_ORDER);
            bend = 1f;
            fall = demoFall(axeSpeed);
        } else {
            float room = fall - LEAD_IN;
            float open = LumberMove.SIZES.ticks / calm;
            boolean opening = (packed & OPENING) != 0 && room >= open + last;
            if (opening) order.add(LumberMove.SIZES);
            float fixed = last + (opening ? open : 0f);
            Random random = new Random(packed * 0x9E3779B97F4A7C15L ^ entityId * 0xC2B2AE3D27D4EB4FL);
            List<LumberMove> best = List.of();
            double bestOff = Double.MAX_VALUE;
            for (int i = 0; i < TRIES && bestOff > CLOSE_ENOUGH; i++) {
                List<LumberMove> mix = mix(random, room - fixed, swing, calm);
                double off = Math.abs(Math.log((fixed + length(mix, swing, calm)) / room));
                if (off < bestOff) {
                    bestOff = off;
                    best = mix;
                }
            }
            bend = (fixed + length(best, swing, calm)) / room;
            order.addAll(best);
        }
        List<Step> steps = new ArrayList<>();
        // from the fall backwards, so rounding never moves the blow that fells it
        float at = fall - last / bend;
        steps.add(new Step(LumberMove.LAST, at, swing * bend));
        for (int i = order.size() - 1; i >= 0; i--) {
            LumberMove move = order.get(i);
            float pace = (move.swing ? swing : calm) * bend;
            at -= move.ticks / pace;
            steps.add(new Step(move, at, pace));
        }
        Collections.reverse(steps);
        Step down = steps.get(steps.size() - 1);
        Step back = new Step(backMove(ending), down.end(), 1f);
        steps.add(back);
        steps.add(new Step(endMove(ending), back.end(), 1f));
        return new LumberShow(steps, fall, ending);
    }

    /** Away from the falling tree: the shout and the proud stand, or a step back. */
    private static LumberMove backMove(int ending) {
        return (ending & PROUD) != 0 ? LumberMove.TIMBER : LumberMove.BACK;
    }

    /** The last move, starting in the pose {@link #backMove} ends in. */
    private static LumberMove endMove(int ending) {
        if ((ending & PROUD) != 0) return (ending & PLANT) != 0 ? LumberMove.PLANT : LumberMove.REST;
        return (ending & PLANT) != 0 ? LumberMove.PLANT_ON : LumberMove.AWAY;
    }

    /** The axe's speed for the swings; everything he does between them speeds up half as much. */
    private static float swingPace(float axeSpeed) {
        return Math.max(0.5f, Math.min(axeSpeed, 2f));
    }

    private static float calmPace(float swing) {
        return (1f + swing) / 2f;
    }

    private static float length(List<LumberMove> moves, float swing, float calm) {
        float t = 0;
        for (LumberMove m : moves) t += m.ticks / (m.swing ? swing : calm);
        return t;
    }

    /** One try at filling {@code room} work ticks: the chops in shuffled rounds, a breather every 10 to 15 s. */
    private static List<LumberMove> mix(Random random, float room, float swing, float calm) {
        List<LumberMove> mix = new ArrayList<>(), round = new ArrayList<>(), chopped = new ArrayList<>();
        LumberMove lastBreather = null;
        float t = 0, sinceBreather = 0;
        float breather = BREATHER_FROM + random.nextInt(BREATHER_SPREAD);
        while (true) {
            LumberMove move;
            if (sinceBreather >= breather) {
                do move = BREATHERS[random.nextInt(BREATHERS.length)]; while (move == lastBreather);
            } else {
                move = draw(random, round, chopped);
            }
            float ticks = move.ticks / (move.swing ? swing : calm);
            // stop where the end is nearest: with this move or without it
            if (t + ticks > room && t + ticks - room > room - t) return mix;
            mix.add(move);
            t += ticks;
            if (t > room) return mix;
            if (move.swing) {
                sinceBreather += ticks;
            } else {
                sinceBreather = 0;
                lastBreather = move;
                breather = BREATHER_FROM + random.nextInt(BREATHER_SPREAD);
            }
        }
    }

    /**
     * The next chop: any of those this round still has, all with the same chance, so none comes back before every
     * other had its turn. A new round leaves out the last {@link #APART} for as long.
     */
    private static LumberMove draw(Random random, List<LumberMove> round, List<LumberMove> chopped) {
        if (round.isEmpty()) round.addAll(CHOPS);
        List<LumberMove> just = chopped.subList(Math.max(0, chopped.size() - APART), chopped.size());
        LumberMove move;
        do move = round.get(random.nextInt(round.size())); while (just.contains(move));
        round.remove(move);
        chopped.add(move);
        return move;
    }

    /** The preview's order: every move once. */
    private static final List<LumberMove> DEMO_ORDER = List.of(LumberMove.SIZES, LumberMove.SIDE, LumberMove.HIGH,
            LumberMove.RISING, LumberMove.QUICK, LumberMove.SPIT, LumberMove.BAT, LumberMove.HACK, LumberMove.STUCK,
            LumberMove.BROW, LumberMove.NOTCH, LumberMove.SHORT, LumberMove.EDGE);

    /** Work ticks to the fall in the preview's show. */
    public static int demoFall(float axeSpeed) {
        float swing = swingPace(axeSpeed), calm = calmPace(swing);
        return Math.round(LEAD_IN + length(DEMO_ORDER, swing, calm) + LumberMove.LAST.fellTick() / swing);
    }

    // ---- reading it --------------------------------------------------------------------------------------------

    private static List<Moment> momentsOf(List<Step> steps) {
        float blows = 0;
        for (Step s : steps) for (LumberMove.Cue c : s.move.cues) if (c.kind() == 'H') blows += c.strength();
        List<Moment> list = new ArrayList<>();
        float landed = 0;
        for (Step s : steps) {
            for (LumberMove.Cue c : s.move.cues) {
                if (c.kind() == 'H') landed += c.strength();
                list.add(new Moment(c, s.at(c.tick()), blows <= 0 ? 1f : landed / blows));
            }
        }
        list.sort(Comparator.comparingDouble(Moment::at));
        return list;
    }

    /** The move on at this time: the first while easing in, the last once it is over. */
    public Step stepAt(float t) {
        int low = 0, high = steps.size() - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (steps.get(mid).start <= t) low = mid;
            else high = mid - 1;
        }
        return steps.get(low);
    }

    public List<Step> steps() {
        return steps;
    }

    /** Everything to see and hear, in order. */
    public List<Moment> moments() {
        return moments;
    }

    /** When the tree falls. */
    public float fall() {
        return fall;
    }

    /** When the last move is over and he stands with the axe behind his back. */
    public float end() {
        return end;
    }

    /** He plants a sapling at the end. */
    public boolean plants() {
        return (ending & PLANT) != 0;
    }

    /** When the sapling is in the ground, or the end of the show if none is planted. */
    public float planted() {
        for (Moment m : moments) if (m.cue.kind() == 'P') return m.at;
        return end;
    }
}
