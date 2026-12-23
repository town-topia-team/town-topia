package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.villagers.tradesman.behavior.SoloMoves.Cell;
import com.alex.test.village.villagers.tradesman.behavior.SoloMoves.Stand;
import com.alex.test.village.villagers.tradesman.behavior.SoloMoves.Way;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which move he makes at a barrel somebody put down, and from where; and how long what he does alone takes. */
class SoloMovesTest {

    private static final int[] UP = {0, 1, 0}, DOWN = {0, -1, 0}, EAST = {1, 0, 0}, NORTH = {0, 0, -1};

    /** A free cell on the barrel's floor with room all round. */
    private static Cell cell(int x, int z, double away) { return new Cell(x, z, 0, 3, true, true, away); }

    private static Stand stand(int[] lid, int air, List<Cell> cells) {
        return SoloMoves.stand(true, lid[0], lid[1], lid[2], air, false, cells, 0);
    }

    @Test
    void withTheLidUpHeDivesFromTheNearestSide() {
        Stand at = stand(UP, 2, List.of(cell(1, 0, 3), cell(-1, 0, 1), cell(0, 1, 2)));
        assertEquals(Way.DIVE, at.way());
        assertEquals(-1, at.cell().x());
        assertEquals(VillagerAnimationState.TRADE_RUMMAGE, SoloMoves.clip(at.way(), false));
        assertEquals(VillagerAnimationState.TRADE_PAYIN, SoloMoves.clip(at.way(), true));
    }

    @Test
    void ratherWhereHisLegsHaveRoomBehindHim() {
        Cell wall = new Cell(1, 0, 0, 3, false, true, 1);
        assertEquals(0, stand(UP, 2, List.of(wall, cell(0, 1, 3))).cell().x());
        assertEquals(0, stand(UP, 2, List.of(cell(0, 1, 3), wall)).cell().x());
        assertEquals(1, stand(UP, 2, List.of(wall)).cell().x(), "but a wall behind him does not forbid it");
    }

    @Test
    void withTheLidToASideHeKneelsBeforeItAndNowhereElse() {
        List<Cell> all = List.of(cell(1, 0, 4), cell(-1, 0, 0), cell(0, 1, 1), cell(0, -1, 2));
        Stand east = stand(EAST, 1, all), north = stand(NORTH, 1, all);
        assertEquals(Way.KNEEL, east.way());
        assertEquals(List.of(1, 0), List.of(east.cell().x(), east.cell().z()));
        assertEquals(List.of(0, -1), List.of(north.cell().x(), north.cell().z()));
        assertNull(stand(EAST, 1, List.of(cell(-1, 0, 0), cell(0, 1, 1))), "the cell before the lid is taken");
        assertEquals(VillagerAnimationState.TRADE_RUMMAGE_LOW, SoloMoves.clip(Way.KNEEL, false));
        assertEquals(VillagerAnimationState.TRADE_PAYIN_LOW, SoloMoves.clip(Way.KNEEL, true));
    }

    @Test
    void anythingElseIsThePlainWay() {
        List<Cell> one = List.of(cell(1, 0, 1));
        assertNull(stand(DOWN, 2, one), "lid down");
        assertNull(stand(UP, 1, one), "a block two over it: his head and back have no room");
        assertNull(stand(UP, 0, one), "a block on it");
        assertNull(stand(EAST, 0, one), "a block on it, where he pats it");
        assertNull(stand(UP, 2, List.of()), "no free cell");
        assertNull(SoloMoves.stand(false, 0, 1, 0, 2, false, one, 0), "nobody looks on");
        assertNull(SoloMoves.stand(true, 0, 1, 0, 2, true, one, 0), "the merchant's goods lie on it");
        assertNull(SoloMoves.stand(true, 1, 0, 0, 1, true, one, 0), "a frame on its lid");
    }

    @Test
    void onlyFromTheBarrelsOwnFloorWithRoomForIt() {
        for (double floor : new double[] {-1, -0.5, 0.0625, 0.5, 1})
            assertNull(stand(UP, 2, List.of(new Cell(1, 0, floor, 3, true, true, 1))), "a floor " + floor + " higher");
        assertNull(stand(UP, 2, List.of(new Cell(1, 0, 0, 2, true, true, 1))), "his legs would be in the ceiling");
        assertEquals(Way.KNEEL, stand(EAST, 1, List.of(new Cell(1, 0, 0, 2, true, true, 1))).way(), "on his knees he fits");
        assertNull(stand(EAST, 1, List.of(new Cell(1, 0, 0, 3, true, false, 1))), "a wall at his elbow");
        assertEquals(Way.DIVE, stand(UP, 2, List.of(new Cell(1, 0, 0, 3, true, false, 1))).way());
    }

    @Test
    void neverALongDetour() {
        assertNull(stand(UP, 2, List.of(cell(1, 0, SoloMoves.DETOUR + 0.1))), "he reaches it from where he stands");
        assertEquals(1, stand(UP, 2, List.of(cell(1, 0, SoloMoves.DETOUR))).cell().x());
        assertEquals(1, SoloMoves.stand(true, 0, 1, 0, 2, false, List.of(cell(1, 0, 12)), 10).cell().x(), "he has to go there anyhow");
    }

    @Test
    void theTimes() {
        assertEquals(40, SoloMoves.handOver(false));
        assertEquals(36, SoloMoves.handOver(true));
        for (Way way : Way.values()) for (boolean paying : new boolean[] {false, true})
            assertTrue(SoloMoves.handOver(paying) < SoloMoves.ticks(SoloMoves.clip(way, paying)));
        assertEquals(66, SoloMoves.ticks(VillagerAnimationState.TRADE_RUMMAGE));
        assertEquals(58, SoloMoves.ticks(VillagerAnimationState.TRADE_PAYIN_LOW));
        assertEquals(46, SoloMoves.ticks(VillagerAnimationState.TRADE_LOADUP));
    }

    /** The game's own clip timer puts him back to standing: that must not come before the job is done with the move. */
    @Test
    void theBodyHoldsEachMoveAtLeastAsLongAsTheJobDoes() {
        for (VillagerAnimationState clip : VillagerAnimationState.values())
            if (clip.isTrade()) assertTrue(VillagerAnimationState.getDuration(clip) >= SoloMoves.ticks(clip), clip + "");
    }

    @Test
    void hisLookThroughTheGoodsHasNoFixedBeat() {
        Set<Integer> seen = new HashSet<>();
        SplittableRandom random = new SplittableRandom(1);
        for (int i = 0; i < 500; i++) {
            int ticks = SoloMoves.untilNextSort(random);
            assertTrue(ticks >= 160 && ticks <= 480, ticks + "");
            seen.add(ticks);
        }
        assertTrue(seen.size() > 100);
    }
}
