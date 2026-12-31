package com.alex.test.village.letters;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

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
    void threeDifferentPostersHang() {
        VillageLetters village = new VillageLetters();
        assertTrue(village.pin("COOK") && village.hangPoster("GUARD"));
        assertFalse(village.pin("COOK") || village.hangPoster("COOK") || village.pin("GUARD") || village.hangPoster("GUARD"), "one per job");
        assertTrue(village.hangPoster("MINER"));
        assertFalse(village.hangPoster("FARMER") || village.pin("FARMER"), "only three");
        assertEquals(List.of("COOK", "GUARD", "MINER"), village.wanted());
        assertTrue(village.isPaid("COOK") && !village.isPaid("GUARD"));
        village.signed.add(java.util.UUID.randomUUID());
        assertTrue(village.takePosterDown("COOK") && village.takePosterDown("GUARD"));
        assertEquals(1, village.signed.size());
        assertTrue(village.takePosterDown("MINER"));
        assertTrue(village.signed.isEmpty(), "nothing hangs there: nobody's name does either");
        assertFalse(village.takePosterDown("MINER"));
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

    @Test
    void aJobIsNewToAPlayerOnce() {
        VillageLetters letters = new VillageLetters();
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        letters.open(Newcomer.BARD, VillageLetters.Why.HAD);
        assertEquals(Set.of(), letters.freshFor(one));
        letters.open(Newcomer.DRUID, VillageLetters.Why.HAD);
        assertEquals(Set.of(), letters.freshFor(one), "an old village whose people were not all there yet");
        letters.open(Newcomer.MAGE, VillageLetters.Why.HAD);
        letters.everybodyKnown();
        assertEquals(Set.of(), letters.freshFor(one), "the last of them turned up between two looks");
        letters = new VillageLetters();
        letters.open(Newcomer.BARD, VillageLetters.Why.HAD);
        letters.everybodyKnown();
        assertFalse(letters.hasLooked(one));
        assertEquals(Set.of(), letters.freshFor(one), "the first look tells nothing");
        assertTrue(letters.hasLooked(one));
        letters.open(Newcomer.MAGE, VillageLetters.Why.PAID);
        assertEquals(Set.of(Newcomer.MAGE), letters.freshFor(one));
        assertEquals(Set.of(Newcomer.MAGE), letters.freshFor(one), "until the window has shown it");
        assertFalse(letters.sawOpen(one, Newcomer.CLERIC), "not open");
        assertFalse(letters.sawOpen(two, Newcomer.MAGE), "never looked");
        assertTrue(letters.sawOpen(one, Newcomer.MAGE));
        assertEquals(Set.of(), letters.freshFor(one));
        assertEquals(Set.of(), letters.freshFor(two));
    }

    @Test
    void aBannerPerPathOnce() {
        VillageLetters letters = new VillageLetters();
        letters.open(Newcomer.RANCHER, VillageLetters.Why.MET);
        letters.open(Newcomer.BUTCHER, VillageLetters.Why.PAID);
        assertFalse(letters.takeBanner(BoardPath.LAND));
        assertFalse(letters.hasBanner(BoardPath.LAND));
        letters.open(Newcomer.DRUID, VillageLetters.Why.HAD);
        assertTrue(letters.takeBanner(BoardPath.LAND));
        assertTrue(letters.hasBanner(BoardPath.LAND));
        assertFalse(letters.takeBanner(BoardPath.LAND), "one for the village");
        assertFalse(letters.takeBanner(BoardPath.CRAFT));
    }

    // --- buildings that come with people ----------------------------------------------------------------------------

    @Test
    void elevenBuildingsComeWithSomebody() {
        Set<String> brought = new HashSet<>();
        for (Newcomer who : Newcomer.values()) {
            if (who.brings() == null) continue;
            assertTrue(brought.add(who.brings()), who.brings() + " comes with two people");
            assertSame(who, Newcomer.bringing(who.brings()));
            // The first thing they ask for, so the wish and the shop name the same building.
            assertEquals(who.brings(), who.wishes().getFirst().what());
        }
        assertEquals(11, brought.size());
        assertNull(Newcomer.BARD.brings(), "the Tavern is on sale from the start");
        assertNull(Newcomer.DRUID.brings());
        for (String always : List.of("TAVERN", "KITCHEN", "MINE", "STORAGE", "TWO_BED_HOUSE", "GUARD_POST")) assertNull(Newcomer.bringing(always));
        assertEquals("Osric", Newcomer.BLACKSMITH.callName());
        assertEquals("Edda", Newcomer.TEACHER.callName());
        assertEquals("Aldous", Newcomer.CLERIC.callName());
        assertEquals("Rook", Newcomer.CAPTAIN.callName());
    }

    @Test
    void aNewVillageSellsNoneOfThemUntilSomebodyWrites() {
        VillageLetters letters = new VillageLetters();
        for (Newcomer who : Newcomer.values()) assertEquals(who.brings() == null, letters.sells(who), who.name());
        Newcomer writer = letters.morning(1, EMPTY, Set.of());
        assertTrue(letters.sells(writer));
        assertTrue(letters.hang(Newcomer.MAGE));
        assertTrue(letters.sells(Newcomer.MAGE));
        assertFalse(letters.sells(Newcomer.SCULPTOR));
    }

    @Test
    void anInvitationTakenBackKeepsTheBuildingOnSale() {
        VillageLetters letters = new VillageLetters();
        assertTrue(letters.invite(Newcomer.ENCHANTER, EMPTY, false));
        assertTrue(letters.cancel(Newcomer.ENCHANTER));
        assertTrue(letters.sells(Newcomer.ENCHANTER));
        letters.invite(Newcomer.CAPTAIN, EMPTY, false);
        letters.lostOnTheWay(Newcomer.CAPTAIN, 3);
        assertTrue(letters.sells(Newcomer.CAPTAIN), "and so does somebody who died on the way");
    }

    @Test
    void payingForTheJobSellsTheBuildingToo() {
        VillageLetters letters = new VillageLetters();
        letters.open(Newcomer.BLACKSMITH, VillageLetters.Why.PAID);
        assertTrue(letters.sells(Newcomer.BLACKSMITH));
        for (Newcomer who : Newcomer.values()) letters.open(who, VillageLetters.Why.PAID);
        assertTrue(letters.sellsEverything());
    }

    @Test
    void aBuildingIsNewToAPlayerOnce() {
        UUID anna = new UUID(0, 1), ben = new UUID(0, 2);
        VillageLetters letters = new VillageLetters();
        assertFalse(letters.sawOnSale(anna, Set.of(Newcomer.BLACKSMITH)), "nothing there yet");
        letters.hang(Newcomer.BLACKSMITH);
        assertEquals(Set.of(Newcomer.BLACKSMITH), letters.newOnSale(anna));
        assertTrue(letters.sawOnSale(anna, Set.of(Newcomer.BLACKSMITH)));
        assertFalse(letters.sawOnSale(anna, Set.of(Newcomer.BLACKSMITH)));
        assertEquals(Set.of(), letters.newOnSale(anna));
        assertEquals(Set.of(Newcomer.BLACKSMITH), letters.newOnSale(ben), "Ben has not looked");
        letters.invite(Newcomer.CLERIC, EMPTY, false);
        assertEquals(Set.of(Newcomer.CLERIC), letters.newOnSale(anna));
        // Her shop page is older than the invitation: it only showed the Forge.
        assertFalse(letters.sawOnSale(anna, Set.of(Newcomer.BLACKSMITH)));
        assertEquals(Set.of(Newcomer.CLERIC), letters.newOnSale(anna));
        // Meeting Osric later does not make his Forge new again.
        letters.met(Newcomer.BLACKSMITH, 5);
        assertEquals(Set.of(Newcomer.CLERIC), letters.newOnSale(anna));
    }

    @Test
    void whatAnOldVillageHadIsOnSaleAndNoNews() {
        UUID anna = new UUID(0, 1);
        VillageLetters letters = new VillageLetters();
        // As a save from before reads: straight into the lists, nothing on sale yet.
        letters.letters.add(Newcomer.ARCHER);
        letters.invited.put(Newcomer.TEACHER, new VillageLetters.Invitation());
        letters.open.put(Newcomer.BLACKSMITH, VillageLetters.Why.MET);
        letters.open.put(Newcomer.MAGE, VillageLetters.Why.PAID);
        letters.open.put(Newcomer.DRUID, VillageLetters.Why.HAD);
        letters.bringFromBefore();
        // A Ranch stands there, and nobody ever worked in it.
        assertTrue(letters.bring(Newcomer.RANCHER, false));
        assertFalse(letters.bring(Newcomer.DRUID, false), "brings none");
        for (Newcomer who : Newcomer.values()) {
            boolean had = Set.of(Newcomer.ARCHER, Newcomer.TEACHER, Newcomer.BLACKSMITH, Newcomer.MAGE, Newcomer.RANCHER).contains(who);
            assertEquals(had || who.brings() == null, letters.sells(who), who.name());
        }
        assertEquals(Set.of(), letters.newOnSale(anna));
        // Somebody who already does the job turns up later (not loaded before): on sale, still no news.
        letters.open(Newcomer.CLERIC, VillageLetters.Why.HAD);
        assertTrue(letters.sells(Newcomer.CLERIC));
        assertEquals(Set.of(), letters.newOnSale(anna));
        letters.invite(Newcomer.SCULPTOR, EMPTY, false);
        assertEquals(Set.of(Newcomer.SCULPTOR), letters.newOnSale(anna));
    }

    /**
     * 4000 made-up villages whose players only follow the letters and build only what is on sale: everybody comes in the
     * end, whatever the village starts with and however slowly it is built.
     */
    @Test
    void nobodyIsEverStuckWithoutTheNextBuilding() {
        Random random = new Random(29);
        for (int village = 0; village < 4000; village++) {
            VillageLetters letters = new VillageLetters();
            Set<String> buildings = new HashSet<>();
            for (Newcomer who : Newcomer.values()) {
                if (who.brings() != null && random.nextInt(6) == 0) {
                    buildings.add(who.brings());
                    letters.bring(who, false);
                }
            }
            boolean raidsOff = random.nextInt(4) == 0, birthsOff = random.nextInt(4) == 0;
            int villagers = 2, pace = 1 + random.nextInt(3), raids = 0, day = 0;
            Set<Newcomer> known = random.nextInt(3) == 0 ? Set.of(Newcomer.values()[random.nextInt(13)]) : Set.of();
            while (letters.metCount() < 13) {
                assertTrue(++day < 200, "village " + village + " is stuck with " + letters.open.keySet());
                villagers += day % pace == 0 ? 1 : 0;
                if (!raidsOff && random.nextInt(8) == 0) raids++;
                VillageFacts facts = new VillageFacts(Set.copyOf(buildings), Map.of("MINER", 1, "COOK", 1, "GUARD", 3, "FARMER", 2),
                        villagers, villagers > 6 ? 1 : 0, 2, 12, raids, raidsOff, birthsOff, true);
                Newcomer writer = letters.morning(day, facts, known);
                if (writer != null) assertTrue(letters.sells(writer), writer + " asks for a building nobody can buy");
                for (Newcomer who : letters.letters()) letters.invite(who, facts, known.contains(who));
                // One building a day at most, and only one the Mayor sells.
                if (day % pace == 0) {
                    for (Newcomer who : letters.letters()) {
                        if (who.brings() != null && !buildings.contains(who.brings())) {
                            assertTrue(letters.sells(who));
                            buildings.add(who.brings());
                            break;
                        }
                    }
                    buildings.add("TAVERN");
                }
                for (Newcomer who : letters.invitations().keySet()) {
                    letters.look(who, facts, known.contains(who));
                    if (letters.ready(who)) letters.met(who, day);
                }
            }
            assertTrue(letters.sellsEverything());
        }
    }
}
