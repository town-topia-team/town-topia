package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.CropSample;
import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Numbers kept per spot, and the two rules that work on them: which plot a tile is in, and which crop wins the vote. */
class FieldNumbersTest {

    @Test
    void aSpotNobodyWroteOnHasNoNumber() {
        FieldNumbers numbers = new FieldNumbers(0, 60, 0, 4, 62, 4);
        numbers.put(4, 62, 4, 7);
        numbers.put(5, 62, 4, 9);
        assertEquals(7, numbers.get(4, 62, 4));
        assertEquals(0, numbers.get(4, 61, 4));
        assertEquals(0, numbers.get(5, 62, 4), "outside the box nothing is kept");
    }

    /** A field so wide that it has no room for a number per spot must still answer the same. */
    @Test
    void aGiantFieldAnswersLikeASmallOne() {
        Random random = new Random(4);
        for (int size : new int[] {20, 3000}) {
            FieldNumbers numbers = new FieldNumbers(-size, 50, -size, size, 53, size);
            Map<Point, Integer> plain = new HashMap<>();
            for (int i = 0; i < 500; i++) {
                Point at = new Point(random.nextInt(2 * size + 1) - size, 50 + random.nextInt(4), random.nextInt(2 * size + 1) - size);
                int number = 1 + random.nextInt(9);
                numbers.put(at.x(), at.y(), at.z(), number);
                plain.put(at, number);
            }
            for (Map.Entry<Point, Integer> entry : plain.entrySet()) {
                Point at = entry.getKey();
                assertEquals(entry.getValue(), numbers.get(at.x(), at.y(), at.z()));
                assertEquals(plain.getOrDefault(new Point(at.x() + 1, at.y(), at.z()), 0), numbers.get(at.x() + 1, at.y(), at.z()));
            }
        }
    }

    @Test
    void plotsAreTheSameGroupsAsTheListOfPlots() {
        Random random = new Random(5);
        for (int round = 0; round < 300; round++) {
            Set<Point> tiles = new HashSet<>();
            int size = 3 + random.nextInt(20), filled = 10 + random.nextInt(80);
            for (int x = 0; x < size; x++) for (int z = 0; z < size; z++)
                if (random.nextInt(100) < filled) tiles.add(new Point(x - 9, 60 + random.nextInt(2), z));
            FieldNumbers plots = FarmerPlanning.numberPlots(FieldBox.around(tiles));
            Map<Integer, Set<Point>> byNumber = new HashMap<>();
            for (Point tile : tiles) byNumber.computeIfAbsent(plots.get(tile.x(), tile.y(), tile.z()), n -> new HashSet<>()).add(tile);
            assertEquals(new HashSet<>(FarmerPlanning.tightlyConnectedComponents(tiles)), new HashSet<>(byNumber.values()));
            assertEquals(false, byNumber.containsKey(0), "every tile has a plot");
        }
    }

    /** The vote by numbers beside the vote by names, ties and the last answer included. */
    @Test
    void theVoteByNumbersIsTheVoteByNames() {
        String[] names = {"beetroot", "carrot", "potato", "wheat"};
        Random random = new Random(6);
        for (int round = 0; round < 20_000; round++) {
            List<CropSample> samples = new ArrayList<>();
            int[] weights = new int[names.length];
            for (int i = random.nextInt(random.nextBoolean() ? 4 : 17); i > 0; i--) {
                int crop = random.nextInt(names.length), dx = random.nextInt(6) - 3, dz = random.nextInt(6) - 3;
                samples.add(new CropSample(names[crop], dx, dz));
                weights[crop] += FarmerPlanning.voteWeight(dx, dz);
            }
            int previous = random.nextInt(names.length + 1) - 1;
            int winner = FarmerPlanning.strongest(weights, previous);
            assertEquals(FarmerPlanning.weightedCropChoice(samples, previous < 0 ? null : names[previous]),
                    winner < 0 ? Optional.empty() : Optional.of(names[winner]));
        }
    }

    @Test
    void theMainCropFromCountsIsTheMainCropFromTheList() {
        assertEquals(NewGround.mainCrop(List.of("wheat", "carrot", "wheat")), NewGround.mainCrop(Map.of("wheat", 2, "carrot", 1)));
        assertEquals(Optional.of("carrot"), NewGround.mainCrop(Map.of("wheat", 2, "carrot", 2)), "a tie goes by name");
        assertEquals(Optional.empty(), NewGround.mainCrop(Map.of()));
    }
}
