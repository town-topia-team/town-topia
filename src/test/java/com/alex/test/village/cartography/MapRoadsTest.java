package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapRoadsTest {

    private static final int[] FOUR = {0, 0, 1, 0, 2, 0, 3, 0};

    @Test
    void aStripIsAsWideAsAskedAndNamesNoBlockTwice() {
        for (int wide = MapRoads.NARROW; wide <= MapRoads.WIDE; wide++) {
            int[] strip = MapLine.of(new int[] {0, 0, 40, 0}).strip(wide);
            Set<Long> seen = new HashSet<>();
            int across = 0;
            for (int i = 0; i < strip.length; i += 2) {
                assertTrue(seen.add((long) strip[i] << 32 | strip[i + 1] & 0xFFFFFFFFL));
                if (strip[i] == 20) across++;
            }
            assertEquals(wide, across);
        }
    }

    @Test
    void aLaidRoadIsTakenUpBeforeItIsGone() {
        MapRoads roads = new MapRoads();
        MapRoads.Road road = roads.add(MapRoads.Kind.GRAVEL, 2, FOUR);
        assertNotNull(road);
        roads.laid(roads.tile(0, 0), 64, "minecraft:grass_block");
        roads.laid(roads.tile(1, 0), 64, "minecraft:dirt");
        assertEquals(MapRoads.Kind.GRAVEL, roads.laidAt(0, 64, 0));
        assertNull(roads.laidAt(0, 65, 0));
        assertTrue(roads.erase(road.id()));
        assertFalse(roads.erase(road.id()));
        assertEquals(2, road.tiles().size());
        roads.forget(roads.tile(0, 0));
        assertNotNull(roads.byId(road.id()));
        roads.forget(roads.tile(1, 0));
        assertNull(roads.byId(road.id()));
        assertTrue(roads.isEmpty());
    }

    @Test
    void aRoadNobodyLaidOrThatWasThereBeforeIsGoneAtOnce() {
        MapRoads roads = new MapRoads();
        assertTrue(roads.erase(roads.add(MapRoads.Kind.PATH, 2, FOUR).id()));
        assertTrue(roads.isEmpty());
        assertTrue(roads.erase(roads.take(MapRoads.Kind.PATH, new int[] {0, 64, 0, 1, 64, 0}).id()));
        assertTrue(roads.isEmpty());
    }

    @Test
    void aNewRoadOverAnOldOneRemembersTheGroundUnderBoth() {
        MapRoads roads = new MapRoads();
        MapRoads.Road old = roads.add(MapRoads.Kind.GRAVEL, 2, FOUR);
        roads.laid(roads.tile(1, 0), 70, "minecraft:grass_block");
        MapRoads.Road bricks = roads.add(MapRoads.Kind.STONE_BRICKS, 2, new int[] {1, 0, 1, 1});
        assertSame(bricks, roads.at(1, 0));
        assertEquals(3, old.tiles().size());
        assertEquals("minecraft:grass_block", roads.tile(1, 0).before());
        assertEquals(70, roads.tile(1, 0).y());
        roads.laid(roads.tile(1, 0), 70, "minecraft:gravel");
        assertEquals("minecraft:grass_block", roads.tile(1, 0).before());
    }

    @Test
    void aRoadDrawnOverAnotherAndErasedAgainLeavesTheOldBlocksToBeTakenUp() {
        MapRoads roads = new MapRoads();
        roads.add(MapRoads.Kind.GRAVEL, 2, FOUR);
        roads.laid(roads.tile(1, 0), 70, "minecraft:grass_block");
        MapRoads.Road bricks = roads.add(MapRoads.Kind.STONE_BRICKS, 2, FOUR);
        // Until the bricks are laid the gravel is still a road.
        assertEquals(MapRoads.Kind.GRAVEL, roads.laidAt(1, 70, 0));
        assertNull(roads.laidAt(2, 0, 0));
        assertTrue(roads.erase(bricks.id()));
        assertEquals(1, bricks.tiles().size());
        assertEquals(MapRoads.Kind.GRAVEL, roads.lying(roads.tile(1, 0)));
        assertEquals("minecraft:grass_block", roads.tile(1, 0).before());
    }

    @Test
    void aSmallerVillageForgetsTheRoadOutside() {
        MapRoads roads = new MapRoads();
        roads.add(MapRoads.Kind.PATH, 2, new int[] {14, 0, 15, 0, 16, 0, 17, 0});
        roads.keepWithin(-1, -1, 0, 1);
        assertEquals(2, roads.size());
        assertNull(roads.at(16, 0));
    }

    @Test
    void whatCouldNotBeLaidIsLookedAtAgainTheNextDay() {
        MapRoads roads = new MapRoads();
        roads.add(MapRoads.Kind.PATH, 2, FOUR);
        roads.newDay(3);
        roads.left(roads.tile(2, 0));
        roads.newDay(3);
        assertEquals(MapRoads.State.LEFT, roads.tile(2, 0).state());
        roads.newDay(4);
        assertEquals(MapRoads.State.OPEN, roads.tile(2, 0).state());
    }
}
