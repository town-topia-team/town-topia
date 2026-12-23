package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PatrolRoutesTest {

    private static MapLine line(int... places) { return MapLine.of(places); }

    @Test
    void stopsAreTenToTwelveBlocksApart() {
        for (int length = 30; length <= 400; length += 7) {
            PatrolRoutes.Route route = new PatrolRoutes.Route(1, line(0, 0, length, 0));
            assertEquals(0, route.stopX(0));
            assertEquals(length, route.stopX(route.stops() - 1));
            for (int i = 1; i < route.stops(); i++) {
                int gap = route.stopX(i) - route.stopX(i - 1);
                assertTrue(gap >= 8 && gap <= 14, length + " long: a gap of " + gap);
            }
        }
    }

    @Test
    void aLineIsWalkedThereAndBack() {
        PatrolRoutes.Route route = new PatrolRoutes.Route(1, line(0, 0, 33, 0));
        assertFalse(route.loop());
        assertEquals(4, route.stops());
        int[] walked = new int[route.cycle() + 1];
        for (int i = 0; i < walked.length; i++) walked[i] = route.stopAt(i);
        assertArrayEquals(new int[] {0, 1, 2, 3, 2, 1, 0}, walked);
        assertEquals(1, route.stopAt(-1));
    }

    @Test
    void aLineThatComesBackIsARound() {
        PatrolRoutes.Route route = new PatrolRoutes.Route(1, line(0, 0, 40, 0, 40, 40, 0, 40, 0, 6));
        assertTrue(route.loop());
        assertEquals(route.stops(), route.cycle());
        Set<String> places = new HashSet<>();
        for (int i = 0; i < route.stops(); i++) places.add(route.stopX(i) + " " + route.stopZ(i));
        assertEquals(route.stops(), places.size());
    }

    @Test
    void twoStopsAtLeastEvenOnTheShortestLine() {
        PatrolRoutes.Route route = new PatrolRoutes.Route(1, line(0, 0, 0, PatrolRoutes.SHORTEST));
        assertTrue(route.stops() >= 2);
        assertTrue(route.cycle() >= 2);
    }

    @Test
    void aWobblyDragBecomesAFewCorners() {
        int[] drag = new int[2 * 200];
        for (int i = 0; i < 200; i++) {
            drag[i * 2] = i;
            drag[i * 2 + 1] = i % 2;
        }
        MapLine line = MapLine.drawn(drag);
        assertEquals(2, line.size());
        assertNull(MapLine.drawn(new int[] {3, 3, 3, 3}));
        int[] zigzag = new int[2 * 600];
        for (int i = 0; i < 600; i++) {
            zigzag[i * 2] = i * 3;
            zigzag[i * 2 + 1] = i % 2 * 40;
        }
        assertTrue(MapLine.drawn(zigzag).size() <= MapLine.MOST_CORNERS);
    }

    @Test
    void distanceKnowsTheWayBackOfARound() {
        MapLine line = line(0, 0, 20, 0, 20, 20, 0, 20);
        assertEquals(10, line.distance(0, 10, false), 0.001);
        assertEquals(0, line.distance(0, 10, true), 0.001);
    }

    @Test
    void numbersAreUsedAgainAndGuardsOfARemovedPatrolAreFree() {
        PatrolRoutes routes = new PatrolRoutes();
        for (int i = 0; i < PatrolRoutes.MOST; i++) assertEquals(i + 1, routes.add(line(0, 0, 30, i)).id());
        assertNull(routes.add(line(0, 0, 30, 30)));
        UUID guard = new UUID(1, 2);
        assertTrue(routes.assign(guard, 3));
        assertFalse(routes.assign(guard, 99));
        assertTrue(routes.remove(3));
        assertNull(routes.routeOf(guard));
        assertEquals(3, routes.add(line(0, 0, 30, 30)).id());
        assertNull(routes.routeOf(guard));
    }

    @Test
    void savedThingsThatMakeNoSenseAreLeftOut() {
        PatrolRoutes routes = new PatrolRoutes();
        UUID one = new UUID(0, 1), two = new UUID(0, 2);
        routes.restore(List.of(new PatrolRoutes.Route(2, line(0, 0, 30, 0)), new PatrolRoutes.Route(2, line(0, 0, 50, 0)),
                new PatrolRoutes.Route(40, line(0, 0, 50, 0))), Map.of(one, 2, two, 5));
        assertEquals(1, routes.all().size());
        assertEquals(List.of(one), routes.walkersOf(2));
        assertNull(routes.routeOf(two));
    }
}
