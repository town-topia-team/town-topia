package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CurseRulesTest {

    @Test
    void aCureNeedsWeaknessAndTheAppleAndTwoMinutes() {
        CurseRules.State one = new CurseRules.State();
        assertFalse(one.apple(true), "not cursed");
        assertTrue(one.curse());
        assertFalse(one.curse(), "twice is once");
        assertFalse(one.apple(false), "not weakened");
        assertTrue(one.apple(true));
        assertFalse(one.apple(true), "a second apple is not eaten");
        for (int i = 1; i < CurseRules.CURE_TICKS; i++) assertFalse(one.tick());
        assertTrue(one.isCursed());
        assertTrue(one.tick());
        assertFalse(one.isCursed());
        assertTrue(one.hasStreak());
        assertFalse(one.tick(), "only once");
    }

    @Test
    void theCuredAreSafeFromExactlyTheNextRaid() {
        CurseRules.State one = cured();
        assertFalse(one.curse());
        one.raidOver(true);
        assertFalse(one.curse(), "the raid it was cured in is not the next one");
        one.raidOver(false);
        assertTrue(one.curse());
        assertTrue(one.hasStreak());
    }

    @Test
    void stateComesBackFromTheSave() {
        CurseRules.State one = new CurseRules.State();
        assertTrue(CurseRules.State.load(one.save()).isPlain());
        one.curse();
        one.apple(true);
        for (int i = 0; i < 1000; i++) one.tick();
        CurseRules.State back = CurseRules.State.load(one.save());
        assertEquals(CurseRules.CURE_TICKS - 1000, back.cureLeft());
        assertArrayEquals(one.save(), back.save());
        assertTrue(CurseRules.State.load(null).isPlain());
        assertTrue(CurseRules.State.load(new int[]{1}).isPlain());
        assertFalse(CurseRules.State.load(new int[]{0, 500, 0, 0}).isCuring(), "nobody healthy is cured");
    }

    @Test
    void whoAndHowMany() {
        assertTrue(CurseRules.mayBeCursed(false, true, false, 0));
        assertFalse(CurseRules.mayBeCursed(true, true, false, 0));
        assertFalse(CurseRules.mayBeCursed(false, false, false, 0));
        assertFalse(CurseRules.mayBeCursed(false, true, true, 0));
        assertFalse(CurseRules.mayBeCursed(false, true, false, 1));
        assertEquals(1, CurseRules.stepWith(4, 5, 3));
        assertEquals(4, CurseRules.stepWith(4, 6, 3));
        assertEquals(4, CurseRules.stepWith(4, 5, 0));
        assertEquals(8, CurseRules.voices(20));
    }

    @Test
    void tenMarchAndTheRestWait() {
        HeldList list = new HeldList();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            ids.add(new UUID(1, i));
            list.take(ids.get(i), new UUID(2, i), "Mia of the Hill " + i, i);
        }
        List<HeldList.Held> first = list.next();
        assertEquals(10, first.size());
        assertEquals(ids.get(0), first.get(0).who, "longest held first");
        for (HeldList.Held one : first) list.marches(one.who);
        assertTrue(list.next().isEmpty());
        assertFalse(list.isAway(ids.get(0)));
        assertTrue(list.isAway(ids.get(13)));
        assertEquals(10, list.won().size());
        assertEquals(4, list.next().size());
    }

    @Test
    void theListComesBackFromTheSave() {
        HeldList list = new HeldList();
        list.take(new UUID(1, 1), new UUID(2, 1), "Bram Oak Hill", -77L);
        list.take(new UUID(1, 2), new UUID(2, 2), "", 5L);
        list.marches(new UUID(1, 2));
        HeldList back = HeldList.load(list.save());
        assertEquals(list.save(), back.save());
        assertEquals("Bram Oak Hill", back.get(new UUID(1, 1)).name());
        assertEquals(-77L, back.get(new UUID(1, 1)).waits());
        List<String> broken = new ArrayList<>(list.save());
        broken.add("rubbish");
        broken.add("a b c d e");
        assertEquals(2, HeldList.load(broken).size());
    }

    /** Whatever happens in whatever order: everybody is at home, away or marching, never two of these, never none. */
    @Test
    void nobodyIsLostOrDoubled() {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed);
            HeldList list = new HeldList();
            Set<UUID> home = new HashSet<>(), gone = new HashSet<>();
            for (int i = 0; i < 30; i++) home.add(new UUID(9, i));
            for (int step = 0; step < 200; step++) {
                UUID any = new UUID(9, random.nextInt(30));
                switch (random.nextInt(5)) {
                    case 0 -> { if (home.remove(any) | gone.contains(any)) { list.take(any, any, "x", step); gone.add(any); } }
                    case 1 -> { for (HeldList.Held one : list.next()) list.marches(one.who); }
                    case 2 -> { for (HeldList.Held one : list.won()) { assertTrue(gone.remove(one.who)); home.add(one.who); } }
                    case 3 -> { if (list.free(any)) { assertTrue(gone.remove(any)); home.add(any); } }
                    default -> list = HeldList.load(list.save());
                }
                assertEquals(gone.size(), list.size());
                assertEquals(30, home.size() + gone.size());
                for (UUID id : home) assertFalse(list.holds(id) || list.isAway(id));
                int up = 0;
                for (HeldList.Held one : list.all()) if (one.marches()) up++;
                assertTrue(up <= CurseRules.MARCH_MOST);
            }
        }
    }

    private static CurseRules.State cured() {
        CurseRules.State one = new CurseRules.State();
        one.curse();
        one.apple(true);
        while (!one.tick()) assertTrue(one.isCursed());
        return one;
    }
}
