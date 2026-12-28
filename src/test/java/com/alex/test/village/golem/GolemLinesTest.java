package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GolemLinesTest {

    private final List<GolemLines.Pixel> lines = GolemLines.all(GolemKind.IRON);

    @Test
    void everyPixelIsOnItsBlockAndThereOnce() {
        Set<String> seen = new HashSet<>();
        for (GolemLines.Pixel p : lines) {
            assertTrue(p.column() >= 0 && p.column() < 16 && p.row() >= 0 && p.row() < 16, p.toString());
            assertTrue(p.after() >= 0 && p.after() < 1, p.toString());
            assertTrue(seen.add(p.part() + " " + p.side() + " " + p.column() + " " + p.row()), p.toString());
        }
    }

    @Test
    void theHeadKeepsThePumpkinsOwnFace() {
        assertTrue(lines.stream().noneMatch(p -> p.part() == GolemPart.HEAD));
    }

    @Test
    void theLinesOfOneBlockComeTogether() {
        Set<GolemPart> done = new HashSet<>();
        GolemPart now = null;
        for (GolemLines.Pixel p : lines) {
            if (p.part() == now) continue;
            assertTrue(done.add(p.part()), "comes twice: " + p.part());
            now = p.part();
        }
    }

    @Test
    void theArmsLinesMeetTheBodys() {
        for (GolemLines.Side side : new GolemLines.Side[]{GolemLines.Side.FRONT}) {
            for (int row = 0; row < 16; row++) {
                boolean body = has(GolemPart.BODY, side, 0, row);
                // Its right arm is on the left of somebody who looks at its front.
                if (body && row != 1) assertTrue(has(GolemPart.RIGHT_ARM, side, 15, row), "row " + row);
            }
        }
    }

    @Test
    void nothingIsCarvedAtFirstAndAllOfItAtTheEnd() {
        assertTrue(lines.stream().noneMatch(p -> p.after() > 0 && GolemLines.isCarved(GolemKind.IRON, p, 0)));
        assertTrue(lines.stream().allMatch(p -> GolemLines.isCarved(GolemKind.IRON, p, GolemCarving.WHOLE)));
    }

    private boolean has(GolemPart part, GolemLines.Side side, int column, int row) {
        return lines.stream().anyMatch(p -> p.part() == part && p.side() == side && p.column() == column && p.row() == row);
    }
}
