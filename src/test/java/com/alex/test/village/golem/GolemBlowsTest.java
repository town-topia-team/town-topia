package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class GolemBlowsTest {

    private static Map<GolemBlow, Integer> drawn(int times, java.util.function.Predicate<GolemBlow> fits) {
        Random random = new Random(5);
        GolemBlows blows = new GolemBlows(random::nextInt);
        Map<GolemBlow, Integer> count = new EnumMap<>(GolemBlow.class);
        for (int i = 0; i < times; i++) count.merge(blows.draw(fits), 1, Integer::sum);
        return count;
    }

    @Test
    void everyMoveIsEquallyCommon() {
        Map<GolemBlow, Integer> count = drawn(100 * GolemBlow.values().length, blow -> true);
        for (GolemBlow blow : GolemBlow.values()) assertEquals(100, count.get(blow), blow.name());
    }

    @Test
    void whatDoesNotFitIsNeverDrawn() {
        Map<GolemBlow, Integer> count = drawn(400, blow -> blow != GolemBlow.CHARGE && blow != GolemBlow.THROW && blow != GolemBlow.BASH && blow != GolemBlow.STOMP);
        assertNull(count.get(GolemBlow.CHARGE));
        assertNull(count.get(GolemBlow.THROW));
        assertTrue(count.get(GolemBlow.SLAM) > 110 && count.get(GolemBlow.SWEEP) > 110 && count.get(GolemBlow.SWING) > 110, count.toString());
        assertEquals(Map.of(GolemBlow.SWING, 50), drawn(50, blow -> false));
    }

    @Test
    void aMoveTakenOnTheWayIsOffThePile() {
        GolemBlows blows = new GolemBlows(new Random(1)::nextInt);
        assertTrue(blows.take(GolemBlow.CHARGE));
        assertFalse(blows.take(GolemBlow.CHARGE));
        for (int i = 1; i < GolemBlow.values().length; i++) assertNotEquals(GolemBlow.CHARGE, blows.draw(blow -> true));
        assertTrue(blows.take(GolemBlow.CHARGE));
    }

    /** One enemy alone must not fall faster than by Minecraft's golem (15 a second on average). */
    @Test
    void oneEnemyGetsNoMoreThanFromMinecraftsGolem() {
        double damage = 15, seconds = 1;
        for (GolemMove move : new GolemMove[]{GolemMove.CHARGE, GolemMove.SLAM, GolemMove.SWEEP, GolemMove.THROW, GolemMove.BASH, GolemMove.STOMP}) {
            damage += 15 * GolemBlow.valueOf(move.name()).aimed;
            seconds += (move.reached() + move.back() + GolemBlow.PAUSE) / 20.0;
        }
        assertTrue(damage / seconds < 15, "a second: " + damage / seconds);
        for (GolemBlow blow : GolemBlow.values()) assertTrue(blow.others <= blow.aimed);
    }

    /** Without a shield it never waits for a bash that cannot come. */
    @Test
    void aMoveItDoesNotKnowIsNeverInThePile() {
        GolemBlows blows = new GolemBlows(new Random(3)::nextInt, blow -> blow != GolemBlow.BASH && blow != GolemBlow.STOMP);
        for (int i = 0; i < 60; i++) assertNotEquals(GolemBlow.BASH, blows.draw(blow -> true));
        assertFalse(blows.has(GolemBlow.BASH));
    }

    @Test
    void theSweepIsInFrontOnly() {
        assertTrue(GolemBlow.inSweep(3, 60, 0.3));
        assertFalse(GolemBlow.inSweep(3, 120, 0.3));
        assertFalse(GolemBlow.inSweep(4.2, 0, 0.3));
        assertTrue(GolemBlow.heldUp(22, false) > 3 && GolemBlow.heldUp(GolemBlow.GRABS, false) < 1 && GolemBlow.heldAhead(99, false) > 1);
    }

    /** The seat's floor is 2 blocks up: what it holds stays in front of it and below, until it lets go. */
    @Test
    void withSomebodyOnItsShoulderItNeverLiftsPastHim() {
        for (int tick = 0; tick < GolemBlow.TOSSES; tick++) {
            assertTrue(GolemBlow.heldUp(tick, true) < 2 && GolemBlow.heldAhead(tick, true) > 1, "tick " + tick);
        }
    }
}
