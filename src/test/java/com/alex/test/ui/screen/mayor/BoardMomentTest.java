package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.BoardMoment.Sound;
import com.alex.test.village.letters.BoardPath;
import com.alex.test.village.letters.Newcomer;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardMomentTest {

    private static final int ONE = BoardMoment.LINE_MS + BoardMoment.FLASH_MS;

    @Test
    void oneJob() {
        BoardMoment moment = new BoardMoment();
        moment.tell(List.of(Newcomer.BARD), List.of(Newcomer.BARD));
        assertEquals(List.of(), moment.takeSeen(), "closing now loses nothing");
        assertTrue(moment.isClosed(Newcomer.BARD, 0), "waits until the paths are looked at");
        assertEquals(Sound.NONE, moment.step(1000));
        assertEquals(List.of(Newcomer.BARD), moment.takeSeen());
        assertEquals(List.of(), moment.takeSeen());
        assertEquals(0.5F, moment.line(Newcomer.BARD, 1250), 0.01F);
        assertTrue(moment.isClosed(Newcomer.BARD, 1250));
        assertEquals(Sound.JOB, moment.step(1000 + BoardMoment.LINE_MS));
        assertEquals(Sound.NONE, moment.step(1001 + BoardMoment.LINE_MS), "rings once");
        assertEquals(1F, moment.white(Newcomer.BARD, 1000 + BoardMoment.LINE_MS), 0.01F);
        assertFalse(moment.isClosed(Newcomer.BARD, 1000 + BoardMoment.LINE_MS));
        moment.step(1000 + ONE);
        assertEquals(0F, moment.white(Newcomer.BARD, 1000 + ONE));
        assertEquals(-1F, moment.line(Newcomer.BARD, 1000 + ONE));
        // The numbers come again every two seconds: nothing plays twice.
        moment.tell(List.of(Newcomer.BARD), List.of(Newcomer.BARD));
        moment.step(1000 + ONE + 1);
        assertFalse(moment.isClosed(Newcomer.BARD, 1000 + ONE + 1));
    }

    @Test
    void theLastOfAPathWinsItsBanner() {
        BoardMoment moment = new BoardMoment();
        List<Newcomer> land = BoardPath.LAND.people();
        moment.tell(List.of(Newcomer.DRUID, Newcomer.BUTCHER), land);
        moment.step(0);
        assertEquals(0F, moment.line(Newcomer.BUTCHER, 0), "in the path's order");
        assertTrue(moment.isClosed(BoardPath.LAND, 0));
        assertFalse(moment.isClosed(BoardPath.LIFE, 0));
        assertEquals(Sound.JOB, moment.step(BoardMoment.LINE_MS));
        moment.step(ONE);
        assertEquals(0F, moment.line(Newcomer.DRUID, ONE));
        assertTrue(moment.isClosed(BoardPath.LAND, ONE));
        assertEquals(Sound.JOB, moment.step(ONE + BoardMoment.LINE_MS));
        assertEquals(Sound.PATH, moment.step(2 * ONE));
        assertFalse(moment.isClosed(BoardPath.LAND, 2 * ONE));
        assertEquals(1F, moment.white(BoardPath.LAND, 2 * ONE), 0.01F);
        assertEquals(Sound.NONE, moment.step(2 * ONE + BoardMoment.BANNER_MS));
        assertEquals(0F, moment.white(BoardPath.LAND, 2 * ONE + BoardMoment.BANNER_MS));
    }

    @Test
    void threeAtMostAndAClickEndsIt() {
        BoardMoment moment = new BoardMoment();
        List<Newcomer> all = Arrays.asList(Newcomer.values());
        moment.tell(all, all);
        assertEquals(all.size() - BoardMoment.MOST, moment.takeSeen().size(), "the others are simply open");
        assertEquals(BoardMoment.MOST, all.stream().filter(who -> moment.isClosed(who, 0)).count());
        moment.step(0);
        moment.skip();
        assertEquals(BoardMoment.MOST, moment.takeSeen().size());
        for (Newcomer who : all) assertFalse(moment.isClosed(who, 1));
        for (BoardPath path : BoardPath.values()) assertFalse(moment.isClosed(path, 1));
        assertEquals(Sound.NONE, moment.step(10_000));
    }
}
