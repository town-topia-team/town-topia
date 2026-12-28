package com.alex.test.village.villagers.blacksmith;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What the smith burns, and what he fetches for it: full loads, the handles kept, never stuck. */
class ForgeFuelTest {

    private static final float PER_COAL = 8f;

    private static ForgeFuel.Fetch fetch(int load, int coal, int wood, int coalStored, int woodStored) {
        return ForgeFuel.fetch(load, 0f, PER_COAL, coal, wood, coalStored, woodStored);
    }

    @Test
    void aFullLoadGetsAllItsCoalInOneTrip() {
        assertEquals(new ForgeFuel.Fetch(2, 0), fetch(16, 0, 0, 40, 500));
        assertEquals(new ForgeFuel.Fetch(1, 0), fetch(3, 0, 0, 40, 500));
    }

    @Test
    void withoutCoalHeFetchesWoodForTheWholeLoad() {
        // A log smelts one and a half: eleven for sixteen, not the two of before.
        assertEquals(new ForgeFuel.Fetch(0, 11), fetch(16, 0, 0, 0, 500));
    }

    @Test
    void theLastFourCoalStayForTheTorches() {
        assertEquals(new ForgeFuel.Fetch(1, 0), fetch(16, 0, 0, 5, 500));
        assertEquals(new ForgeFuel.Fetch(0, 11), fetch(16, 0, 0, 4, 500));
    }

    @Test
    void thirtyTwoLogsStayUnlessNothingElseBurns() {
        assertEquals(new ForgeFuel.Fetch(0, 3), fetch(16, 0, 0, 0, 35));
        // Fewer than that in storage: the small load he always made, never none.
        assertEquals(new ForgeFuel.Fetch(0, 2), fetch(16, 0, 0, 0, 20));
        assertEquals(new ForgeFuel.Fetch(0, 1), fetch(16, 0, 0, 0, 1));
        // Not again once he has enough for a small load.
        assertEquals(ForgeFuel.Fetch.NONE, fetch(16, 0, 2, 0, 20));
    }

    @Test
    void oreOnlyForSaleNeverBurnsTheLastFuel() {
        assertEquals(ForgeFuel.Fetch.NONE, spare(16, 4, 20), "two logs a trip, until none were left");
        assertEquals(new ForgeFuel.Fetch(2, 0), spare(16, 40, 20));
        assertEquals(new ForgeFuel.Fetch(0, 6), spare(16, 4, 38));
        assertEquals(ForgeFuel.Fetch.NONE, spare(16, 3, 0));
    }

    private static ForgeFuel.Fetch spare(int load, int coalStored, int woodStored) {
        return ForgeFuel.fetchToSpare(load, 0f, PER_COAL, 0, 0, coalStored, woodStored);
    }

    @Test
    void whatCanBeSparedIsWhatLiesAboveTheLastFuel() {
        assertEquals(0, ForgeFuel.toSpare(0f, PER_COAL, 0, 0, 4, 32));
        assertEquals(8, ForgeFuel.toSpare(0f, PER_COAL, 0, 0, 5, 32));
        assertEquals(9, ForgeFuel.toSpare(0f, PER_COAL, 0, 0, 0, 38));
        assertEquals(8, ForgeFuel.toSpare(0f, PER_COAL, 1, 0, 0, 0), "what he carries is fetched already");
        assertEquals(5, ForgeFuel.toSpare(5.5f, PER_COAL, 0, 0, 0, 0));
    }

    @Test
    void theLastCoalIsBurntWhenThereIsNothingElseAtAll() {
        assertEquals(new ForgeFuel.Fetch(1, 0), fetch(16, 0, 0, 3, 0));
    }

    @Test
    void nothingIsFetchedWhenThePackOrTheFireStillPaysForIt() {
        assertEquals(ForgeFuel.Fetch.NONE, fetch(16, 2, 0, 40, 500));
        assertEquals(ForgeFuel.Fetch.NONE, ForgeFuel.fetch(5, 5.5f, PER_COAL, 0, 0, 40, 500));
        assertEquals(ForgeFuel.Fetch.NONE, fetch(16, 0, 0, 0, 0));
    }

    @Test
    void handlesAreNeverBurnt() {
        assertEquals(0, ForgeFuel.burnable(3, 0, 3));
        assertEquals(1, ForgeFuel.burnable(4, 0, 3));
        assertEquals(1, ForgeFuel.burnable(0, 3, 1), "the odd plank");
        assertEquals(0, ForgeFuel.burnable(0, 2, 1));
        assertEquals(4, ForgeFuel.burnable(2, 2, 0));
        assertEquals(0, ForgeFuel.burnable(1, 0, 5));
    }

    @Test
    void planksBurnBeforeLogs() {
        assertEquals(ForgeFuel.Wood.PLANK, ForgeFuel.nextWood(2, 1, 1));
        assertEquals(ForgeFuel.Wood.LOG, ForgeFuel.nextWood(2, 0, 1));
        assertEquals(ForgeFuel.Wood.NONE, ForgeFuel.nextWood(1, 0, 1));
    }

    @Test
    void whatTheVillageCanSmeltCountsTheFireCoalAndSpareWood() {
        assertEquals(0, ForgeFuel.smelts(0f, PER_COAL, 0, 0));
        assertEquals(1, ForgeFuel.smelts(0f, PER_COAL, 0, 1));
        assertEquals(19, ForgeFuel.smelts(.5f, PER_COAL, 2, 2));
    }

    @Test
    void coalGoesFirstDownToTheLastFourThenWoodThenTheRest() {
        assertTrue(ForgeFuel.burnsCoal(5, 100));
        assertFalse(ForgeFuel.burnsCoal(4, 100));
        assertTrue(ForgeFuel.burnsCoal(4, 0));
        assertFalse(ForgeFuel.burnsCoal(0, 0));
    }

    @Test
    void whatHeCanMakeNeedsFuelForItsRawIronBesidesTheHandles() {
        // Three raw for a pickaxe, one log for its handle: two more logs smelt them.
        assertTrue(ForgeFuel.pays(3, 0f, PER_COAL, 0, 3, 0, 1));
        assertFalse(ForgeFuel.pays(3, 0f, PER_COAL, 0, 2, 0, 1));
        assertTrue(ForgeFuel.pays(3, 0f, PER_COAL, 1, 1, 0, 1));
        assertTrue(ForgeFuel.pays(0, 0f, PER_COAL, 0, 0, 0, 0), "ingots need no fire");
    }

    /** Any pack and any storage: he either goes with at least one smelt, or there is truly nothing to burn. */
    @Test
    void heIsNeverStuckAndNeverRunsForEver() {
        Random random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            float perCoal = 8 + 4 * random.nextFloat();
            int load = 1 + random.nextInt(16), coal = random.nextInt(3), logs = random.nextInt(4), planks = random.nextInt(4);
            int handles = random.nextInt(5), coalStored = random.nextInt(10), woodStored = random.nextInt(60);
            int wood = ForgeFuel.burnable(logs, planks, handles);
            boolean any = ForgeFuel.smelts(0f, perCoal, coal + coalStored, wood + woodStored) >= 1;
            int trips = 0;
            while (true) {
                ForgeFuel.Fetch fetch = ForgeFuel.fetch(load, 0f, perCoal, coal, wood, coalStored, woodStored);
                if (fetch.none()) break;
                assertTrue(fetch.coal() == 0 || fetch.wood() == 0, "one kind a trip");
                assertTrue(fetch.coal() <= coalStored && fetch.wood() <= woodStored);
                coal += fetch.coal();
                coalStored -= fetch.coal();
                wood += fetch.wood();
                woodStored -= fetch.wood();
                assertTrue(++trips <= 2, "at most a trip for coal and one for wood");
            }
            assertEquals(any, ForgeFuel.smelts(0f, perCoal, coal, wood) >= 1);
        }
    }

    /**
     * Storage is piles of different woods, and a trip brings one of them, whichever lies in front. Whatever the
     * piles, a piece the village can pay for gets its fire: he used to give up after two odd planks, bring them
     * back and start over, with two hundred logs behind them.
     */
    @Test
    void oddPlanksInFrontNeverKeepHimFromTheFurnace() {
        assertTrue(reachesTheFire(4, 1, 0, new int[]{-1, -1, 200}), "a birch plank, a jungle plank, 200 oak logs");
        assertTrue(reachesTheFire(4, 1, 1, new int[]{-1, -1, -1, 200}));
        assertTrue(reachesTheFire(4, 0, 0, new int[]{2, -2, 200}));
        Random random = new Random(11);
        for (int i = 0; i < 20_000; i++) {
            int[] piles = new int[1 + random.nextInt(6)];
            int logs = 0, planks = 0;
            for (int p = 0; p < piles.length; p++) {
                int n = 1 + (random.nextBoolean() ? 0 : random.nextInt(90));
                boolean plank = random.nextBoolean();
                piles[p] = plank ? -n : n;
                if (plank) planks += n;
                else logs += n;
            }
            int piece = random.nextInt(2), planned = piece + random.nextInt(4);
            if (!ForgeFuel.pays(1, 0f, PER_COAL, 0, logs, planks, piece)) continue;
            assertTrue(reachesTheFire(planned, piece, 0, piles), planned + " " + piece + " " + java.util.Arrays.toString(piles));
        }
    }

    /** The trips he makes, a pile at a time: above zero logs, below zero planks. */
    private static boolean reachesTheFire(int planned, int piece, int logs, int[] piles) {
        int planks = 0, trips = 0;
        while (true) {
            int stored = 0;
            for (int pile : piles) stored += Math.abs(pile);
            boolean canSmelt = ForgeFuel.pays(1, 0f, PER_COAL, 0, logs, planks, piece);
            ForgeFuel.Fetch fetch = ForgeFuel.fetch(16, 0f, PER_COAL, 0, ForgeFuel.burnable(logs, planks, planned), 0, stored);
            if (fetch.none() || !ForgeFuel.mayFetch(trips, canSmelt)) {
                return ForgeFuel.pays(1, 0f, PER_COAL, 0, logs, planks, ForgeFuel.handlesKept(logs, planks, planned, piece));
            }
            assertTrue(++trips <= piles.length + 1, "he runs for ever");
            int ask = fetch.wood() + Math.max(0, planned - logs - planks / 2);
            for (int p = 0; p < piles.length; p++) {
                if (piles[p] == 0) continue;
                int n = Math.min(ask, Math.abs(piles[p]));
                if (piles[p] > 0) logs += n;
                else planks += n;
                piles[p] -= Integer.signum(piles[p]) * n;
                break;
            }
        }
    }

    @Test
    void woodForLaterHandlesBurnsOnlyWhenNothingElseWould() {
        assertEquals(3, ForgeFuel.handlesKept(9, 0, 3, 1), "enough for all of them and the fire");
        assertEquals(1, ForgeFuel.handlesKept(2, 0, 3, 1), "the next handle stays, the later ones do not");
        assertEquals(1, ForgeFuel.handlesKept(1, 0, 3, 1), "the next handle is never burnt");
        assertEquals(0, ForgeFuel.handlesKept(0, 2, 2, 0));
    }

    @Test
    void whatPaysAlsoBurns() {
        // "Can smelt" and "what goes into the fire" must agree, or he walks to a furnace that never lights, again and again.
        for (int logs = 0; logs <= 4; logs++) {
            for (int planks = 0; planks <= 8; planks++) {
                for (int handles = 0; handles <= 4; handles++) {
                    assertEquals(ForgeFuel.nextWood(logs, planks, handles) != ForgeFuel.Wood.NONE,
                            ForgeFuel.pays(1, 0f, PER_COAL, 0, logs, planks, handles),
                            logs + " logs, " + planks + " planks, " + handles + " handles");
                }
            }
        }
    }

    @Test
    void twoTripsAreEnoughOnceSomethingBurns() {
        assertTrue(ForgeFuel.mayFetch(1, true));
        assertFalse(ForgeFuel.mayFetch(2, true));
        assertTrue(ForgeFuel.mayFetch(2, false));
        assertFalse(ForgeFuel.mayFetch(8, false), "never for ever");
    }
}
