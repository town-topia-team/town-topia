package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoadLineTest {

    /** A road two wide along z = 0 and 1 up to x = 10, then along x = 9 and 10. */
    private static boolean road(int x, int z) {
        return z >= 0 && z <= 1 && x >= 0 && x <= 10 || x >= 9 && x <= 10 && z >= 0 && z <= 10;
    }

    private static OpenArea area(boolean roads) {
        return new OpenArea() {
            @Override public boolean open(int x, int z, double nearStand) { return true; }
            @Override public boolean hasRoads() { return roads; }
            @Override public boolean road(int x, int z, double nearStand) { return RoadLineTest.road(x, z); }
        };
    }

    private static List<RouteTile> roundTheBend() {
        List<RouteTile> route = new ArrayList<>();
        Step walk = new Step(StepKind.WALK, 0.0, 0.0);
        for (int x = 0; x <= 9; x++) route.add(new RouteTile(x, 0, 64.0, false, walk));
        for (int z = 1; z <= 10; z++) route.add(new RouteTile(9, z, 64.0, false, walk));
        return route;
    }

    @Test
    void aWalkRoundABendStaysOnTheRoad() {
        RouteLine line = RouteLine.build(roundTheBend(), area(true));
        for (int p = 1; p < line.points(); p++) {
            RouteTile a = line.tile(p - 1), b = line.tile(p);
            assertEquals(0, RoadLine.offRoad(a.x(), a.z(), b.x(), b.z(), RoadLineTest::road));
        }
    }

    @Test
    void withoutRoadsTheBendIsCut() {
        assertEquals(2, RouteLine.build(roundTheBend(), area(false)).points());
    }

    @Test
    void aStretchOfRoadTakesLess() {
        assertEquals(10.0, RoadLine.walked(0, 5, 0, 15, RoadLineTest::road, 1.15), 1.0E-9);
        assertEquals(10.0 / 1.15, RoadLine.walked(0, 0, 10, 0, RoadLineTest::road, 1.15), 1.0E-9);
        assertTrue(RoadLine.walked(0, 0, 9, 9, RoadLineTest::road, 1.15) > Math.hypot(9, 9) / 1.15);
    }
}
