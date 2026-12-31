package com.alex.test.village.golem.day;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The whole of a snowball contest, written down before it begins: two children (0 and 1) and a snow golem throw at a target in turn, then the children
 * run across and it goes between them and the golem. All in ticks of one clock. No Minecraft types, so it can be tested.
 */
final class SnowContest {

    static final int CHILDREN = 2, GOLEM = 2;
    /** What a throw is aimed at when it is nobody. */
    static final int TARGET = -1;
    /** A child's moves, and how long the clip lasts (tools/sculptor, SnowballClips); before it comes {@link #BLEND}. */
    enum Move {
        SCOOP(40), OVER(32), UNDER(32), DODGE(30), HIT(44), HOP(32);
        final int ticks;
        Move(int ticks) { this.ticks = ticks; }
    }
    static final int BLEND = 8;
    /** How long a ball is in the air, and from the start of a scoop until that ball leaves the hand. */
    static final int FLIES = 10, MAKES = BLEND + Move.SCOOP.ticks + BLEND + 16;

    /** At the target: everybody so often, one after another so far apart, the first at. */
    static final int ROUNDS = 4, APART = 34, FIRST = 90;
    /** They run over; then so many exchanges, each so long. */
    static final int RUNS_AT = FIRST + APART * (ROUNDS * 3 - 1) + 36, RUN = 120, EXCHANGES = 6, EXCHANGE = 112;
    static final int FIGHT_AT = RUNS_AT + RUN, DECIDED = FIGHT_AT + EXCHANGES * EXCHANGE, END = DECIDED + 60;
    /** In an exchange: when the golem's ball leaves its hand. */
    private static final int GOLEM_THROWS = 30;

    /** One ball. {@code at}: the tick it leaves the hand; {@code whom}: a child, the golem or the {@link #TARGET}. */
    record Ball(int at, int who, int whom, boolean hits, boolean under) {
        int lands() { return at + FLIES; }
    }

    /** One move of a child, begun at {@code from}, its blend in first. */
    record Part(Move move, int from) {
        int until() { return from + BLEND + move.ticks; }
    }

    final List<Ball> balls = new ArrayList<>();
    private final List<List<Part>> parts = List.of(new ArrayList<>(), new ArrayList<>());
    /** How often each hit the target. */
    private final int[] hits = new int[3];

    SnowContest(long seed) {
        Random dice = new Random(seed);
        for (int turn = 0; turn < ROUNDS * 3; turn++) {
            int who = turn % 3;
            Ball ball = new Ball(FIRST + turn * APART, who, TARGET, dice.nextInt(100) < 58, dice.nextInt(5) < 2);
            balls.add(ball);
            if (ball.hits) hits[who]++;
            if (who != GOLEM) throwing(ball);
        }
        for (int n = 0; n < EXCHANGES; n++) {
            int from = FIGHT_AT + n * EXCHANGE, thrower = n % 2, other = 1 - thrower;
            Ball its = new Ball(from + GOLEM_THROWS, GOLEM, other, dice.nextInt(100) < 45, dice.nextInt(5) < 2);
            balls.add(its);
            // Down in time, or right in the front.
            parts.get(other).add(its.hits ? new Part(Move.HIT, its.lands() - BLEND + 1) : new Part(Move.DODGE, its.lands() - BLEND - 6));
            Ball back = new Ball(from + MAKES, thrower, GOLEM, dice.nextInt(100) < 60, dice.nextInt(5) < 2);
            balls.add(back);
            throwing(back);
            if (back.hits && n < EXCHANGES - 1) parts.get(thrower).add(new Part(Move.HOP, last(thrower).until()));
        }
        for (int child = 0; child < CHILDREN; child++) if (best() == child || best() < 0 && hits[child] == most()) parts.get(child).add(new Part(Move.HOP, Math.max(DECIDED, last(child).until())));
    }

    private void throwing(Ball ball) {
        List<Part> own = parts.get(ball.who);
        own.add(new Part(Move.SCOOP, ball.at - MAKES));
        own.add(new Part(ball.under ? Move.UNDER : Move.OVER, ball.at - 16 - BLEND));
    }

    private Part last(int child) { return parts.get(child).get(parts.get(child).size() - 1); }

    List<Part> parts(int child) { return parts.get(child); }

    /** What this child does now, or null: it stands there. */
    Part partOf(int child, int clock) {
        for (Part part : parts.get(child)) if (clock >= part.from && clock < part.until()) return part;
        return null;
    }

    /** Whether the children stand on the golem's side, at the line, or have run over. */
    static boolean isAcross(int clock) { return clock >= RUNS_AT; }

    int hits(int who) { return hits[who]; }

    private int most() { return Math.max(hits[0], Math.max(hits[1], hits[2])); }

    /** Who hit the target most often, or -1: a draw. */
    int best() {
        int best = -1;
        for (int who = 0; who < 3; who++) if (hits[who] == most()) {
            if (best >= 0) return -1;
            best = who;
        }
        return best;
    }
}
