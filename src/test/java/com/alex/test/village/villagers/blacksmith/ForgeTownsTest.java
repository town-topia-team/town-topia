package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.villagers.blacksmith.ForgeOrder.Piece;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing.*;
import static com.alex.test.village.villagers.blacksmith.ForgeTown.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * What must hold in every village, whatever it has: random villages, day by day, everybody picking up what is better
 * than their own. Which order is best was measured with tools/smith-sim; this only guards against a smith who stops,
 * makes what nobody takes, or leaves somebody without a tool.
 */
class ForgeTownsTest {

    private static final int VILLAGES = 400;

    private static final class Life {
        final Random random;
        final ForgeTown town = new ForgeTown();
        final boolean workersFirst;
        final double ironADay;
        IronWatch watch;
        final List<Piece> made = new ArrayList<>();

        Life(int seed) {
            random = new Random(seed);
            workersFirst = random.nextBoolean();
            ironADay = 1 + random.nextInt(24);
            town.with(PICKAXE, some(1 + random.nextInt(4))).with(AXE, some(random.nextInt(4))).with(HOE, some(random.nextInt(6)));
            town.guards(random.nextInt(9), STONE, -1, -1);
            town.leather = random.nextInt(30);
            town.stoneOff = random.nextInt(10) == 0;
            town.wood = 5000;
            town.stone = 5000;
        }

        private int[] some(int n) {
            return random.ints(n, -1, 2).toArray();
        }

        /** Iron comes in, he makes what the order says, and everybody takes what is better than their own. */
        void day(long day, int iron) {
            town.iron += iron;
            for (int guard = 0; ; guard++) {
                assertTrue(guard < 200, "never stops making things");
                watch = watch == null ? IronWatch.start(town.iron, day) : watch.see(town.iron, day);
                Piece piece = ForgeOrder.atOnce(town, workersFirst);
                if (piece == null) piece = ForgeOrder.next(town, workersFirst, watch.givenUp(day)).piece();
                if (piece == null) break;
                town.make(piece);
                made.add(piece);
                if (piece.tier() == IRON) watch = IronWatch.start(town.iron, day);
            }
            for (Thing thing : Thing.values()) {
                List<Integer> hands = town.hands.get(thing.ordinal()), shelf = town.shelf.get(thing.ordinal());
                for (int i = 0; i < hands.size(); i++) {
                    int best = shelf.stream().max(Integer::compare).orElse(-1);
                    if (best > hands.get(i)) {
                        shelf.remove((Integer) best);
                        hands.set(i, best);
                    }
                }
            }
        }

        boolean allOf(int tier) {
            return town.hands.stream().allMatch(hands -> hands.stream().allMatch(t -> t >= tier));
        }

        int left() {
            return town.shelf.stream().mapToInt(List::size).sum();
        }
    }

    @Test
    void everyVillageGetsItsIronAndNothingIsLeftOver() {
        for (int seed = 0; seed < VILLAGES; seed++) {
            Life life = new Life(seed);
            for (int day = 0; day < 400 && !life.allOf(IRON); day++) life.day(day, (int) life.ironADay);
            assertTrue(life.allOf(IRON), "village " + seed + " never gets its iron: " + life.town.hands);
            assertTrue(life.left() <= life.town.hands.get(SWORD.ordinal()).size() + 14, "village " + seed + " made too much: " + life.made);
            int made = life.made.size();
            for (int day = 400; day < 410; day++) life.day(day, 20);
            assertEquals(made, life.made.size(), "village " + seed + " has everything and he goes on");
        }
    }

    @Test
    void nobodyIsWithoutAToolForADay() {
        for (int seed = 0; seed < VILLAGES; seed++) {
            Life life = new Life(seed);
            life.town.stoneOff = false;
            life.day(0, 0);
            for (Thing tool : new Thing[]{PICKAXE, AXE, HOE, SWORD}) {
                assertTrue(life.town.hands.get(tool.ordinal()).stream().allMatch(t -> t >= STONE), "village " + seed + ", " + tool);
            }
        }
    }

    @Test
    void whenTheIronStopsHeMakesWhatItPaysFor() {
        for (int seed = 0; seed < VILLAGES; seed++) {
            Life life = new Life(seed);
            for (int day = 0; day < 5; day++) life.day(day, (int) life.ironADay);
            for (int day = 5; day < 60 && !life.allOf(IRON); day++) life.day(day, 0);
            boolean couldPay = false;
            for (Thing thing : Thing.values()) {
                couldPay |= life.town.hands.get(thing.ordinal()).stream().anyMatch(t -> t < IRON)
                        && life.town.iron >= ForgeTown.cost(thing) && life.town.lying(thing, IRON) == 0;
            }
            assertFalse(couldPay, "village " + seed + " sits on " + life.town.iron + " iron: " + life.town.hands);
        }
    }
}
