package com.alex.test.ui.screen;

import com.alex.test.ui.screen.DiaryLeaves.Chunk;
import com.alex.test.ui.screen.DiaryLeaves.Leaf;
import com.alex.test.ui.screen.DiaryLeaves.Room;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A day's entries over the leaves of the diary: whole, in order, all of them. */
class DiaryLeavesTest {

    private static final DiaryLeaves LEAVES = new DiaryLeaves(10, 6, 3);
    private static final Room ROOM = new Room(100, 110, 126, 126, false, 60);

    private static List<Chunk> day(int... heights) {
        List<Chunk> day = new ArrayList<>();
        // Below 0: the first entry of a part of the day, with its heading.
        for (int height : heights) day.add(new Chunk(Math.abs(height), height < 0));
        return day;
    }

    @Test
    void aShortDayLeavesTheRightPageFree() {
        assertEquals(List.of(new Leaf(0, 3, 3, true)), LEAVES.of(day(-30, 20, -30), ROOM));
        assertEquals(List.of(new Leaf(0, 0, 0, true)), LEAVES.of(day(), ROOM));
    }

    @Test
    void theStoryRunsOnOverTheRightPageWithTheEndOfTheDayUnderIt() {
        assertEquals(List.of(new Leaf(0, 3, 5, true)), LEAVES.of(day(-30, 20, -30, -30, 20), ROOM));
    }

    @Test
    void withoutRoomForTheEndOfTheDayItsLastPartGoesToTheNextLeaf() {
        // 30 + 20 + 30 on the right fit, but not with the 60 of the end of the day under them.
        assertEquals(List.of(new Leaf(0, 3, 5, false), new Leaf(5, 6, 6, true)), LEAVES.of(day(-30, 20, -30, -30, 20, -30), ROOM));
        // One part of the day only: its last entry.
        assertEquals(List.of(new Leaf(0, 3, 5, false), new Leaf(5, 6, 6, true)), LEAVES.of(day(-30, 20, 30, 30, 20, 20), ROOM));
    }

    @Test
    void aFullCardLeavesTheRightPageToItself() {
        Room today = new Room(100, 110, 5, 126, true, 60);
        assertEquals(List.of(new Leaf(0, 3, 3, false), new Leaf(3, 5, 5, true)), LEAVES.of(day(-30, 20, -30, -30, 20), today));
    }

    @Test
    void underACardThePartOfTheDayIsSaidAgain() {
        // 30 and 30 fit into 60, but not with the heading that has to stand over them.
        List<Chunk> day = day(-30, 30, 30, 27, 30, -30);
        assertEquals(new Leaf(0, 3, 5, false), LEAVES.of(day, new Room(100, 110, 60, 126, false, 0)).get(0));
        assertEquals(new Leaf(0, 3, 4, false), LEAVES.of(day, new Room(100, 110, 60, 126, true, 0)).get(0));
    }

    @Test
    void everyEntryStandsSomewhereOnceAndNothingRunsOver() {
        Random random = new Random(12);
        for (int round = 0; round < 20_000; round++) {
            List<Chunk> day = new ArrayList<>();
            int entries = random.nextInt(40);
            for (int i = 0; i < entries; i++) {
                boolean head = i == 0 || random.nextInt(5) == 0;
                day.add(new Chunk(10 * (1 + random.nextInt(5)) + (head ? 10 : 0), head));
            }
            int page = 70 + random.nextInt(180);
            boolean card = random.nextBoolean();
            Room room = new Room(page - 24, page - 14, card ? random.nextInt(page) : page, page, card, random.nextInt(90));
            List<Leaf> leaves = LEAVES.of(day, room);
            int at = 0;
            for (int i = 0; i < leaves.size(); i++) {
                Leaf leaf = leaves.get(i);
                assertEquals(at, leaf.from());
                assertTrue(leaf.from() <= leaf.middle() && leaf.middle() <= leaf.to());
                assertEquals(i == leaves.size() - 1, leaf.last());
                assertTrue(leaf.last() || leaf.to() > leaf.from(), "a leaf with nothing on it");
                int left = (i == 0 ? room.left() : room.leftLater()) - (i > 0 && DiaryLeaves.repeatsHeading(day, leaf.from()) ? 10 : 0);
                assertTrue(height(day, leaf.from(), leaf.middle()) <= left || leaf.middle() == leaf.from() + 1, "left page runs over");
                int right = (i == 0 ? room.right() - (card && DiaryLeaves.repeatsHeading(day, leaf.middle()) ? 10 : 0) : room.rightLater())
                        - (leaf.last() && leaf.to() > leaf.middle() ? room.foot() : 0);
                assertTrue(leaf.to() == leaf.middle() || height(day, leaf.middle(), leaf.to()) <= right, "right page runs over");
                at = leaf.to();
            }
            assertEquals(entries, at);
        }
    }

    private static int height(List<Chunk> day, int from, int to) {
        int height = 0;
        for (int i = from; i < to; i++) height += (i == from ? 0 : LEAVES.gap(day.get(i))) + day.get(i).height();
        return height;
    }
}
