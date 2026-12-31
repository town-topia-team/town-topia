package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.BoardPeople.Look;
import com.alex.test.ui.screen.mayor.BoardPeople.Standing;
import com.alex.test.village.letters.Newcomer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoardPeopleTest {

    /** o open, m met, l letter, i invited, c coming, h here. */
    private static Standing one(Newcomer who, String is, int done, int wishes) {
        return new Standing(who, is.contains("o"), is.contains("m"), is.contains("l"), is.contains("i"), is.contains("c"), is.contains("h"), done, wishes);
    }

    private static List<Standing> village(Standing... some) {
        List<Standing> all = new ArrayList<>();
        for (Newcomer who : Newcomer.values()) all.add(one(who, "", 0, 3));
        for (Standing each : some) all.set(each.who().ordinal(), each);
        return all;
    }

    @Test
    void looks() {
        assertEquals(Look.OPEN, one(Newcomer.BARD, "om", 0, 3).look());
        assertEquals(Look.OPEN, one(Newcomer.BARD, "oi", 0, 3).look());
        assertEquals(Look.INVITED, one(Newcomer.BARD, "li", 0, 3).look());
        assertEquals(Look.INVITED, one(Newcomer.BARD, "h", 0, 3).look());
        assertEquals(Look.WROTE, one(Newcomer.BARD, "l", 0, 3).look());
        assertEquals(Look.UNKNOWN, one(Newcomer.BARD, "", 3, 3).look());
        // Paid, never seen: open and still a shape, with nothing to wait for.
        assertTrue(one(Newcomer.BARD, "o", 0, 3).isShape());
        assertFalse(one(Newcomer.BARD, "o", 0, 3).isWaiting());
        assertFalse(one(Newcomer.BARD, "oi", 0, 3).isShape());
    }

    @Test
    void opensWithWhoeverIsClosest() {
        assertEquals(Newcomer.BARD, BoardPeople.first(village(one(Newcomer.BARD, "l", 2, 3), one(Newcomer.CLERIC, "l", 1, 2))));
        // The same share: the invited one.
        assertEquals(Newcomer.MAGE, BoardPeople.first(village(one(Newcomer.BARD, "l", 1, 2), one(Newcomer.MAGE, "i", 2, 4))));
        // Everything there and not invited: one click is all that is missing.
        assertEquals(Newcomer.CLERIC, BoardPeople.first(village(one(Newcomer.BARD, "l", 2, 3), one(Newcomer.CLERIC, "l", 2, 2))));
        // Everything there and invited: nothing to do for them, the other one first.
        assertEquals(Newcomer.BARD, BoardPeople.first(village(one(Newcomer.BARD, "l", 0, 3), one(Newcomer.CLERIC, "ic", 2, 2))));
        assertEquals(Newcomer.CLERIC, BoardPeople.first(village(one(Newcomer.CLERIC, "ic", 2, 2))));
    }

    @Test
    void opensWithSomebodyInEveryVillage() {
        assertEquals(Newcomer.RANCHER, BoardPeople.first(village()));
        assertEquals(Newcomer.BUTCHER, BoardPeople.first(village(one(Newcomer.RANCHER, "om", 2, 2))));
        List<Standing> all = new ArrayList<>();
        for (Newcomer who : Newcomer.values()) all.add(one(who, who == Newcomer.DRUID ? "o" : "om", 0, 3));
        assertEquals(Newcomer.DRUID, BoardPeople.first(all));
        all.set(Newcomer.DRUID.ordinal(), one(Newcomer.DRUID, "om", 0, 3));
        assertEquals(Newcomer.RANCHER, BoardPeople.first(all));
    }
}
