package com.alex.test.village.raid;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrophyFameTest {

    @Test
    void hangingAddsTwoAndTakingDownRemovesIt() {
        TrophyFame trophies = new TrophyFame();
        TrophyFame.Change hung = trophies.update(List.of(RaidFaction.HORDE));
        assertEquals(EnumSet.of(RaidFaction.HORDE), hung.added());
        assertEquals(2, trophies.bonus());
        TrophyFame.Change gone = trophies.update(List.of());
        assertEquals(EnumSet.of(RaidFaction.HORDE), gone.removed());
        assertEquals(0, trophies.bonus());
    }

    @Test
    void hangFadeTakeDownRehangGainsNothing() {
        TrophyFame trophies = new TrophyFame();
        int fame = 10;
        trophies.update(List.of(RaidFaction.WARBAND));
        assertEquals(12, RaidMath.totalFame(fame, trophies.bonus()));

        fame = RaidMath.fade(fame, 6);                     // fading takes raid fame only
        assertEquals(4, fame);
        assertEquals(6, RaidMath.totalFame(fame, trophies.bonus()));

        trophies.update(List.of());                        // taken down: its 2 goes
        assertEquals(4, RaidMath.totalFame(fame, trophies.bonus()));
        trophies.update(List.of(RaidFaction.WARBAND));     // hung again: back where it was, no more
        assertEquals(6, RaidMath.totalFame(fame, trophies.bonus()));

        for (int i = 0; i < 5; i++) {
            trophies.update(List.of());
            trophies.update(List.of(RaidFaction.WARBAND));
        }
        assertEquals(6, RaidMath.totalFame(fame, trophies.bonus()));
    }

    @Test
    void trophyBonusNeverFades() {
        TrophyFame trophies = new TrophyFame();
        trophies.update(List.of(RaidFaction.WARBAND, RaidFaction.RIDERS));
        int fame = RaidMath.fade(3, 50);
        assertEquals(0, fame);
        assertEquals(4, RaidMath.totalFame(fame, trophies.bonus()));
    }

    @Test
    void twoOfTheSameKindCountOnce() {
        TrophyFame trophies = new TrophyFame();
        trophies.update(List.of(RaidFaction.HORDE, RaidFaction.HORDE));
        assertEquals(2, trophies.bonus());
        TrophyFame.Change oneLeft = trophies.update(List.of(RaidFaction.HORDE));
        assertTrue(oneLeft.none());                        // one of two taken down: the kind still hangs
        assertEquals(2, trophies.bonus());
    }

    @Test
    void cappedAtTen() {
        TrophyFame trophies = new TrophyFame();
        trophies.update(EnumSet.allOf(RaidFaction.class));
        assertEquals(10, trophies.bonus());
        assertEquals(10, TrophyFame.bonusFor(6));
        assertEquals(10, TrophyFame.bonusFor(100));
        assertEquals(0, TrophyFame.bonusFor(0));
    }

    @Test
    void totalNeverPassesTheFameCap() {
        assertEquals(RaidMath.MAX_FAME, RaidMath.totalFame(RaidMath.MAX_FAME, 10));
        assertEquals(RaidMath.MAX_FAME, RaidMath.totalFame(95, 10));
        assertEquals(10, RaidMath.totalFame(0, 10));
    }

    @Test
    void loadedKindsCountAsHanging() {
        TrophyFame trophies = new TrophyFame();
        trophies.set(Set.of(RaidFaction.KIDNAPPERS, RaidFaction.CHALLENGE));
        assertEquals(4, trophies.bonus());
        TrophyFame.Change change = trophies.update(List.of(RaidFaction.KIDNAPPERS));
        assertEquals(EnumSet.of(RaidFaction.CHALLENGE), change.removed());
        assertTrue(change.added().isEmpty());
        assertEquals(2, trophies.bonus());
    }
}
