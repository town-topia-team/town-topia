package com.alex.test.village.golem;

import com.alex.test.village.golem.GolemPart.Cell;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which piles of blocks are an iron golem statue, which way it looks, and which block comes next. */
class GolemPartTest {

    private static final int[][] FRONTS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /** A little world around the legs block; everything not put down is air. */
    private static final class World implements GolemPart.Cells {
        final Map<List<Integer>, Cell> cells = new HashMap<>();

        World put(int x, int y, int z, Cell cell) {
            cells.put(List.of(x, y, z), cell);
            return this;
        }

        @Override
        public Cell at(int x, int y, int z) {
            return cells.getOrDefault(List.of(x, y, z), Cell.AIR);
        }

        static World statue(int frontX, int frontZ) {
            World world = new World();
            for (GolemPart part : GolemKind.IRON.parts) {
                world.put(part.x(frontX, frontZ), part.up, part.z(frontX, frontZ),
                        part == GolemPart.HEAD ? Cell.PUMPKIN : Cell.IRON);
            }
            return world;
        }
    }

    @Test
    void looksWhereThePumpkinLooks() {
        for (int[] f : FRONTS) assertArrayEquals(f, GolemPart.frontOf(GolemKind.IRON, f[0], f[1], World.statue(f[0], f[1])));
    }

    @Test
    void aPumpkinLookingAlongTheArmsStillGivesAFrontAcrossThem() {
        // Arms east and west, the pumpkin looks east: the statue looks south, the pumpkin's right.
        assertArrayEquals(new int[]{0, 1}, GolemPart.frontOf(GolemKind.IRON, 1, 0, World.statue(0, -1)));
        assertArrayEquals(new int[]{0, -1}, GolemPart.frontOf(GolemKind.IRON, -1, 0, World.statue(0, -1)));
    }

    @Test
    void withArmsBothWaysTheFaceDecides() {
        World cross = World.statue(0, -1);
        World.statue(1, 0).cells.forEach(cross.cells::put);
        for (int[] f : FRONTS) assertArrayEquals(f, GolemPart.frontOf(GolemKind.IRON, f[0], f[1], cross));
    }

    @Test
    void theRightArmIsOnTheRight() {
        // Looking north, east is on the right.
        assertEquals(1, GolemPart.RIGHT_ARM.x(0, -1));
        assertEquals(0, GolemPart.RIGHT_ARM.z(0, -1));
        assertEquals(-1, GolemPart.LEFT_ARM.x(0, -1));
    }

    @Test
    void anyMissingBlockMeansNoStatue() {
        for (GolemPart gone : GolemKind.IRON.parts) {
            World world = World.statue(0, 1).put(gone.x(0, 1), gone.up, gone.z(0, 1), Cell.AIR);
            assertNull(GolemPart.frontOf(GolemKind.IRON, 0, 1, world), gone.name());
            assertEquals(gone, GolemPart.missing(GolemKind.IRON, 0, 1, world));
        }
    }

    @Test
    void minecraftWantsAirBesideTheHeadAndTheLegs() {
        for (int y : new int[]{0, 2}) for (int x : new int[]{-1, 1}) {
            assertNull(GolemPart.frontOf(GolemKind.IRON, 0, 1, World.statue(0, 1).put(x, y, 0, Cell.OTHER)));
        }
        // In front and behind it does not matter.
        assertArrayEquals(new int[]{0, 1}, GolemPart.frontOf(GolemKind.IRON, 0, 1, World.statue(0, 1).put(0, 0, 1, Cell.OTHER)));
    }

    @Test
    void stacksFromTheGroundUpWithTheHeadLast() {
        World world = new World();
        Set<Integer> levels = new HashSet<>();
        int below = 0;
        for (GolemPart want : GolemKind.IRON.parts) {
            GolemPart next = GolemPart.missing(GolemKind.IRON, 1, 0, world);
            assertEquals(want, next);
            assertEquals(true, next.up >= below, "never a block under one that already stands");
            below = next.up;
            levels.add(next.up);
            world.put(next.x(1, 0), next.up, next.z(1, 0), next == GolemPart.HEAD ? Cell.PUMPKIN : Cell.IRON);
        }
        assertNull(GolemPart.missing(GolemKind.IRON, 1, 0, world));
        assertEquals(Set.of(0, 1, 2), levels);
    }

    @Test
    void aWrongBlockIsNotTheRightOne() {
        assertEquals(GolemPart.BODY, GolemPart.missing(GolemKind.IRON, 0, 1, World.statue(0, 1).put(0, 1, 0, Cell.PUMPKIN)));
        assertEquals(GolemPart.HEAD, GolemPart.missing(GolemKind.IRON, 0, 1, World.statue(0, 1).put(0, 2, 0, Cell.IRON)));
    }

    @Test
    void oneLineNamesTheStepThatCanBeDoneNow() {
        assertEquals(GolemRuleSteps.Next.WORKSHOP, new GolemRuleSteps(false, false, false, false).next());
        assertEquals(GolemRuleSteps.Next.WORKSHOP, new GolemRuleSteps(true, false, true, false).next());
        assertEquals(GolemRuleSteps.Next.SCULPTOR, new GolemRuleSteps(false, true, true, false).next());
        assertEquals(GolemRuleSteps.Next.CASTER, new GolemRuleSteps(true, true, false, true).next());
        assertEquals(GolemRuleSteps.Next.SKILL, new GolemRuleSteps(true, true, true, true).next());
        assertEquals(GolemRuleSteps.Next.NOTHING, new GolemRuleSteps(true, true, true, false).next());
    }
}
