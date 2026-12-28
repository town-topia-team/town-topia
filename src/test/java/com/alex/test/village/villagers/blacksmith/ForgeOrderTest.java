package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.villagers.blacksmith.ForgeOrder.Piece;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing.*;
import static com.alex.test.village.villagers.blacksmith.ForgeTown.*;
import static org.junit.jupiter.api.Assertions.*;

/** What the smith makes first, in small made-up villages. */
class ForgeOrderTest {

    private ForgeTown town;

    @BeforeEach
    void freshTown() {
        town = new ForgeTown();
    }

    private static Piece p(Thing thing, int tier) {
        return new Piece(thing, tier);
    }

    private ForgeOrder.Choice next() {
        return ForgeOrder.next(town, false, false);
    }

    @Test
    void aMissingToolIsMadeAtOnceOfStone() {
        town.with(PICKAXE, IRON).with(AXE, -1).guards(1, IRON, IRON, -1);
        town.iron = 7;
        // The iron waits for the chestplate, so the axe is stone.
        assertEquals(p(AXE, STONE), ForgeOrder.atOnce(town, false));
    }

    @Test
    void aWornOutToolGetsItsReplacementBeforeItBreaks() {
        town.with(PICKAXE, IRON);
        town.worn[PICKAXE.ordinal()] = 1;
        assertEquals(p(PICKAXE, STONE), ForgeOrder.atOnce(town, false));
        town.iron = 3;
        assertEquals(p(PICKAXE, IRON), ForgeOrder.atOnce(town, false), "it is the pickaxe's turn");
        town.diamonds = 3;
        assertEquals(p(PICKAXE, DIAMOND), ForgeOrder.atOnce(town, false));
    }

    @Test
    void woodenToolsBecomeStoneWhileTheIronIsSaved() {
        town.with(HOE, WOOD).guards(1, IRON, IRON, -1);
        town.iron = 3;
        assertEquals(p(HOE, STONE), ForgeOrder.atOnce(town, false));
    }

    @Test
    void withStoneSwitchedOffTheCheapestHeMayMake() {
        town.with(AXE, -1).guards(1, IRON, IRON, -1);
        town.stoneOff = true;
        town.iron = 3;
        town.diamonds = 3;
        assertEquals(p(AXE, IRON), ForgeOrder.atOnce(town, false));
        town.iron = 0;
        assertEquals(p(AXE, DIAMOND), ForgeOrder.atOnce(town, false));
        town.diamonds = 0;
        assertNull(ForgeOrder.atOnce(town, false));
    }

    @Test
    void ironGoesToPickaxesThenChestplatesThenSwordsThenTheRest() {
        town.with(PICKAXE, STONE).with(AXE, STONE).with(HOE, STONE).guards(2, STONE, IRON, WOOD);
        town.iron = 200;
        assertEquals(List.of(p(PICKAXE, IRON), p(CHESTPLATE, IRON), p(CHESTPLATE, IRON), p(SWORD, IRON), p(SWORD, IRON),
                p(LEGGINGS, IRON), p(LEGGINGS, IRON), p(BOOTS, IRON), p(BOOTS, IRON), p(HELMET, IRON), p(HELMET, IRON),
                p(AXE, IRON), p(HOE, IRON)), town.all(false));
    }

    @Test
    void workersFirstMeansAxesAndHoesBeforeTheGuards() {
        town.with(PICKAXE, STONE).with(AXE, STONE).with(HOE, STONE).guards(1, STONE, IRON, WOOD);
        town.iron = 200;
        assertEquals(List.of(p(PICKAXE, IRON), p(AXE, IRON), p(HOE, IRON), p(SWORD, IRON), p(CHESTPLATE, IRON),
                p(LEGGINGS, IRON), p(BOOTS, IRON), p(HELMET, IRON)), town.all(true));
    }

    @Test
    void aLumberjackWaitingForAnIronAxeComesRightAfterThePickaxes() {
        town.with(PICKAXE, IRON).with(AXE, STONE, STONE).guards(1, STONE, IRON, WOOD);
        town.axesWaited = 1;
        town.iron = 100;
        List<Piece> made = town.all(false);
        assertEquals(List.of(p(AXE, IRON), p(CHESTPLATE, IRON)), made.subList(0, 2));
    }

    @Test
    void diamondsGoToPickaxesSwordsAndArmourBeforeAxesAndHoes() {
        town.with(PICKAXE, IRON).with(AXE, IRON).with(HOE, IRON).guards(1, IRON, IRON, IRON);
        town.diamonds = 200;
        assertEquals(List.of(p(PICKAXE, DIAMOND), p(SWORD, DIAMOND), p(CHESTPLATE, DIAMOND), p(LEGGINGS, DIAMOND),
                p(BOOTS, DIAMOND), p(HELMET, DIAMOND), p(AXE, DIAMOND), p(HOE, DIAMOND)), town.all(false));
    }

    @Test
    void heSavesForTheNextPieceInsteadOfMakingASmallerOne() {
        town.with(PICKAXE, IRON).guards(1, STONE, IRON, WOOD);
        town.iron = 7;
        ForgeOrder.Choice choice = next();
        assertNull(choice.piece());
        assertEquals(p(CHESTPLATE, IRON), choice.saving());
        town.iron = 8;
        assertEquals(p(CHESTPLATE, IRON), next().piece());
        assertNull(next().saving());
    }

    @Test
    void savingDiamondsNeverStopsTheIronWork() {
        town.with(PICKAXE, IRON).guards(1, IRON, IRON, WOOD);
        town.diamonds = 2;
        town.iron = 8;
        assertEquals(p(CHESTPLATE, IRON), next().piece());
    }

    @Test
    void aBareSlotGetsLeatherAtOnce() {
        town.with(PICKAXE, IRON).guards(1, IRON, IRON, -1);
        town.leather = 8;
        assertEquals(p(CHESTPLATE, WOOD), next().piece());
    }

    @Test
    void withoutLeatherABareSlotGetsIronAsSoonAsItPays() {
        town.with(PICKAXE, STONE).guards(1, IRON, IRON, -1);
        town.iron = 5;
        // Too little for the chestplate and the leggings: the boots, before the pickaxe and any saving.
        assertEquals(p(BOOTS, IRON), next().piece());
        town.iron = 8;
        assertEquals(p(CHESTPLATE, IRON), next().piece());
        town.leather = 8;
        assertEquals(p(CHESTPLATE, WOOD), next().piece(), "leather costs no iron");
    }

    @Test
    void aSlotSomethingLiesReadyForIsNotBare() {
        town.with(PICKAXE, IRON).guards(1, IRON, IRON, WOOD);
        town.hands.get(BOOTS.ordinal()).set(0, -1);
        town.shelf.get(BOOTS.ordinal()).add(WOOD);
        town.iron = 5;
        assertNull(next().piece());
        assertEquals(p(CHESTPLATE, IRON), next().saving());
    }

    @Test
    void workersFirstPutsThePickaxeBeforeABareSlot() {
        town.with(PICKAXE, STONE).guards(1, IRON, IRON, -1);
        town.iron = 5;
        assertEquals(p(PICKAXE, IRON), ForgeOrder.next(town, true, false).piece());
    }

    @Test
    void shieldsComeBeforeSaving() {
        town.with(PICKAXE, IRON).guards(1, IRON, -1, WOOD);
        town.iron = 3;
        assertEquals(p(SHIELD, IRON), next().piece());
    }

    @Test
    void afterGivingUpHeMakesTheBestPieceHeCanPay() {
        town.with(PICKAXE, IRON).guards(1, IRON, IRON, WOOD);
        town.iron = 5;
        ForgeOrder.Choice choice = ForgeOrder.next(town, false, true);
        assertEquals(p(BOOTS, IRON), choice.piece());
        assertTrue(choice.gaveUp());
        town.iron = 8;
        choice = ForgeOrder.next(town, false, true);
        assertEquals(p(CHESTPLATE, IRON), choice.piece());
        assertFalse(choice.gaveUp(), "this one he was waiting for");
    }

    @Test
    void whatHeMayNotMakeNeverHoldsTheRestUp() {
        town.with(PICKAXE, IRON).guards(1, STONE, IRON, WOOD);
        town.off.add(CHESTPLATE);
        town.iron = 2;
        assertEquals(p(SWORD, IRON), next().piece());
        town.top = STONE;
        assertNull(next().piece());
        assertNull(next().saving());
    }

    @Test
    void nobodyWouldTakeItSoItIsNotMade() {
        // The guard's enchanted iron sword beats a plain diamond one: the town says nobody would take it.
        town = new ForgeTown() {
            @Override public int wouldTake(Thing thing, int tier) { return thing == SWORD ? 0 : super.wouldTake(thing, tier); }
        };
        town.guards(1, IRON, IRON, IRON);
        town.diamonds = 9;
        assertEquals(p(CHESTPLATE, DIAMOND), next().piece());
    }

    @Test
    void sparesAreStoneUntilTheIronHasNothingBetterToDo() {
        town.with(AXE, IRON).guards(1, IRON, IRON, WOOD);
        town.iron = 6;
        assertEquals(p(AXE, STONE), ForgeOrder.spare(town, AXE, false));
        for (Thing t : new Thing[]{CHESTPLATE, LEGGINGS, BOOTS, HELMET}) town.shelf.get(t.ordinal()).add(IRON);
        assertEquals(p(AXE, IRON), ForgeOrder.spare(town, AXE, false));
        town.shelf.get(AXE.ordinal()).add(STONE);
        assertNull(ForgeOrder.spare(town, AXE, false));
    }

    @Test
    void waitsForIronOnlyNotForWood() {
        town.with(PICKAXE, STONE).guards(1, STONE, IRON, WOOD);
        town.wood = 0;
        town.iron = 8;
        assertEquals(p(CHESTPLATE, IRON), next().piece(), "a pickaxe takes a handle, a chestplate does not");
        town.iron = 7;
        assertNull(next().piece());
        assertEquals(p(CHESTPLATE, IRON), next().saving(), "the pickaxe has its iron, so the chestplate is next");
        town.iron = 2;
        assertEquals(p(PICKAXE, IRON), next().saving());
    }

    @Test
    void withoutWoodForAHandleTheDiamondsStillBecomeArmour() {
        ForgeTown town = new ForgeTown().with(PICKAXE, IRON).guards(1, IRON, IRON, IRON);
        town.diamonds = 30;
        town.wood = 0;
        assertEquals(new Piece(CHESTPLATE, DIAMOND), ForgeOrder.next(town, false, false).piece());
        town.diamonds = 7;
        assertNull(ForgeOrder.next(town, false, false).piece(), "eight are saved for, not spent on leggings");
    }

    @Test
    void aSwordTheButcherMayNotUseDoesNotCountAsHis() {
        // One guard, one butcher: the guard's diamond sword and another in storage leave the butcher without.
        assertEquals(1, ForgeOrder.useful(2, 2, 2, 1));
        assertEquals(2, ForgeOrder.useful(2, 1, 2, 1), "one each");
        assertEquals(3, ForgeOrder.useful(4, 2, 2, 1), "two of iron besides");
        assertEquals(5, ForgeOrder.useful(5, 5, 3, 0), "everybody may use them all");
        assertEquals(0, ForgeOrder.useful(3, 3, 1, 1), "only a butcher");
    }
}
