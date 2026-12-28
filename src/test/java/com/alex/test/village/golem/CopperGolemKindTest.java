package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.alex.test.village.golem.GolemKind.COPPER;
import static org.junit.jupiter.api.Assertions.*;

/** A copper golem's statue: one block of copper and the pumpkin on it. */
class CopperGolemKindTest {

    private static GolemPart.Cells stack(GolemPart.Cell... up) {
        return (x, y, z) -> x == 0 && z == 0 && y >= 0 && y < up.length ? up[y] : GolemPart.Cell.AIR;
    }

    @Test
    void isTwoBlocksHighWithTheHeadLast() {
        assertEquals(List.of(GolemPart.LEGS, GolemPart.LOW_HEAD), COPPER.parts);
        assertEquals(1, COPPER.head().up);
        assertEquals(GolemPart.LEGS, GolemPart.missing(COPPER, 0, 1, stack()));
        assertEquals(GolemPart.LOW_HEAD, GolemPart.missing(COPPER, 0, 1, stack(GolemPart.Cell.COPPER)));
        assertNull(GolemPart.missing(COPPER, 0, 1, stack(GolemPart.Cell.COPPER, GolemPart.Cell.PUMPKIN)));
        assertArrayEquals(new int[]{0, 1}, GolemPart.frontOf(COPPER, 0, 1, stack(GolemPart.Cell.COPPER, GolemPart.Cell.PUMPKIN)));
        assertNull(GolemPart.frontOf(COPPER, 0, 1, stack(GolemPart.Cell.IRON, GolemPart.Cell.PUMPKIN)));
    }

    @Test
    void everyKindComesBackFromASaveAsItself() {
        for (GolemKind kind : GolemKind.values()) {
            assertEquals(kind, GolemKind.byName(kind.name()));
            assertEquals(kind, GolemKind.byNumber(kind.ordinal()));
            assertTrue(kind.head().isHead(), kind.name());
            assertEquals(1, kind.parts.stream().filter(GolemPart::isHead).count(), kind.name());
        }
        assertEquals(GolemKind.IRON, GolemKind.byName("GOLD"));
        assertEquals(GolemKind.IRON, GolemKind.byNumber(99));
        assertEquals(GolemKind.IRON, GolemKind.byNumber(-1));
    }

    @Test
    void everyKindGetsCarvedToTheEnd() {
        for (GolemKind kind : GolemKind.values()) {
            int shaped = 0, blocks = 0;
            for (int i = 0; i < 40 && GolemCarving.next(kind, blocks, shaped) != GolemCarving.Next.READY; i++) {
                if (GolemCarving.next(kind, blocks, shaped) == GolemCarving.Next.SET_BLOCK) shaped = GolemCarving.afterSetting(kind, kind.parts.get(blocks++), shaped);
                else shaped = GolemCarving.most(kind, blocks);
            }
            assertEquals(GolemCarving.WHOLE, shaped, kind.name());
            assertEquals(kind.parts.size(), blocks, kind.name());
        }
    }

    @Test
    void itsLinesAreOnTheCopperOnly() {
        List<GolemLines.Pixel> lines = GolemLines.all(COPPER);
        assertFalse(lines.isEmpty());
        assertTrue(lines.stream().allMatch(p -> p.part() == GolemPart.LEGS));
        assertTrue(lines.stream().allMatch(p -> GolemLines.isCarved(COPPER, p, GolemCarving.WHOLE)));
    }
}
