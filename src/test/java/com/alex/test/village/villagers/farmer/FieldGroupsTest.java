package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sorting the ground into fields bit by bit: the same fields in the same order, whatever the size of the bits. */
class FieldGroupsTest {

    @Test
    void sortedInPiecesItIsTheSameAsInOneGo() {
        Random random = new Random(7);
        for (int round = 0; round < 300; round++) {
            List<Point> ground = ground(random, 1 + random.nextInt(400));
            FieldGroups pieces = new FieldGroups(ground, 2, 1);
            while (!pieces.go(1 + random.nextInt(60))) { }
            assertEquals(inOrder(FarmerPlanning.connectedComponents(ground)), inOrder(pieces.groups()));
        }
    }

    @Test
    void onePieceIsNoLongerThanAskedFor() {
        List<Point> field = new ArrayList<>();
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++) field.add(new Point(x, 64, z));
        FieldGroups groups = new FieldGroups(field, 2, 1);
        int pieces = 1;
        while (!groups.go(100)) pieces++;
        assertTrue(pieces >= 4, "400 spots, 100 at a time, took " + pieces);
        assertEquals(1, groups.groups().size());
    }

    @Test
    void noGroundIsNoField() {
        FieldGroups groups = new FieldGroups(List.of(), 2, 1);
        assertTrue(groups.go(1));
        assertTrue(groups.groups().isEmpty());
    }

    @Test
    void aBoxIsWalkedInPiecesInTheOrderItIsReadIn() {
        Random random = new Random(8);
        for (int round = 0; round < 200; round++) {
            // Every third one so far apart that it is kept as a list.
            int far = round % 3 == 0 ? 4_000_000 : 1;
            FieldBox box = new FieldBox(-20 * far, -4, -20 * far, 20 * far, 4, 20 * far);
            for (int i = 0; i < 60; i++) {
                box.add((random.nextInt(41) - 20) * far, random.nextInt(9) - 4, (random.nextInt(41) - 20) * far);
            }
            List<Point> whole = new ArrayList<>(), walked = new ArrayList<>();
            box.forEach((x, y, z) -> whole.add(new Point(x, y, z)));
            FieldBox.Walk walk = box.walk();
            int left = 60;
            while (walk.next()) {
                walked.add(new Point(walk.x(), walk.y(), walk.z()));
                assertTrue(left-- > 0);
            }
            assertFalse(walk.next(), "it stays at its end");
            assertEquals(whole, walked);
        }
    }

    private static List<Point> ground(Random random, int spots) {
        List<Point> ground = new ArrayList<>();
        for (int i = 0; i < spots; i++) ground.add(new Point(random.nextInt(60), 60 + random.nextInt(4), random.nextInt(60)));
        return ground;
    }

    private static List<List<Point>> inOrder(List<Set<Point>> groups) {
        List<List<Point>> result = new ArrayList<>();
        for (Set<Point> group : groups) result.add(new ArrayList<>(group));
        return result;
    }
}
