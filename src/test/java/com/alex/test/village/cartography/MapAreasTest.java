package com.alex.test.village.cartography;

import com.alex.test.village.cartography.MapAreas.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapAreasTest {

    @Test
    void withNothingDrawnEveryTreeMayBeCutAndNoGroundIsKept() {
        MapAreas areas = new MapAreas();
        assertTrue(areas.mayCut(5, 5));
        assertFalse(areas.keepsClear(5, 5));
        assertFalse(areas.limitsCutting());
    }

    @Test
    void onceThereIsACuttingAreaOnlyTreesInsideOneAreCut() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.CUT, 20, 20, 10, 10);
        assertTrue(areas.mayCut(10, 20));
        assertTrue(areas.mayCut(20, 10));
        assertFalse(areas.mayCut(21, 10));
    }

    @Test
    void neverCutWinsOverCutHere() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.CUT, 0, 0, 20, 20);
        areas.add(Kind.NEVER_CUT, 5, 5, 8, 8);
        assertFalse(areas.mayCut(6, 6));
        assertTrue(areas.mayCut(9, 9));
    }

    @Test
    void neverCutAloneLeavesTheRestOfTheVillageToTheLumberjacks() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.NEVER_CUT, 5, 5, 8, 8);
        assertTrue(areas.mayCut(100, 100));
    }

    @Test
    void keepClearSaysNothingAboutTrees() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.KEEP_CLEAR, 0, 0, 9, 9);
        assertTrue(areas.keepsClear(9, 0));
        assertFalse(areas.keepsClear(10, 0));
        assertTrue(areas.mayCut(5, 5));
        assertFalse(areas.limitsCutting());
    }

    @Test
    void treesThatComeDownTogetherAreJudgedByAllTheirFeet() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.NEVER_CUT, 10, 0, 20, 10);
        assertTrue(areas.mayCut(new int[] {5, 5, 9, 5}));
        assertFalse(areas.mayCut(new int[] {5, 5, 10, 5}));
        areas.add(Kind.CUT, 0, 0, 5, 10);
        assertTrue(areas.mayCut(new int[] {7, 5, 5, 5}));
        assertFalse(areas.mayCut(new int[] {7, 5, 8, 5}));
        // The quick look only says no when it is sure.
        assertTrue(areas.mayCutNear(8, 5, 12));
        assertFalse(areas.mayCutNear(12, 5, 12));
        assertFalse(areas.mayCutNear(40, 5, 12));
    }

    @Test
    void onlyKeepClearAreasMoveTheirOwnVersion() {
        MapAreas areas = new MapAreas();
        int before = areas.clearVersion();
        areas.add(Kind.CUT, 0, 0, 5, 5);
        int cut = areas.clearVersion();
        areas.add(Kind.NEVER_CUT, 10, 10, 15, 15);
        assertEquals(before, cut);
        assertEquals(cut, areas.clearVersion());
        MapAreas.Area clear = areas.add(Kind.KEEP_CLEAR, 20, 20, 25, 25);
        assertNotNull(clear);
        assertTrue(cut != areas.clearVersion());
    }

    @Test
    void aBiggerBoxSwallowsTheSmallerOnesOfItsKind() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.CUT, 1, 1, 3, 3);
        areas.add(Kind.NEVER_CUT, 1, 1, 3, 3);
        MapAreas.Area big = areas.add(Kind.CUT, 0, 0, 9, 9);
        assertEquals(2, areas.all().size());
        assertEquals(big, areas.add(Kind.CUT, 4, 4, 5, 5));
        assertEquals(2, areas.all().size());
    }

    @Test
    void anAreaLeftOutsideTheLandNoLongerStopsAnybody() {
        MapAreas areas = new MapAreas();
        areas.add(Kind.CUT, 100, 100, 120, 120);
        assertFalse(areas.mayCut(5, 5));
        areas.setLand(new int[] {0, 0, 1, 1});
        assertTrue(areas.mayCut(5, 5));
        areas.setLand(new int[] {0, 0, 7, 7});
        assertFalse(areas.mayCut(5, 5));
    }

    @Test
    void noMoreThanTheMostAreAccepted() {
        MapAreas areas = new MapAreas();
        for (int i = 0; i < MapAreas.MOST; i++) assertNotNull(areas.add(Kind.CUT, i * 10, 0, i * 10 + 3, 3));
        assertNull(areas.add(Kind.CUT, 5000, 0, 5003, 3));
        assertNotNull(areas.remove(areas.all().get(0).id()));
        assertNotNull(areas.add(Kind.CUT, 5000, 0, 5003, 3));
    }

    @Test
    void numbersStayUniqueAfterLoading() {
        MapAreas areas = new MapAreas();
        areas.restore(List.of(new MapAreas.Area(7, Kind.CUT, 0, 0, 3, 3)));
        assertEquals(8, areas.add(Kind.CUT, 50, 50, 53, 53).id());
        assertNull(areas.remove(1));
    }
}
