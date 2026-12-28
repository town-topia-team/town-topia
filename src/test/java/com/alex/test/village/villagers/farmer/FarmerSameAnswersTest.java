package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The quick rules of 12-28 beside the plain ones they replaced, on random ground. The plain ones live on here, word
 * for word, as the answer to match. The order counts too: which field and which spot comes first settles every tie.
 */
class FarmerSameAnswersTest {

    @Test
    void fieldsAreGroupedAsBeforeAndInTheSameOrder() {
        eachRandomGround(1, ground -> assertEquals(inOrder(plainGroups(ground, 2, 1)),
                inOrder(FarmerPlanning.connectedComponents(ground))));
    }

    @Test
    void plotsAreGroupedAsBeforeAndInTheSameOrder() {
        eachRandomGround(2, ground -> assertEquals(inOrder(plainGroups(ground, 1, 0)),
                inOrder(FarmerPlanning.tightlyConnectedComponents(ground))));
    }

    @Test
    void soilIsReachedFromTheWaterAsBefore() {
        Random random = new Random(3);
        eachRandomGround(3, ground -> {
            Set<Point> water = new LinkedHashSet<>();
            for (Point point : ground) {
                if (random.nextInt(25) == 0) water.add(new Point(point.x() + random.nextInt(3) - 1, point.y() - 1, point.z()));
            }
            Set<Point> soil = new LinkedHashSet<>(ground);
            assertEquals(plainReach(soil, water), FarmerPlanning.reachableFromWater(soil, water));
        });
    }

    /** Coordinates far out and below zero: the packed keys of the quick way must keep them apart. */
    @Test
    void theEdgesOfTheWorldAreKeptApart() {
        List<Point> far = List.of(new Point(29_999_990, -64, -29_999_990), new Point(-29_999_990, -64, 29_999_990),
                new Point(29_999_991, -63, -29_999_991), new Point(0, 319, 0), new Point(0, -64, 0), new Point(-1, 319, -1));
        assertEquals(inOrder(plainGroups(far, 2, 1)), inOrder(FarmerPlanning.connectedComponents(far)));
    }

    private interface Check { void on(List<Point> ground); }

    private static void eachRandomGround(long seed, Check check) {
        Random random = new Random(seed);
        for (int round = 0; round < 400; round++) {
            int size = 4 + random.nextInt(round % 40 == 0 ? 60 : 24), heights = 1 + random.nextInt(4);
            int filled = 5 + random.nextInt(90), offset = random.nextInt(4000) - 2000;
            List<Point> ground = new ArrayList<>();
            for (int x = 0; x < size; x++) for (int z = 0; z < size; z++)
                if (random.nextInt(100) < filled) ground.add(new Point(x + offset, 60 + random.nextInt(heights), z - offset));
            if (random.nextBoolean()) java.util.Collections.shuffle(ground, random);
            if (!ground.isEmpty() && random.nextInt(5) == 0) ground.add(ground.get(random.nextInt(ground.size())));
            check.on(ground);
        }
    }

    private static List<List<Point>> inOrder(List<Set<Point>> groups) {
        List<List<Point>> lists = new ArrayList<>();
        for (Set<Point> group : groups) lists.add(new ArrayList<>(group));
        return lists;
    }

    private static List<Set<Point>> plainGroups(Collection<Point> positions, int side, int height) {
        Map<Point, Point> remaining = new HashMap<>();
        for (Point position : positions) remaining.put(position, position);
        List<Set<Point>> components = new ArrayList<>();
        while (!remaining.isEmpty()) {
            Point first = remaining.keySet().iterator().next();
            remaining.remove(first);
            ArrayDeque<Point> queue = new ArrayDeque<>();
            Set<Point> component = new LinkedHashSet<>();
            queue.add(first);
            while (!queue.isEmpty()) {
                Point current = queue.removeFirst();
                component.add(current);
                for (int dx = -side; dx <= side; dx++) {
                    for (int dy = -height; dy <= height; dy++) {
                        for (int dz = -side; dz <= side; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            Point neighbour = new Point(current.x() + dx, current.y() + dy, current.z() + dz);
                            if (remaining.remove(neighbour) != null) queue.addLast(neighbour);
                        }
                    }
                }
            }
            components.add(component);
        }
        return components;
    }

    private static Set<Point> plainReach(Set<Point> walkable, Set<Point> waterSources) {
        Set<Point> visited = new LinkedHashSet<>();
        ArrayDeque<Point> queue = new ArrayDeque<>();
        for (Point water : waterSources) {
            for (Point candidate : walkable) {
                int dx = Math.abs(candidate.x() - water.x()), dz = Math.abs(candidate.z() - water.z());
                if (dx + dz <= 1 && Math.abs(candidate.y() - 1 - water.y()) <= 1 && visited.add(candidate)) queue.addLast(candidate);
            }
        }
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            Point current = queue.removeFirst();
            for (int[] step : steps) {
                for (int dy = -1; dy <= 1; dy++) {
                    Point neighbour = new Point(current.x() + step[0], current.y() + dy, current.z() + step[1]);
                    if (walkable.contains(neighbour) && visited.add(neighbour)) queue.addLast(neighbour);
                }
            }
        }
        return visited;
    }
}
