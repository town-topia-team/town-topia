package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillageMapTest {

    private static final int[] LAND = {-1, -1, 0, 0};

    private static byte[] ink(int value) {
        byte[] ink = new byte[VillageMap.CELLS];
        Arrays.fill(ink, (byte) value);
        return ink;
    }

    @Test
    void keysKeepChunksWestAndNorthOfTheMiddle() {
        for (int x : new int[] {-1875000, -1, 0, 1, 1875000}) {
            for (int z : new int[] {-1875000, -1, 0, 1, 1875000}) {
                long key = VillageMap.key(x, z);
                assertEquals(x, VillageMap.keyX(key));
                assertEquals(z, VillageMap.keyZ(key));
            }
        }
        assertEquals(255, VillageMap.cell(-1, -1));
    }

    @Test
    void notesAreDrawnInTheOrderTheyWereSeenAndOnlyThenOnTheMap() {
        VillageMap map = new VillageMap();
        map.note(0, 0, ink(4), 1);
        map.note(-1, 0, ink(5), 1);
        map.noteStop();
        assertNull(map.at(0, 0));
        assertEquals(1, map.lookedDay(0, 0));
        assertTrue(map.drawNext());
        assertEquals(4, map.at(0, 0).ink()[0]);
        assertNull(map.at(-1, 0));
        assertTrue(map.drawNext());
        assertFalse(map.drawNext());
        assertEquals(0, map.stopsNoted());
    }

    @Test
    void onlyWhatWasDrawnSinceIsSentAgain() {
        VillageMap map = new VillageMap();
        map.note(0, 0, ink(4), 1);
        map.drawNext();
        int seen = map.version();
        assertTrue(map.drawnSince(seen, LAND).isEmpty());
        map.note(-1, -1, ink(5), 2);
        map.drawNext();
        assertEquals(1, map.drawnSince(seen, LAND).size());
        assertEquals(2, map.drawnSince(0, LAND).size());
        assertEquals(2, map.drawnOf(LAND));
        assertFalse(map.isFull(LAND));
    }

    @Test
    void aMapComesBackFromItsFileAsItWas() throws IOException {
        VillageMap map = new VillageMap();
        map.note(0, 0, ink(4), 1);
        map.drawNext();
        map.note(-1, 0, ink(5), 2);
        map.noteStop();
        map.turnTrailsTo(2);
        map.walked(0, 0, 4, 0);
        map.mapmaker(new UUID(1, 2), new VillageMap.Mapmaker("Ada", 25));
        VillageMap back = MapCodec.read(new DataInputStream(new ByteArrayInputStream(MapCodec.write(map))));
        assertArrayEquals(ink(4), back.at(0, 0).ink());
        assertEquals(2, back.lookedDay(-1, 0));
        assertEquals(1, back.sheetsNoted());
        assertEquals(1, back.stopsNoted());
        assertEquals(1, back.trails().perDay(3, 0));
        assertEquals(25, back.bestLevel());
        assertFalse(back.isDirty());
        assertArrayEquals(MapCodec.write(back), MapCodec.write(MapCodec.read(
                new DataInputStream(new ByteArrayInputStream(MapCodec.write(back))))));
    }

    @Test
    void aBrokenFileIsRefused() {
        assertThrows(IOException.class, () -> MapCodec.read(new DataInputStream(new ByteArrayInputStream(new byte[] {1, 2, 3, 4, 5}))));
    }

    @Test
    void anOldMapComesBackFromItsFile() throws IOException {
        VillageMap map = new VillageMap();
        map.note(0, -1, ink(9), 1);
        map.drawNext();
        MapPage page = new MapPage(6, LAND, MapPage.inkOf(map, LAND), List.of(new MapPage.Mark("Hall", "towntopia:x", 1, 2, 3, 4)));
        MapPage back = MapCodec.readPage(new DataInputStream(new ByteArrayInputStream(MapCodec.write(page))));
        assertEquals(6, back.day());
        assertArrayEquals(LAND, back.land());
        assertArrayEquals(page.ink(), back.ink());
        assertEquals(page.marks(), back.marks());
        assertEquals(page.sum(), back.sum());
        // North east chunk of a two by two land.
        assertEquals(9, back.ink()[16]);
        assertEquals(0, back.ink()[15]);
    }
}
