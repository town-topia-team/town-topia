package com.alex.test.village.letters;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VillageLettersTest {

    private static final VillageFacts EMPTY = facts(Set.of(), Map.of(), 2, false, false, true);

    private static VillageFacts facts(Set<String> buildings, Map<String, Integer> workers, int villagers,
                                      boolean raidsOff, boolean birthsOff, boolean bed) {
        return new VillageFacts(buildings, workers, villagers, 0, 0, 0, 0, raidsOff, birthsOff, bed);
    }

    private static VillageFacts everything() {
        Set<String> buildings = new HashSet<>();
        for (Newcomer who : Newcomer.values()) for (Wish wish : who.wishes()) buildings.add(wish.what());
        return new VillageFacts(buildings, Map.of("MINER", 2, "COOK", 1, "GUARD", 3, "FARMER", 2), 20, 1, 4, 20, 1,
                false, false, true);
    }

    @Test
    void nobodyAsksForAnotherNewcomerAndEverybodyFitsTheWindow() {
        for (Newcomer who : Newcomer.values()) {
            assertTrue(who.wishes().size() <= 4, who + " asks for too much for the letter window");
            assertEquals(Wish.Kind.FREE_BED, who.wishes().getLast().kind());
            for (Wish wish : who.wishes()) {
                if (wish.kind() == Wish.Kind.WORKERS) {
                    assertNull(Newcomer.forJob(wish.what()), who + " needs " + wish.what() + ", who waits too");
                }
                if (wish.ifOff() != null && wish.ifOff().kind() == Wish.Kind.WORKERS) {
                    assertNull(Newcomer.forJob(wish.ifOff().what()));
                }
            }
        }
    }

    @Test
    void oneLetterAMorningUpToThreeThenNoMore() {
        VillageLetters village = new VillageLetters();
        assertNotNull(village.morning(1, EMPTY, List.of()));
        assertNull(village.morning(1, EMPTY, List.of()), "only one a day");
        assertNotNull(village.morning(2, EMPTY, List.of()));
        assertNotNull(village.morning(3, EMPTY, List.of()));
        assertNull(village.morning(4, EMPTY, List.of()));
        assertEquals(3, village.letters().size());
    }

    @Test
    void theOneTheVillageIsReadyForWritesFirst() {
        VillageLetters village = new VillageLetters();
        assertEquals(Newcomer.BLACKSMITH, village.morning(1,
                facts(Set.of("FORGE"), Map.of("MINER", 1), 4, false, false, true), List.of()));
    }

    @Test
    void fromLetterToOpenJob() {
        VillageLetters village = new VillageLetters();
        VillageFacts noForge = facts(Set.of(), Map.of("MINER", 1), 4, false, false, true);
        VillageFacts forge = facts(Set.of("FORGE"), Map.of("MINER", 1), 4, false, false, true);
        village.letters.add(Newcomer.BLACKSMITH);
        assertTrue(village.invite(Newcomer.BLACKSMITH, noForge, false));
        assertFalse(village.setOut(Newcomer.BLACKSMITH, 5));
        assertEquals(1, village.look(Newcomer.BLACKSMITH, forge, false), "only the forge is new");
        assertTrue(village.setOut(Newcomer.BLACKSMITH, 5));
        assertFalse(village.setOut(Newcomer.BLACKSMITH, 5), "told once");
        assertNull(village.dueOn(5));
        assertEquals(Newcomer.BLACKSMITH, village.dueOn(6));
        village.met(Newcomer.BLACKSMITH, 6);
        assertTrue(village.isOpen(Newcomer.BLACKSMITH) && village.hasMet(Newcomer.BLACKSMITH));
        assertTrue(village.letters().isEmpty() && village.invitations().isEmpty());
        assertNull(village.morning(6, EMPTY, List.of()), "its place is free from tomorrow");
        assertNotNull(village.morning(7, EMPTY, List.of()));
    }

    @Test
    void aMetWishStaysMetButTheBedDoesNot() {
        VillageLetters village = new VillageLetters();
        VillageFacts all = facts(Set.of("FORGE"), Map.of("MINER", 1), 4, false, false, true);
        village.invite(Newcomer.BLACKSMITH, all, false);
        village.setOut(Newcomer.BLACKSMITH, 1);
        village.look(Newcomer.BLACKSMITH, facts(Set.of("FORGE"), Map.of(), 3, false, false, true), false);
        assertTrue(village.ready(Newcomer.BLACKSMITH), "the miner died, Osric still comes");
        village.look(Newcomer.BLACKSMITH, facts(Set.of("FORGE"), Map.of(), 3, false, false, false), false);
        assertNull(village.dueOn(9), "no bed any more: waits");
        village.look(Newcomer.BLACKSMITH, all, false);
        assertTrue(village.setOut(Newcomer.BLACKSMITH, 9), "a bed again: sets out again");
    }

    @Test
    void raidsAndBirthsOffAskForSomethingElse() {
        VillageFacts off = facts(Set.of("BARRACKS", "SCHOOL"), Map.of("GUARD", 3), 8, true, true, true);
        VillageLetters village = new VillageLetters();
        village.invite(Newcomer.CAPTAIN, off, false);
        village.invite(Newcomer.TEACHER, off, false);
        assertTrue(village.ready(Newcomer.CAPTAIN) && village.ready(Newcomer.TEACHER));
        VillageFacts on = facts(Set.of("BARRACKS", "SCHOOL"), Map.of("GUARD", 3), 8, false, false, true);
        VillageLetters other = new VillageLetters();
        other.invite(Newcomer.CAPTAIN, on, false);
        assertFalse(other.ready(Newcomer.CAPTAIN));
    }

    @Test
    void payingOpensTheJobAndTheyCanStillCome() {
        VillageLetters village = new VillageLetters();
        village.invite(Newcomer.MAGE, EMPTY, false);
        assertTrue(village.open(Newcomer.MAGE, VillageLetters.Why.PAID));
        assertTrue(village.isOpen(Newcomer.MAGE));
        assertFalse(village.hasMet(Newcomer.MAGE));
        assertNotNull(village.invitation(Newcomer.MAGE));
        assertFalse(village.open(Newcomer.MAGE, VillageLetters.Why.PAID), "never pays twice");
        village.met(Newcomer.MAGE, 3);
        assertEquals(VillageLetters.Why.MET, village.whyOpen(Newcomer.MAGE));
        assertFalse(village.open(Newcomer.MAGE, VillageLetters.Why.PAID));
        assertTrue(village.hasMet(Newcomer.MAGE), "paying never takes a meeting back");
    }

    @Test
    void threeInvitationsAndCancellingIsFree() {
        VillageLetters village = new VillageLetters();
        assertTrue(village.invite(Newcomer.MAGE, EMPTY, false));
        assertTrue(village.invite(Newcomer.BARD, EMPTY, false));
        assertTrue(village.invite(Newcomer.DRUID, EMPTY, false));
        assertFalse(village.invite(Newcomer.CLERIC, EMPTY, false));
        assertTrue(village.cancel(Newcomer.BARD));
        assertTrue(village.invite(Newcomer.CLERIC, EMPTY, false));
    }

    @Test
    void killedOnTheWayWritesAgainDaysLater() {
        VillageLetters village = new VillageLetters();
        VillageFacts all = facts(Set.of("FORGE"), Map.of("MINER", 1), 4, false, false, true);
        village.letters.add(Newcomer.BLACKSMITH);
        village.invite(Newcomer.BLACKSMITH, all, false);
        village.lostOnTheWay(Newcomer.BLACKSMITH, 10);
        assertFalse(village.isOpen(Newcomer.BLACKSMITH));
        assertNotEquals(Newcomer.BLACKSMITH, village.morning(11, all, List.of()));
        village.letters.clear();
        assertEquals(Newcomer.BLACKSMITH, village.morning(10 + VillageLetters.DAYS_AFTER_DEATH, all, List.of()));
    }

    @Test
    void peopleTheOwnerKnowsNeedOnlyTheWorkplaceAndABed() {
        VillageLetters village = new VillageLetters();
        village.invite(Newcomer.MAGE, facts(Set.of("MAGE_TOWER"), Map.of(), 2, false, false, true), true);
        assertTrue(village.ready(Newcomer.MAGE));
    }

    @Test
    void aVisitTakesOneMorningAndALostVisitorSetsOutAgain() {
        VillageLetters village = new VillageLetters();
        VillageFacts all = facts(Set.of("FORGE"), Map.of("MINER", 1), 4, false, false, true);
        village.invite(Newcomer.BLACKSMITH, all, false);
        village.setOut(Newcomer.BLACKSMITH, 1);
        assertTrue(village.takesMorning(2));
        assertFalse(village.takesMorning(4), "a held up newcomer does not keep the nomads out for ever");
        java.util.UUID osric = new java.util.UUID(1, 2);
        village.arrived(Newcomer.BLACKSMITH, osric, 2);
        assertNull(village.dueOn(3), "he is already here");
        assertFalse(village.cancel(Newcomer.BLACKSMITH));
        assertNull(village.visitEnded(new java.util.UUID(9, 9), 2, false));
        assertEquals(Newcomer.BLACKSMITH, village.visitEnded(osric, 2, false));
        assertEquals(Newcomer.BLACKSMITH, village.dueOn(3), "lost while nobody was near: comes again");
        village.arrived(Newcomer.BLACKSMITH, osric, 3);
        village.met(Newcomer.BLACKSMITH, 3);
        village.visitEnded(osric, 6, true);
        assertTrue(village.isOpen(Newcomer.BLACKSMITH), "dying later takes nothing back");
    }

    /** Any order of doing things, on many made-up villages: always at most three of each, and everyone can be met. */
    @Test
    void everyVillageCanMeetEverybody() {
        for (int seed = 0; seed < 500; seed++) {
            Random random = new Random(seed);
            VillageLetters village = new VillageLetters();
            long day = 0;
            while (village.metCount() < Newcomer.values().length) {
                day++;
                assertTrue(day < 200, "stuck, seed " + seed);
                VillageFacts now = random.nextInt(4) == 0 ? EMPTY : everything();
                village.morning(day, now, List.of());
                Newcomer any = Newcomer.values()[random.nextInt(Newcomer.values().length)];
                if (random.nextInt(5) == 0) village.cancel(any); else village.invite(any, now, false);
                for (Newcomer who : village.invitations().keySet()) {
                    village.look(who, now, false);
                    village.setOut(who, day);
                }
                assertTrue(village.letters().size() <= 3 && village.invitations().size() <= 3);
                Newcomer due = village.dueOn(day);
                if (due != null && random.nextInt(10) == 0) village.lostOnTheWay(due, day);
                else if (due != null) village.met(due, day);
                for (Newcomer who : village.letters()) assertFalse(village.hasMet(who));
            }
        }
    }

    @Test
    void aLetterTakenDownFreesItsPlaceTheNextMorning() {
        VillageLetters village = new VillageLetters();
        assertTrue(village.neverWritten() && village.letterDue(5));
        Newcomer writer = village.morning(5, EMPTY, List.of());
        assertFalse(village.neverWritten());
        village.letterTakenDown(writer, 8);
        assertFalse(village.letterDue(8));
        assertTrue(village.letterDue(9));
    }

    @Test
    void threeDifferentTokensCanBePinned() {
        VillageLetters village = new VillageLetters();
        assertTrue(village.pin("COOK") && village.pin("GUARD"));
        assertFalse(village.pin("COOK"), "one per job");
        assertTrue(village.pin("MINER"));
        assertFalse(village.pin("FARMER"), "only three");
        village.signed.add(java.util.UUID.randomUUID());
        assertTrue(village.unpin("COOK") && village.unpin("GUARD"));
        assertEquals(1, village.signed.size());
        assertTrue(village.unpin("MINER"));
        assertTrue(village.signed.isEmpty(), "nothing hangs there: nobody's name does either");
        assertFalse(village.unpin("MINER"));
    }

    @Test
    void aVillageGrowsOnceAndNeverShrinks() {
        VillageLetters village = new VillageLetters();
        village.sizeKnown = true;
        assertNull(village.grow(30), "nobody met yet");
        for (int i = 0; i < 4; i++) village.met(Newcomer.values()[i], 1);
        assertNull(village.grow(9));
        assertEquals(VillageSize.TOWN, village.grow(10));
        assertNull(village.grow(10), "only once");
        assertNull(village.grow(3));
        assertEquals(VillageSize.TOWN, village.size());
        for (int i = 4; i < 9; i++) village.met(Newcomer.values()[i], 1);
        assertEquals(VillageSize.CITY, village.grow(20));
    }

    @Test
    void anOldWorldsTownIsNoNews() {
        VillageLetters village = new VillageLetters();
        for (int i = 0; i < 4; i++) village.met(Newcomer.values()[i], 1);
        assertNull(village.grow(12), "not everybody was looked at yet");
        assertEquals(VillageSize.TOWN, village.size());
    }

    @Test
    void theHintIsAboutSomebodyNotMet() {
        VillageLetters village = new VillageLetters();
        for (Newcomer who : Newcomer.values()) {
            Newcomer hint = village.nextToMeet(everything(), List.of());
            assertNotNull(hint);
            assertFalse(village.hasMet(hint));
            village.met(hint, 1);
        }
        assertNull(village.nextToMeet(everything(), List.of()));
    }
}
