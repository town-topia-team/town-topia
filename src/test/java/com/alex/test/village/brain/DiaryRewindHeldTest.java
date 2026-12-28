package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A trouble is dated back to when it began: that is no older save being opened, so nothing before it may go. */
class DiaryRewindHeldTest {

    @Test
    void aBackDatedTroubleTakesNothingWithIt() {
        List<String> book = List.of("5\t2000\tATE\tminecraft:bread", "5\t3000\tATE\tminecraft:apple",
                "5\t2100\tWHY\tNEEDS_HOE\t1\tHELD", "5\t4000\t" + DiaryRewind.KIND);
        assertEquals(book.subList(0, 3), DiaryRewind.lived(book));
    }

    @Test
    void anOldTroubleLineStillShowsThatTimeWentBack() {
        List<String> book = List.of("5\t2000\tATE\tminecraft:bread", "5\t3000\tATE\tminecraft:apple",
                "5\t2100\tWHY\tNEEDS_HOE\t1", "5\t4000\t" + DiaryRewind.KIND);
        assertEquals(List.of(book.get(0), book.get(2)), DiaryRewind.lived(book));
    }
}
