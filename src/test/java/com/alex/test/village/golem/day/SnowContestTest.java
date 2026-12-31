package com.alex.test.village.golem.day;

import com.alex.test.village.golem.day.SnowContest.Ball;
import com.alex.test.village.golem.day.SnowContest.Move;
import com.alex.test.village.golem.day.SnowContest.Part;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SnowContestTest {

    @Test
    void nobodyHasTwoThingsToDoAtOnce() {
        for (int seed = 0; seed < 3000; seed++) {
            SnowContest one = new SnowContest(seed);
            for (int child = 0; child < 2; child++) {
                List<Part> parts = one.parts(child);
                assertTrue(parts.get(0).from() > 0);
                for (int i = 1; i < parts.size(); i++) assertTrue(parts.get(i).from() >= parts.get(i - 1).until(), "seed " + seed + " child " + child + " " + parts.get(i - 1) + " " + parts.get(i));
                assertTrue(parts.get(parts.size() - 1).until() <= SnowContest.END);
                // Nothing to do while they run over.
                for (Part part : parts) assertTrue(part.until() <= SnowContest.RUNS_AT || part.from() >= SnowContest.FIGHT_AT, part.toString());
            }
        }
    }

    @Test
    void everyBallLeavesTheHandInItsThrowAndHasAnAnswer() {
        for (int seed = 0; seed < 500; seed++) {
            SnowContest one = new SnowContest(seed);
            assertEquals(SnowContest.ROUNDS * 3 + SnowContest.EXCHANGES * 2, one.balls.size());
            for (Ball ball : one.balls) {
                if (ball.who() != SnowContest.GOLEM) {
                    Part now = one.partOf(ball.who(), ball.at());
                    assertEquals(ball.under() ? Move.UNDER : Move.OVER, now.move());
                    assertEquals(SnowContest.BLEND + 16, ball.at() - now.from());
                } else if (ball.whom() != SnowContest.TARGET) {
                    Part now = one.partOf(ball.whom(), ball.lands() + 1);
                    assertEquals(ball.hits() ? Move.HIT : Move.DODGE, now.move());
                    // Down low when it goes over: the crouch is reached 6 ticks into the clip.
                    if (!ball.hits()) assertTrue(ball.lands() - now.from() - SnowContest.BLEND >= 6);
                }
            }
        }
    }

    @Test
    void anyOfThemMayWin() {
        int[] won = new int[4];
        for (int seed = 0; seed < 4000; seed++) won[new SnowContest(seed * 7919L).best() + 1]++;
        for (int one : won) assertTrue(one > 500, java.util.Arrays.toString(won));
    }

    @Test
    void aBallComesDownWhereItWasAimed() {
        double x = 0, y = 1.4, vx = SnowFlight.speed(6.3, 10, 0), vy = SnowFlight.speed(-0.8, 10, 0.03);
        for (int i = 0; i < 10; i++) {
            x += vx;
            y += vy;
            vx *= 0.99;
            vy = vy * 0.99 - 0.03;
        }
        assertEquals(6.3, x, 1e-9);
        assertEquals(0.6, y, 1e-9);
    }
}
