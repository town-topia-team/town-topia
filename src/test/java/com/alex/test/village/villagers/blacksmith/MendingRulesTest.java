package com.alex.test.village.villagers.blacksmith;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the smith mends, for how much, and when a worker sets off for it. */
class MendingRulesTest {

    private static final int IRON_PICKAXE = 250;

    @Test
    void aQuarterOfItsLifePerIngot() {
        assertEquals(3, MendingRules.pieces(188, IRON_PICKAXE));
        assertEquals(188 - 63, MendingRules.damageAfter(188, IRON_PICKAXE, 1));
        assertEquals(0, MendingRules.damageAfter(188, IRON_PICKAXE, 3));
    }

    @Test
    void noIngotIsWastedOnLessThanAQuarter() {
        assertEquals(1, MendingRules.pieces(110, IRON_PICKAXE));
        assertEquals(4, MendingRules.pieces(249, IRON_PICKAXE), "one use left: a whole life");
        assertEquals(0, MendingRules.pieces(30, IRON_PICKAXE));
        assertEquals(0, MendingRules.pieces(0, IRON_PICKAXE));
    }

    @Test
    void enchantedGearIsAlwaysWorthMending() {
        assertTrue(MendingRules.worth(true, false, 2));
        assertTrue(MendingRules.worth(true, true, 3));
    }

    /** Four diamonds mend a whole life: a new pickaxe costs three, a new chestplate eight. */
    @Test
    void plainDiamondGearOnlyWhereMendingIsCheaperThanANewOne() {
        assertFalse(MendingRules.worth(false, true, 3));
        assertFalse(MendingRules.worth(false, true, 4));
        assertTrue(MendingRules.worth(false, true, 5));
        assertTrue(MendingRules.worth(false, true, 8));
    }

    @Test
    void plainIronGearIsMadeNewAsBefore() {
        assertFalse(MendingRules.worth(false, false, 8));
    }

    @Test
    void heSetsOffOnceAllOfItIsThere() {
        assertEquals(3, MendingRules.brings(3, 5, 0.2f));
        assertEquals(0, MendingRules.brings(3, 2, 0.2f));
        assertEquals(0, MendingRules.brings(0, 5, 0.2f));
    }

    @Test
    void aboutToBreakHeTakesWhatThereIs() {
        assertEquals(1, MendingRules.brings(3, 1, 0.08f));
        assertEquals(0, MendingRules.brings(3, 0, 0.08f));
    }

    /** Whatever he brings, afterwards it is no longer worn, so he never comes straight back. */
    @Test
    void oneVisitIsEnough() {
        for (int max : new int[] {59, 131, 165, 240, 250, 363, 528, 1561, 2031}) {
            for (int damage = (int) Math.ceil(max * 0.75); damage < max; damage++) {
                int after = MendingRules.damageAfter(damage, max, 1);
                assertTrue(max - after > max * 0.25f, max + " with " + damage + " worn off");
            }
        }
    }

    @Test
    void aNewOneIsMadeInTimeWhenNobodyMendsIt() {
        assertTrue(MendingRules.waits(0.2f, false));
        assertFalse(MendingRules.waits(0.09f, false), "about to break");
        assertFalse(MendingRules.waits(0.2f, true), "he never got there");
    }

    @Test
    void threeTripsForNothingAndItIsLeftForADay() {
        MendingRules.Trips trips = MendingRules.Trips.NONE.failed(1000);
        assertFalse(trips.givenUp(1001));
        trips = trips.failed(3000).failed(5000);
        assertTrue(trips.givenUp(5001));
        assertTrue(trips.givenUp(5000 + 23999));
        assertFalse(trips.givenUp(5000 + 24000));
    }

    @Test
    void afterThatDayHeTriesAnewFromTheStart() {
        MendingRules.Trips trips = MendingRules.Trips.NONE.failed(0).failed(10).failed(20);
        assertFalse(trips.failed(30000).givenUp(30001));
    }

    /** Iron is not kept for ever for somebody who never goes to work. */
    @Test
    void twoDaysOfWaitingAndTheIronIsFreeAgain() {
        assertFalse(MendingRules.tooLong(1000, 1000 + 47999));
        assertTrue(MendingRules.tooLong(1000, 1000 + 48000));
    }

    /** The clock set back by a command must not leave it for weeks. */
    @Test
    void aClockSetBackForgetsIt() {
        MendingRules.Trips trips = MendingRules.Trips.NONE.failed(900000).failed(900010).failed(900020);
        assertFalse(trips.givenUp(1000));
    }

    // ---- the smith gets the ingots ready before he makes what is only better

    @Test
    void ingotsInStorageAreReadyAlready() {
        assertEquals(MendingRules.Ready.YES, MendingRules.ready(6, 6, 0, 0));
        assertEquals(MendingRules.Ready.YES, MendingRules.ready(0, 0, 9, 9), "nobody comes for any");
    }

    @Test
    void oreIsSmeltedForThemFirst() {
        assertEquals(MendingRules.Ready.SMELT, MendingRules.ready(6, 0, 0, 6));
        assertEquals(MendingRules.Ready.SMELT, MendingRules.ready(6, 2, 1, 3));
    }

    @Test
    void whatHeCarriesGoesToStorageOnceItIsEnough() {
        assertEquals(MendingRules.Ready.BANK, MendingRules.ready(6, 0, 8, 0));
        assertEquals(MendingRules.Ready.BANK, MendingRules.ready(6, 4, 2, 5));
    }

    @Test
    void withoutMoreOreHeBanksTheFewHeHas() {
        assertEquals(MendingRules.Ready.BANK, MendingRules.ready(6, 1, 3, 0));
        assertEquals(MendingRules.Ready.YES, MendingRules.ready(6, 4, 0, 0), "nothing he could do about it");
    }

    /** He smelted ten for them and forged leggings out of seven (seen in the game, 12-27). */
    @Test
    void whatStorageLacksIsKeptOutOfHisOwnPack() {
        assertEquals(6, MendingRules.fromHisPack(6, 0, 0));
        assertEquals(2, MendingRules.fromHisPack(6, 4, 0));
        assertEquals(0, MendingRules.fromHisPack(6, 30, 0));
        assertEquals(6, MendingRules.fromHisPack(6, 16, 16), "what he leaves the player mends nothing");
    }

    /** 19 raw iron, 16 for the player: he smelts 16 of them, and still only three are his to forge. */
    @Test
    void whatHeCarriesIsNotHisWhileThePlayersShareIsMissingFromStorage() {
        assertEquals(13, MendingRules.fromHisPack(0, 3, 16));
        assertEquals(0, MendingRules.fromHisPack(0, 16, 16));
        assertEquals(22, MendingRules.fromHisPack(6, 0, 16));
    }

    /** The Unbreaking I of the smith's own good work is no reason to pay more than for a new one. */
    @Test
    void onlyWhatSomebodyPutOnItMakesAPieceSpecial() {
        assertFalse(MendingRules.special(0, 0));
        assertFalse(MendingRules.special(1, 1), "tempered");
        assertTrue(MendingRules.special(1, 2), "Unbreaking II is from a book");
        assertTrue(MendingRules.special(1, 0), "Efficiency");
        assertTrue(MendingRules.special(2, 1));
    }

    /** An iron sword costs two ingots, a netherite one a single ingot: no more goes into mending it at once. */
    @Test
    void neverMoreAtOnceThanANewOneCosts() {
        assertEquals(2, MendingRules.pieces(240, 250, 2));
        assertEquals(1, MendingRules.pieces(1900, 2031, 1));
        assertEquals(MendingRules.pieces(240, 250), MendingRules.pieces(240, 250, 8));
    }

    @Test
    void theWaitRunsOnlyWhileTheVillageIsThere() {
        MendingRules.Wait wait = MendingRules.Wait.from(1000).at(13000);
        assertEquals(1000, wait.since(), "a night in between");
        assertEquals(90000, wait.at(90000).since(), "the player was away for days");
        assertEquals(500, wait.at(500).since(), "the clock was set back");
    }

    @Test
    void aLongWalkToTheSmithIsNotWaiting() {
        MendingRules.Chase chase = MendingRules.Chase.START;
        for (double distance = 300; distance > 3; distance -= .13) {
            chase = chase.at(distance);
            assertFalse(chase.lost(1200), "given up at " + distance + " blocks while still on the way");
        }
    }

    @Test
    void whoComesNoNearerGivesUp() {
        MendingRules.Chase chase = MendingRules.Chase.START;
        for (int tick = 0; tick < 1200; tick++) chase = chase.at(20 + tick % 7);
        assertFalse(chase.lost(1200));
        for (int tick = 0; tick < 10; tick++) chase = chase.at(20 + tick % 7);
        assertTrue(chase.lost(1200));
    }

    @Test
    void onlyWhatIsAboutToBreakWaitsSecondInLine() {
        assertTrue(MendingRules.urgent(.04f));
        assertTrue(MendingRules.urgent(.1f));
        assertFalse(MendingRules.urgent(.2f));
    }

    @Test
    void ofEveryMaterialTheWorstPieceTheWorstFirst() {
        record Worn(String piece, String material, float left) {}
        Worn sword = new Worn("sword", "iron", .2f), helmet = new Worn("helmet", "iron", .1f), chest = new Worn("chestplate", "diamond", .05f);
        // No diamonds: the chestplate waits, and the helmet still gets its iron.
        assertEquals(List.of(chest, helmet), MendingRules.worstFirst(List.of(sword, chest, helmet), Worn::material, Worn::left));
        assertEquals(List.of(sword), MendingRules.worstFirst(List.of(sword), Worn::material, Worn::left));
        assertEquals(List.of(), MendingRules.worstFirst(List.<Worn>of(), Worn::material, Worn::left));
    }
}
