package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.villagers.blacksmith.ForgeOrder.Piece;
import com.alex.test.village.villagers.blacksmith.ForgeTips.Kind;
import com.alex.test.village.villagers.blacksmith.ForgeTips.Tip;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing.*;
import static com.alex.test.village.villagers.blacksmith.ForgeTown.*;
import static org.junit.jupiter.api.Assertions.*;

class ForgeTipsTest {

    /** A guard with sword and shield but no armour, and this much iron. */
    private static ForgeTown bareGuard(int iron) {
        ForgeTown town = new ForgeTown().guards(1, IRON, IRON, -1);
        town.iron = iron;
        town.top = IRON;
        return town;
    }

    private static List<Piece> pieces(ForgeTown town) {
        return ForgeTips.pieces(town, false, town::make);
    }

    private static Map<Kind, Integer> gains(Object... pairs) {
        Map<Kind, Integer> gains = new EnumMap<>(Kind.class);
        for (int i = 0; i < pairs.length; i += 2) gains.put((Kind) pairs[i], (Integer) pairs[i + 1]);
        return gains;
    }

    @Test void countsWhatTheMaterialsPayForNotWhatHeSavesFor() {
        // 12 iron: the chestplate, and boots from what is left.
        assertEquals(List.of(new Piece(CHESTPLATE, IRON), new Piece(BOOTS, IRON)), pieces(bareGuard(12)));
        // Short of a chestplate he would wait; what the iron could be is still a pair of boots.
        assertEquals(List.of(new Piece(BOOTS, IRON)), pieces(bareGuard(5)));
    }

    @Test void aMissingToolCountsToo() {
        ForgeTown town = new ForgeTown().with(PICKAXE, -1);
        town.top = IRON;
        assertEquals(List.of(new Piece(PICKAXE, STONE)), pieces(town));
    }

    @Test void aBigVillageIsNotCountedToTheEnd() {
        ForgeTown town = new ForgeTown().guards(40, IRON, IRON, -1);
        town.iron = 9999;
        assertEquals(ForgeTips.MOST_PIECES, pieces(town).size());
    }

    @Test void onlyPiecesThatWereNotThereBeforeAreAGain() {
        List<Piece> now = List.of(new Piece(HELMET, IRON), new Piece(PICKAXE, IRON));
        assertEquals(0, ForgeTips.gain(now, now));
        assertEquals(0, ForgeTips.gain(now, List.of(new Piece(PICKAXE, IRON))));
        assertEquals(2, ForgeTips.gain(now, List.of(new Piece(HELMET, IRON), new Piece(HELMET, IRON),
                new Piece(PICKAXE, IRON), new Piece(CHESTPLATE, IRON))));
        // As many pieces, but one of them of diamond now.
        assertEquals(1, ForgeTips.gain(now, List.of(new Piece(HELMET, IRON), new Piece(PICKAXE, DIAMOND))));
    }

    @Test void whatChangesNothingIsNoTip() {
        assertEquals(List.of(), ForgeTips.pick(0, gains(), false, 1));
        assertEquals(List.of(), ForgeTips.pick(3, gains(Kind.IRON, 0, Kind.DIAMONDS, 0), true, 1));
    }

    @Test void theBasicsComeBeforeTheBetterMaterial() {
        // Ore without fuel: more ore would lie there just the same.
        assertEquals(List.of(new Tip(Kind.WOOD, 2), new Tip(Kind.FUEL, 5), new Tip(Kind.IRON, 9), new Tip(Kind.DIAMONDS, 30)),
                ForgeTips.pick(0, gains(Kind.DIAMONDS, 30, Kind.IRON, 9, Kind.WOOD, 2, Kind.FUEL, 5), true, 1));
    }

    @Test void neverMoreThanFive() {
        Map<Kind, Integer> all = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) all.put(kind, 1);
        List<Tip> tips = ForgeTips.pick(ForgeTips.DAY_LOAD, all, false, 1);
        assertEquals(5, tips.size());
        assertEquals(Kind.WOOD, tips.get(0).kind());
    }

    @Test void helpIsOnlyWorthItWhenHeIsBehind() {
        assertEquals(List.of(), ForgeTips.pick(ForgeTips.DAY_LOAD / 2 - 1, gains(), false, 1));
        // Half a day behind: a furnace twice as fast; a whole day: somebody else as well.
        assertEquals(List.of(new Tip(Kind.BLAST_FURNACE, ForgeTips.DAY_LOAD / 2)),
                ForgeTips.pick(ForgeTips.DAY_LOAD / 2, gains(), false, 1));
        assertEquals(List.of(), ForgeTips.pick(ForgeTips.DAY_LOAD - 1, gains(), true, 1));
        assertEquals(List.of(new Tip(Kind.SMITH, ForgeTips.DAY_LOAD)), ForgeTips.pick(ForgeTips.DAY_LOAD, gains(), true, 1));
    }

    @Test void oneMoreSmithOnlyWhenAllOfThemAreBehind() {
        assertEquals(List.of(), ForgeTips.pick(ForgeTips.DAY_LOAD, gains(), true, 2));
        assertEquals(List.of(new Tip(Kind.SMITH, 2 * ForgeTips.DAY_LOAD)),
                ForgeTips.pick(2 * ForgeTips.DAY_LOAD, gains(), true, 2));
        // Three of them: the count stops before their day's work is full, so nobody can say they are behind.
        assertEquals(List.of(), ForgeTips.pick(ForgeTips.MOST_PIECES, gains(), true, 3));
    }
}
