package com.alex.test.village.brain;

import com.alex.test.village.brain.EveningPlanner.Current;
import com.alex.test.village.brain.EveningPlanner.Decision;
import com.alex.test.village.brain.EveningPlanner.Facts;
import com.alex.test.village.brain.EveningPlanner.Favourite;
import com.alex.test.village.brain.EveningPlanner.NightType;
import com.alex.test.village.brain.EveningPlanner.Plan;
import com.alex.test.village.brain.EveningPlanner.Sequence;
import com.alex.test.village.brain.EveningPlanner.Step;
import com.alex.test.village.brain.EveningSchedule.Phase;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EveningPlannerTest {

    /** A civilian with nothing special going on; tests change one fact at a time. */
    private static final class F {
        Phase phase = Phase.GATHER;
        Current current = Current.NONE;
        Step step = Step.HOME;
        boolean last = true;
        boolean defender, water, depositDue, tavern, library, bard, stayComplete,
                visitActive, visitWanted, chores, leaveEarly, meal, visitChat,
                washDue, washFirst, hungerCritical;

        F phase(Phase p)       { phase = p; return this; }
        F current(Current c)   { current = c; return this; }
        F step(Step s)         { step = s; return this; }
        F notLast()            { last = false; return this; }
        F defender()           { defender = true; return this; }
        F water()              { water = true; return this; }
        F depositDue()         { depositDue = true; return this; }
        F tavern()             { tavern = true; return this; }
        F library()            { library = true; return this; }
        F bard()               { bard = true; return this; }
        F stayComplete()       { stayComplete = true; return this; }
        F visitActive()        { visitActive = true; return this; }
        F visitWanted()        { visitWanted = true; return this; }
        F chores()             { chores = true; return this; }
        F leaveEarly()         { leaveEarly = true; return this; }
        F meal()               { meal = true; return this; }
        F visitChat()          { visitChat = true; return this; }
        F washDue()            { washDue = true; return this; }
        F washFirst()          { washFirst = true; return this; }
        F hungerCritical()     { hungerCritical = true; return this; }

        Decision decide() {
            return EveningPlanner.decide(new Facts(phase, current, defender, water, depositDue, step, last,
                    tavern, library, bard, stayComplete, visitActive, visitWanted, chores, leaveEarly, meal,
                    visitChat, washDue, washFirst, hungerCritical));
        }
    }

    private static F civilian() { return new F(); }

    @Test
    void daytimeIsLeftToTheOrdinaryScoringAndDefendersKeepTheirShift() {
        for (Current c : Current.values()) {
            assertEquals(Decision.KEEP, civilian().phase(Phase.DAY).current(c).depositDue().decide());
            assertEquals(Decision.KEEP, civilian().defender().current(c).step(Step.TAVERN).tavern().decide());
        }
    }

    @Test
    void theDepositComesFirstThenTheStep() {
        assertEquals(Decision.DEPOSIT, civilian().phase(Phase.WIND_DOWN).current(Current.WORK).depositDue().decide());
        assertEquals(Decision.DEPOSIT, civilian().current(Current.WORK).depositDue().step(Step.TAVERN).tavern().decide());
        assertEquals(Decision.KEEP, civilian().current(Current.WORK_LOCKED).depositDue().decide());
        assertEquals(Decision.CHORES, civilian().phase(Phase.WIND_DOWN).step(Step.CHORES).chores().decide());
        assertEquals(Decision.HOME, civilian().phase(Phase.WIND_DOWN).step(Step.CHORES).decide());
    }

    @Test
    void aDirtyFarmerWashesBeforeOrAfterTheDepositAndBeforeBed() {
        assertEquals(Decision.DEPOSIT, civilian().current(Current.WORK).depositDue().washDue().decide());
        assertEquals(Decision.WASH, civilian().current(Current.WORK).depositDue().washDue().washFirst().decide());
        assertEquals(Decision.WASH, civilian().current(Current.HOME).washDue().decide());
        assertEquals(Decision.KEEP, civilian().current(Current.WASH).washDue().decide());
        assertEquals(Decision.WASH, civilian().phase(Phase.NIGHT).current(Current.HOME).washDue().decide());
        assertEquals(Decision.WASH, civilian().leaveEarly().washDue().decide());
        assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(Current.SLEEP).washDue().decide());
        assertEquals(Decision.DEPOSIT, civilian().depositDue().washDue().washFirst().hungerCritical().decide());
    }

    @Test
    void eachStepGoesToItsVenue() {
        assertEquals(Decision.TAVERN, civilian().current(Current.HOME).step(Step.TAVERN).tavern().decide());
        assertEquals(Decision.LIBRARY, civilian().current(Current.HOME).step(Step.LIBRARY).library().decide());
        assertEquals(Decision.KEEP, civilian().current(Current.HOME).step(Step.HOME).tavern().decide());
        assertEquals(Decision.VISIT, civilian().current(Current.HOME).step(Step.VISIT).visitWanted().decide());
        assertEquals(Decision.HOME, civilian().current(Current.TAVERN).step(Step.VISIT).decide());
        assertEquals(Decision.BARD_SET, civilian().current(Current.HOME).step(Step.BARD).bard().tavern().decide());
        assertEquals(Decision.HOME, civilian().current(Current.BARD_SET).step(Step.BARD).tavern().decide());
    }

    @Test
    void bardKeepsPerformingThroughoutTheGathering() {
        assertEquals(Step.BARD, EveningPlanner.stepAt(Plan.BARD, Sequence.SINGLE, 0));
        assertEquals(Decision.KEEP, civilian().current(Current.BARD_SET).step(Step.BARD).bard().tavern().decide());
        assertEquals(Decision.BARD_SET, civilian().current(Current.HOME).step(Step.BARD).bard().tavern().decide());
    }

    @Test
    void aFullOrUnreachableVenueBecomesAVisitOrHome() {
        assertEquals(Decision.VISIT, civilian().current(Current.TAVERN).step(Step.TAVERN).visitWanted().decide());
        assertEquals(Decision.HOME, civilian().current(Current.TAVERN).step(Step.TAVERN).decide());
        assertEquals(Decision.HOME, civilian().current(Current.LIBRARY).step(Step.LIBRARY).decide());
    }

    @Test
    void theLastVenueKeepsItsGuestUntilTheLaterOfStayAndLeavingTime() {
        // Before leaving time a used-up stay at the last venue does not send anyone home.
        assertEquals(Decision.KEEP, civilian().current(Current.TAVERN).step(Step.TAVERN).tavern()
                .stayComplete().decide());
        // After leaving time, only once the stay is used up.
        assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(Current.TAVERN).step(Step.TAVERN)
                .tavern().decide());
        assertEquals(Decision.BEDTIME, civilian().phase(Phase.NIGHT).current(Current.TAVERN).step(Step.TAVERN)
                .tavern().stayComplete().decide());
        // Interrupted and back: it returns to finish the stay.
        assertEquals(Decision.TAVERN, civilian().phase(Phase.NIGHT).step(Step.TAVERN).tavern().decide());
    }

    @Test
    void anEarlierVenueEndsWithItsStay() {
        // Tavern first, a visit after: the tavern is left as soon as the stay is used up.
        assertEquals(Decision.HOME, civilian().current(Current.TAVERN).step(Step.TAVERN).notLast()
                .tavern().stayComplete().decide());
        assertEquals(Decision.KEEP, civilian().current(Current.TAVERN).step(Step.TAVERN).notLast()
                .tavern().decide());
    }

    @Test
    void visitsUnderWayAreFinishedButNoneStartAfterLeavingTime() {
        assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(Current.VISIT).step(Step.VISIT)
                .visitActive().decide());
        assertEquals(Decision.BEDTIME, civilian().phase(Phase.NIGHT).current(Current.HOME).step(Step.VISIT)
                .visitWanted().decide());
    }

    @Test
    void homeAndEarlySleepersGoToBedAtTheirLeavingTime() {
        assertEquals(Decision.BEDTIME, civilian().phase(Phase.NIGHT).current(Current.HOME).decide());
        assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(Current.SLEEP).decide());
    }

    @Test
    void chatsDangerAndNeeds() {
        for (Current c : new Current[]{Current.FLEE, Current.EAT, Current.FETCH_FOOD, Current.CHEST}) {
            assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(c).decide());
        }
        assertEquals(Decision.KEEP, civilian().current(Current.CONVERSE).step(Step.TAVERN).tavern().decide());
        assertEquals(Decision.BEDTIME, civilian().phase(Phase.NIGHT).current(Current.CONVERSE).decide());
        assertEquals(Decision.KEEP, civilian().phase(Phase.NIGHT).current(Current.CONVERSE).visitChat().decide());
        assertEquals(Decision.BEDTIME, civilian().phase(Phase.NIGHT).current(Current.CONVERSE).visitChat()
                .leaveEarly().decide());
        assertEquals(Decision.BEDTIME, civilian().current(Current.TAVERN).step(Step.TAVERN).tavern()
                .leaveEarly().decide());
        assertEquals(Decision.EAT, civilian().current(Current.TAVERN).step(Step.TAVERN).tavern().meal().decide());
    }

    // =========================================================================
    // Plans
    // =========================================================================

    private static Map<Plan, Integer> rollMany(double[] w, int n) {
        Random r = new Random(7);
        Map<Plan, Integer> counts = new EnumMap<>(Plan.class);
        for (int i = 0; i < n; i++) {
            counts.merge(EveningPlanner.rollPlan(w, true, true, r.nextDouble(), r.nextDouble()), 1, Integer::sum);
        }
        return counts;
    }

    @Test
    void theWeightsFollowTheTableAndABothVillageIsNotQuieterAtTheTavern() {
        assertArrayEquals(new double[]{10, 60, 20, 10}, EveningPlanner.weights(true, true));
        assertArrayEquals(new double[]{10, 60, 0, 30}, EveningPlanner.weights(true, false));
        assertArrayEquals(new double[]{20, 0, 50, 30}, EveningPlanner.weights(false, true));
        assertArrayEquals(new double[]{35, 0, 0, 65}, EveningPlanner.weights(false, false));
        double both = EveningPlanner.weights(true, true)[1] / 100.0;
        double tavernOnly = EveningPlanner.weights(true, false)[1] / 100.0;
        assertTrue(both >= tavernOnly);
        Map<Plan, Integer> counts = rollMany(EveningPlanner.weights(true, true), 100_000);
        assertEquals(0.60, counts.get(Plan.TAVERN) / 100_000.0, 0.01);
        assertEquals(0.20, counts.get(Plan.LIBRARY) / 100_000.0, 0.01);
    }

    @Test
    void aFavouriteDoublesItsWeightButNeverAddsAMissingVenue() {
        double[] w = {10, 60, 20, 10};
        assertEquals(120, EveningPlanner.favouriteWeights(w, Favourite.TAVERN_REGULAR)[1], 1e-9);
        assertEquals(40, EveningPlanner.favouriteWeights(w, Favourite.BOOKWORM)[2], 1e-9);
        assertEquals(20, EveningPlanner.favouriteWeights(w, Favourite.HOMEBODY)[0], 1e-9);
        assertEquals(0, EveningPlanner.favouriteWeights(new double[]{10, 60, 0, 30}, Favourite.BOOKWORM)[2], 1e-9);
    }

    @Test
    void favouritesLeanOnTraitsAndJobs() {
        int bookworms = 0, regulars = 0;
        for (int roll = 0; roll < 1000; roll++) {
            if (EveningPlanner.favourite(roll, 1.0, 0.5, EveningPlanner.JobLean.LIBRARY) == Favourite.BOOKWORM) bookworms++;
            if (EveningPlanner.favourite(roll, 0.0, 1.0, EveningPlanner.JobLean.TAVERN) == Favourite.TAVERN_REGULAR) regulars++;
        }
        assertTrue(bookworms > 400, "bookworms " + bookworms);
        assertTrue(regulars > 350, "regulars " + regulars);
    }

    @Test
    void habitNudgesAndNeverGoesNegative() {
        double[] w = {10, 60, 20, 10};
        assertEquals(65, EveningPlanner.habitWeights(w, Plan.TAVERN, 5)[1], 1e-9);
        assertEquals(55, EveningPlanner.habitWeights(w, Plan.TAVERN, -5)[1], 1e-9);
        assertEquals(0, EveningPlanner.habitWeights(new double[]{10, 3, 0, 0}, Plan.TAVERN, -5)[1], 1e-9);
        assertEquals(0, EveningPlanner.habitWeights(new double[]{10, 60, 0, 30}, Plan.LIBRARY, 5)[2], 1e-9);
    }

    @Test
    void eachWeekHasOneTavernNightAndOneQuietNight() {
        UUID village = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
        for (long week = 0; week < 50; week++) {
            int tavern = 0, quiet = 0;
            for (long d = week * 7; d < week * 7 + 7; d++) {
                NightType t = EveningPlanner.nightType(village, d);
                if (t == NightType.TAVERN_NIGHT) tavern++;
                if (t == NightType.QUIET_NIGHT) quiet++;
            }
            assertEquals(1, tavern);
            assertEquals(1, quiet);
        }
        double[] w = {10, 60, 20, 10};
        assertEquals(90, EveningPlanner.nightWeights(w, NightType.TAVERN_NIGHT)[1], 1e-9);
        double[] q = EveningPlanner.nightWeights(w, NightType.QUIET_NIGHT);
        assertEquals(15, q[0], 1e-9);
        assertEquals(30, q[2], 1e-9);
        assertEquals(45, q[1], 1e-9);
    }

    @Test
    void homebodyStreaksAreTwentyFivePercentAndOneToThreeNights() {
        int streaks = 0;
        for (int roll = 0; roll < 100; roll++) {
            int nights = EveningPlanner.homebodyNights(roll, roll * 7);
            if (nights > 0) {
                streaks++;
                assertTrue(nights >= 1 && nights <= 3);
            }
        }
        assertEquals(25, streaks);
    }

    @Test
    void sociabilityMovesUpToTenPoints() {
        double[] base = EveningPlanner.weights(true, false);
        assertEquals(20, EveningPlanner.socialWeights(base, 0.0)[0], 1e-9);
        assertEquals(1, EveningPlanner.socialWeights(base, 1.0)[0], 1e-9);
    }

    // =========================================================================
    // Sequences
    // =========================================================================

    @Test
    void tavernGoersRollTheirOrderFortyThirtyThirty() {
        Map<Sequence, Integer> counts = new EnumMap<>(Sequence.class);
        for (int roll = 0; roll < 100; roll++) {
            for (int after = 0; after < 100; after += 50) {
                counts.merge(EveningPlanner.rollSequence(Plan.TAVERN, roll, after), 1, Integer::sum);
            }
        }
        assertEquals(80, counts.get(Sequence.CHORES_THEN_TAVERN));
        assertEquals(30, counts.get(Sequence.TAVERN_THEN_VISIT));
        assertEquals(30, counts.get(Sequence.TAVERN_THEN_CHORES));
        assertEquals(60, counts.get(Sequence.VISIT_THEN_TAVERN));
        assertEquals(Sequence.CHORES_THEN_LIBRARY, EveningPlanner.rollSequence(Plan.LIBRARY, 10, 0));
        assertEquals(Sequence.SINGLE, EveningPlanner.rollSequence(Plan.LIBRARY, 60, 0));
        assertEquals(Sequence.SINGLE, EveningPlanner.rollSequence(Plan.HOME, 10, 0));
    }

    @Test
    void theLeaveRuleAppliesOnlyToTheLastStep() {
        assertArrayEquals(new Step[]{Step.TAVERN, Step.VISIT}, EveningPlanner.steps(Plan.TAVERN, Sequence.TAVERN_THEN_VISIT));
        assertFalse(EveningPlanner.isLastStep(Plan.TAVERN, Sequence.TAVERN_THEN_VISIT, 0));
        assertTrue(EveningPlanner.isLastStep(Plan.TAVERN, Sequence.TAVERN_THEN_VISIT, 1));
        assertFalse(EveningPlanner.isLastStep(Plan.TAVERN, Sequence.TAVERN_THEN_CHORES, 0));
        assertTrue(EveningPlanner.isLastStep(Plan.TAVERN, Sequence.CHORES_THEN_TAVERN, 1));
        assertTrue(EveningPlanner.isLastStep(Plan.TAVERN, Sequence.VISIT_THEN_TAVERN, 1));
        assertTrue(EveningPlanner.isLastStep(Plan.LIBRARY, Sequence.CHORES_THEN_LIBRARY, 1));
        assertEquals(Step.HOME, EveningPlanner.stepAt(Plan.TAVERN, Sequence.TAVERN_THEN_VISIT, 2));
    }

    // =========================================================================
    // Guest lists
    // =========================================================================

    @Test
    void guestsAreAdmittedOnlyWhileTheRoomIsNeverOverFull() {
        // Capacity 2. Guest 0 and 1 overlap all evening; 2 overlaps both: refused.
        // Guest 3 comes after guest 1 has left: admitted in its place.
        long[] starts = {12_300, 12_400, 12_500, 14_000};
        long[] ends   = {15_000, 13_900, 13_000, 15_200};
        boolean[] in = EveningPlanner.admit(starts, ends, 2);
        assertArrayEquals(new boolean[]{true, true, false, true}, in);
        assertArrayEquals(new boolean[]{false, false}, EveningPlanner.admit(new long[]{1, 2}, new long[]{5, 6}, 0));
    }

    @Test
    void theAdmittedNeverExceedCapacityAtAnyMoment() {
        Random r = new Random(11);
        for (int trial = 0; trial < 200; trial++) {
            int n = 20, capacity = 1 + r.nextInt(6);
            long[] s = new long[n], e = new long[n];
            for (int i = 0; i < n; i++) {
                s[i] = 12_000 + r.nextInt(2_000);
                e[i] = s[i] + 300 + r.nextInt(2_500);
            }
            boolean[] in = EveningPlanner.admit(s, e, capacity);
            for (long t = 12_000; t < 17_000; t += 25) {
                int present = 0;
                for (int i = 0; i < n; i++) if (in[i] && s[i] <= t && t < e[i]) present++;
                assertTrue(present <= capacity, "over capacity at " + t);
            }
        }
    }

    @Test
    void aFavouriteThatSticksIsPickedOnMostNights() {
        double[] w = EveningPlanner.weights(true, true);
        int favourite = 0, nights = 10_000;
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < nights; i++) {
            EveningPlanner.Plan p = EveningPlanner.rollWithFavourite(w, EveningPlanner.Favourite.BOOKWORM, 80,
                    true, true, r.nextDouble(), r.nextDouble(), r.nextDouble());
            if (p == EveningPlanner.Plan.LIBRARY) favourite++;
        }
        assertTrue(favourite > nights * 0.77 && favourite < nights * 0.83, "library nights " + favourite);
    }

    @Test
    void aNightForAChangeNeverLandsOnTheFavourite() {
        double[] w = EveningPlanner.weights(true, true);
        for (double roll = 0; roll < 1; roll += 0.01) {
            EveningPlanner.Plan p = EveningPlanner.rollWithFavourite(w, EveningPlanner.Favourite.TAVERN_REGULAR, 80,
                    true, true, 0.95, roll, roll);
            assertNotEquals(EveningPlanner.Plan.TAVERN, p);
        }
    }

    @Test
    void aFavouriteTheVillageLacksOrCannotReachFallsBackToTheRoll() {
        double[] noLibrary = EveningPlanner.weights(true, false);
        assertEquals(EveningPlanner.rollPlan(noLibrary, true, true, 0.3, 0.6),
                EveningPlanner.rollWithFavourite(noLibrary, EveningPlanner.Favourite.BOOKWORM, 80, true, true, 0.0, 0.3, 0.6));
        double[] both = EveningPlanner.weights(true, true);
        assertNotEquals(EveningPlanner.Plan.LIBRARY,
                EveningPlanner.rollWithFavourite(both, EveningPlanner.Favourite.BOOKWORM, 80, true, false, 0.0, 0.5, 0.5));
    }

    @Test
    void chanceZeroIsThePlainRoll() {
        double[] w = EveningPlanner.weights(true, true);
        for (double roll = 0; roll < 1; roll += 0.05) {
            assertEquals(EveningPlanner.rollPlan(w, true, true, roll, 1 - roll),
                    EveningPlanner.rollWithFavourite(w, EveningPlanner.Favourite.VISITOR, 0, true, true, 0.0, roll, 1 - roll));
        }
    }
}
