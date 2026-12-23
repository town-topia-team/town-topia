package com.alex.test.village.villagers.rancher;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The animal stands at 10, 20 and looks along +z (yaw 0) unless said: its right side is toward -x. */
class RanchStandTest {

    private static final double SHEEP = 15.5 / 16.0;
    private static final double GIRTH = 0.75;

    private static List<RanchStand.Spot> spots(float yaw, double x, double z, double away, boolean headOn) {
        return RanchStand.spots(10, 20, yaw, x, z, away, GIRTH, headOn);
    }

    private static void assertSpot(double x, double z, RanchStand.Spot spot) {
        assertEquals(x, spot.x(), 1e-6);
        assertEquals(z, spot.z(), 1e-6);
    }

    @Test
    void takesTheSideHeIsOn() {
        assertSpot(10 - SHEEP, 20, com.alex.test.compat.J21.first(spots(0f, 8, 21, SHEEP, false)));
        assertSpot(10 + SHEEP, 20, com.alex.test.compat.J21.first(spots(0f, 12, 21, SHEEP, false)));
        // Looking along -x its sides are along z.
        assertSpot(10, 20 + SHEEP, com.alex.test.compat.J21.first(spots(90f, 10.5, 22, SHEEP, false)));
        assertSpot(10, 20 - SHEEP, com.alex.test.compat.J21.first(spots(90f, 10.5, 18, SHEEP, false)));
    }

    @Test
    void neverStepsThroughTheAnimalToItsFarSide() {
        // Straight at its side: the far side is behind it, so the near side and the line come first.
        List<RanchStand.Spot> across = spots(0f, 8, 20, SHEEP, false);
        assertEquals(1, across.stream().filter(RanchStand.Spot::atSide).count());
        assertSpot(10 - SHEEP, 20, across.get(0));
        assertSpot(10 - SHEEP, 20, across.get(1));
        // Behind its tail either side can be reached, the nearer one first.
        List<RanchStand.Spot> behind = spots(0f, 9.9, 18, SHEEP, false);
        assertEquals(2, behind.stream().filter(RanchStand.Spot::atSide).count());
        assertSpot(10 - SHEEP, 20, behind.get(0));
        assertSpot(10 + SHEEP, 20, behind.get(1));
    }

    @Test
    void inANarrowPenAsNearAsHeCanOnTheLine() {
        // Before its face, 2 blocks off: after its sides the line, then a quarter block less near each time, never backwards.
        List<RanchStand.Spot> spots = spots(0f, 10, 22, 1.0, false).stream()
                .filter(spot -> !spot.atSide() && Math.abs(spot.x() - 10) < 1e-6).toList();
        assertEquals(4, spots.size());
        for (int i = 0; i < 4; i++) assertSpot(10, 21 + 0.25 * i, spots.get(i));
        // Feeding has the one place on the line, whatever else there is: its nose comes to him there.
        List<RanchStand.Spot> feeding = spots(0f, 8, 20, 1.35, true);
        assertSpot(10 - 1.35, 20, com.alex.test.compat.J21.last(feeding));
        assertEquals(1, feeding.stream().filter(spot -> !spot.atSide() && Math.abs(spot.z() - 20) < 1e-6).count());
    }

    @Test
    void besideAPostHeGoesRoundTheAnimalBeforeHeStaysTooFarOff() {
        // Two blocks before its face: every spot as near as the clips are made for comes before any further out.
        for (boolean headOn : new boolean[]{false, true}) {
            List<Double> apart = spots(0f, 10, 22, 1.0, headOn).stream().map(spot -> Math.hypot(spot.x() - 10, spot.z() - 20)).toList();
            long near = apart.stream().filter(away -> Math.abs(away - 1.0) < 1e-6).count();
            assertTrue(near >= 8, "only " + near + " spots");
            assertTrue(apart.subList(0, (int) near).stream().allMatch(away -> Math.abs(away - 1.0) < 1e-6), apart.toString());
        }
        // None of the ones round it through the animal: from right before it those round its corner are left out.
        for (RanchStand.Spot spot : spots(0f, 10, 21, 1.0, false).stream().filter(spot -> !spot.atSide()).toList()) {
            assertTrue(RanchStand.nearest(0, 1, spot.x() - 10, spot.z() - 20) >= GIRTH - 1e-6, spot.toString());
        }
    }

    @Test
    void theAnimalTurnsItsNearerSide() {
        // He stands toward yaw 0 from it. Looking a little to one side of him, that way round is the shorter.
        assertEquals(90f, RanchStand.sideOn(20f, 0f), 1e-4f);
        assertEquals(-90f, RanchStand.sideOn(-20f, 0f), 1e-4f);
        assertEquals(90f, RanchStand.sideOn(90f, 0f), 1e-4f);
        assertEquals(0f, RanchStand.off(80f, RanchStand.sideOn(75f, 170f)), 1e-4f);
        // At most a quarter round, from any way.
        for (int yaw = -180; yaw < 180; yaw += 5) {
            assertTrue(Math.abs(RanchStand.off(yaw, RanchStand.sideOn(yaw, 33f))) <= 90.001f, "yaw " + yaw);
        }
    }

    @Test
    void theAwayCalculatorCountsAnHonestStepUp() {
        double side = (averageStepUp(SHEEP, GIRTH, false) + averageStepUp(1.0, GIRTH, false)
                + averageStepUp(10.0 / 16.0, 0.5, false)) / 3;
        double feeding = (averageStepUp(1.35, GIRTH, true) + averageStepUp(1.2, GIRTH, true)
                + averageStepUp(0.8, 0.5, true)) / 3;
        assertEquals(RancherBalance.STEP_UP_TICKS, side, 1.5);
        assertEquals(RancherBalance.FEED_STEP_UP_TICKS, feeding, 1.5);
    }

    /** Over walks that end 1.5 to 3 blocks off, the animal any way round. */
    private static double averageStepUp(double away, double girth, boolean feeding) {
        double sum = 0;
        int count = 0;
        for (double from = 1.5; from <= 3.0; from += 0.05) {
            for (float yaw = -177.5f; yaw < 180f; yaw += 5f) {
                sum += stepUp(from, yaw, away, girth, feeding);
                count++;
            }
        }
        return sum / count;
    }

    /**
     * RanchStepUp's ticks in an open pen, with its own numbers: he starts still and looking at the animal
     * at 0, 0, is pushed 0.04 a tick (pace 0.4 of speed 0.5, squared; half that at first and in a sharp turn)
     * and keeps 0.546 of his way, turns 25 degrees a tick, a fed animal 12 and then 8 ticks more.
     */
    private static int stepUp(double from, float bodyYaw, double away, double girth, boolean feeding) {
        double x = 0, z = -from, wayX = 0, wayZ = 0;
        float yaw = 0f, held = bodyYaw;
        List<RanchStand.Spot> spots = RanchStand.spots(0, 0, bodyYaw, x, z, away, girth, feeding);
        RanchStand.Spot spot = feeding ? com.alex.test.compat.J21.last(spots) : com.alex.test.compat.J21.first(spots);
        boolean there = Math.hypot(spot.x() - x, spot.z() - z) <= 0.2;
        int turnedAt = -100;
        for (int tick = 1; tick < 100; tick++) {
            if (tick > 1) {
                if (!there) {
                    float before = yaw;
                    yaw = RanchStand.turn(yaw, RanchStand.yawTo(x, z, spot.x(), spot.z()), 90f);
                    double turned = Math.abs(RanchStand.off(before, yaw));
                    double push = 0.04 * Math.min(0.5 + 0.5 * Math.min(8, tick - 1) / 8.0,
                            1.0 - 0.5 * com.alex.test.compat.J21.clamp((turned - 30.0) / 60.0, 0.0, 1.0));
                    wayX -= Math.sin(Math.toRadians(yaw)) * push;
                    wayZ += Math.cos(Math.toRadians(yaw)) * push;
                }
                x += wayX;
                z += wayZ;
                wayX *= 0.546;
                wayZ *= 0.546;
            }
            if (feeding) {
                float toHim = RanchStand.yawTo(0, 0, x, z);
                held = RanchStand.turn(held, toHim, 12f);
                if (Math.abs(RanchStand.off(held, toHim)) > 15f) turnedAt = tick;
            }
            if (!there) there = Math.hypot(spot.x() - x, spot.z() - z) <= 0.1;
            if (!there) continue;
            float toIt = RanchStand.yawTo(x, z, 0, 0);
            yaw = RanchStand.turn(yaw, toIt, 25f);
            if (Math.abs(RanchStand.off(yaw, toIt)) <= 15f && (!feeding || tick - turnedAt > 8)) return tick;
        }
        throw new AssertionError("never there from " + from + " at yaw " + bodyYaw);
    }

    @Test
    void feedsOneThatCannotTurnInFrontOfItsFaceUnlessThatIsBehindIt() {
        assertSpot(10, 21.35, com.alex.test.compat.J21.first(spots(0f, 8.5, 21.5, 1.35, true)));
        // From behind its tail the way to its face leads through it: its side instead.
        assertSpot(10 - 1.35, 20, com.alex.test.compat.J21.first(spots(0f, 9.5, 18, 1.35, true)));
    }

    @Test
    void standsOnTheLineLast() {
        // He is 2 blocks off, at 3-4-5 from its middle.
        assertSpot(10 + 0.6 * SHEEP, 20 - 0.8 * SHEEP, spots(0f, 11.2, 18.4, SHEEP, false).stream()
                .filter(spot -> !spot.atSide()).findFirst().orElseThrow());
        // For feeding too, where RanchStepUp takes it first: the animal turns to him.
        assertSpot(10 + 0.6 * 1.35, 20 - 0.8 * 1.35, com.alex.test.compat.J21.last(spots(0f, 11.2, 18.4, 1.35, true)));
        // On top of it there is no line.
        assertEquals(1, spots(0f, 10, 20, SHEEP, false).stream()
                .filter(spot -> spot.x() < 10).count());
    }

    @Test
    void facesTheAnimalFromItsSide() {
        assertEquals(0f, RanchStand.yawTo(0, 0, 0, 1), 1e-4f);
        assertEquals(90f, RanchStand.yawTo(0, 0, -1, 0), 1e-4f);
        assertEquals(-90f, RanchStand.yawTo(0, 0, 1, 0), 1e-4f);
        assertEquals(180f, Math.abs(RanchStand.yawTo(0, 0, 0, -1)), 1e-4f);
    }

    @Test
    void turnsTheShortWay() {
        assertEquals(20f, RanchStand.off(350f, 10f), 1e-4f);
        assertEquals(-20f, RanchStand.off(10f, 350f), 1e-4f);
        assertEquals(20f, RanchStand.off(-370f, 10f), 1e-3f);
        assertEquals(375f, RanchStand.turn(350f, 20f, 25f), 1e-4f);
        assertEquals(-5f, RanchStand.turn(10f, -5f, 25f), 1e-4f);
        assertTrue(Math.abs(RanchStand.off(RanchStand.turn(170f, -170f, 25f), -170f)) < 1e-3f);
    }

    @Test
    void nearestPointOfAWay() {
        assertEquals(1.0, RanchStand.nearest(-2, 1, 2, 1), 1e-9);
        assertEquals(Math.sqrt(5), RanchStand.nearest(2, 1, 4, 1), 1e-9); // past its end, the end counts
        assertEquals(3.0, RanchStand.nearest(3, 0, 3, 0), 1e-9);
    }
}
