package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SnowGolemKindTest {

    private static final GolemKind SNOW = GolemKind.SNOW;

    private static GolemPart.Cells stack(GolemPart.Cell... up) {
        return (x, y, z) -> x == 0 && z == 0 && y >= 0 && y < up.length ? up[y] : GolemPart.Cell.OTHER;
    }

    @Test
    void threeBlocksOneOnTheOther() {
        var whole = stack(GolemPart.Cell.SNOW, GolemPart.Cell.SNOW, GolemPart.Cell.PUMPKIN);
        assertNull(GolemPart.missing(SNOW, 0, 1, whole));
        // Walls beside it are no trouble, unlike for an iron one.
        assertArrayEquals(new int[]{1, 0}, GolemPart.frontOf(SNOW, 1, 0, whole));
        assertEquals(GolemPart.LEGS, GolemPart.missing(GolemKind.IRON, 0, 1, whole));
        assertEquals(GolemPart.BODY, GolemPart.missing(SNOW, 0, 1, stack(GolemPart.Cell.SNOW, GolemPart.Cell.IRON, GolemPart.Cell.PUMPKIN)));
        assertEquals(GolemPart.HEAD, GolemPart.missing(SNOW, 0, 1, stack(GolemPart.Cell.SNOW, GolemPart.Cell.SNOW)));
        assertTrue(SNOW.index(GolemPart.LEFT_ARM) < 0);
    }

    @Test
    void setsAndCarvesOneBlockAfterTheOther() {
        StringBuilder done = new StringBuilder();
        int blocks = 0, shaped = 0;
        for (int i = 0; i < 100; i++) {
            GolemCarving.Next next = GolemCarving.next(SNOW, blocks, shaped);
            if (next == GolemCarving.Next.READY) break;
            if (next == GolemCarving.Next.SET_BLOCK) {
                shaped = GolemCarving.afterSetting(SNOW, SNOW.parts.get(blocks++), shaped);
                done.append('S');
            } else {
                GolemPart at = GolemCarving.at(SNOW, shaped);
                assertEquals(blocks - 1, SNOW.index(at));
                shaped = GolemCarving.most(SNOW, SNOW.index(at) + 1);
                done.append('C');
            }
        }
        assertEquals("SCSCSC", done.toString());
        assertEquals(GolemCarving.WHOLE, shaped);
        assertEquals(GolemPart.HEAD, GolemCarving.at(SNOW, GolemCarving.builtByHand(SNOW)));
        assertTrue(GolemCarving.perTick(SNOW, 1) > GolemCarving.perTick(GolemKind.IRON, 1));
    }

    @Test
    void whatWasWrittenBeforeThereWereKindsIsIron() {
        assertEquals(GolemKind.IRON, GolemKind.byName(""));
        assertEquals(GolemKind.IRON, GolemKind.byName("GOLD"));
        assertEquals(SNOW, GolemKind.byName(SNOW.name()));
        assertEquals(GolemKind.IRON, GolemKind.byNumber(77));
    }

    @Test
    void itsLinesAreCarvedBlockByBlock() {
        var lines = GolemLines.all(SNOW);
        assertTrue(lines.stream().allMatch(p -> p.part() == GolemPart.LEGS || p.part() == GolemPart.BODY));
        assertTrue(lines.stream().noneMatch(p -> p.after() > 0 && GolemLines.isCarved(SNOW, p, 0)));
        int legs = GolemCarving.most(SNOW, 1), body = GolemCarving.most(SNOW, 2);
        assertTrue(lines.stream().allMatch(p -> GolemLines.isCarved(SNOW, p, legs) == (p.part() == GolemPart.LEGS)));
        assertTrue(lines.stream().allMatch(p -> GolemLines.isCarved(SNOW, p, body)));
    }

    @Test
    void frozenEndsByItselfAndTheClipsGoOnWhereTheyStood() {
        Frozen frozen = new Frozen();
        assertFalse(frozen.isFrozen(100));
        assertFalse(frozen.thawedWithin(100, 120));
        assertEquals(100, frozen.clock(100));
        frozen.freeze(100, 60, false);
        assertTrue(frozen.isFrozen(100) && frozen.isFrozen(159));
        assertFalse(frozen.isFrozen(160));
        assertEquals(100, frozen.clock(100));
        assertEquals(100, frozen.clock(140));
        assertEquals(101, frozen.clock(161));
        assertTrue(frozen.thawedWithin(200, 120));
        assertFalse(frozen.thawedWithin(280, 120));
        // Broken out of the second one early.
        frozen.freeze(300, 60, true);
        assertEquals(240, frozen.clock(320));
        frozen.thaw(320);
        assertFalse(frozen.isFrozen(320));
        assertEquals(250, frozen.clock(330));
        assertEquals(0, frozen.left(330));
    }
}
