package com.alex.test.village.villagers.teacher;

import com.alex.test.village.villagers.teacher.SchoolTips.Kind;
import com.alex.test.village.villagers.teacher.SchoolTips.Tip;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SchoolTipsTest {

    private static final int ALL = TeacherBalance.MAX_SHELVES;

    @Test void nothingToSayWhenEverybodyHasAPlace() {
        assertEquals(List.of(), SchoolTips.of(6, 4, 2, 1, 1, 6, 8, ALL));
    }

    @Test void childrenWithoutAPlaceComeFirst() {
        assertEquals(List.of(new Tip(Kind.PLACES, 3), new Tip(Kind.SHELVES, ALL - 1)),
                SchoolTips.of(7, 2, 2, 1, 1, 7, 8, 1));
    }

    @Test void aFullClassAsksForTheTeacherOnlyWhenALecternIsFree() {
        assertEquals(List.of(new Tip(Kind.TEACHER, 9)), SchoolTips.of(9, 12, 0, 2, 1, 9, 8, ALL));
        assertEquals(List.of(new Tip(Kind.LECTERN, 9)), SchoolTips.of(9, 12, 0, 1, 1, 9, 8, ALL));
    }

    @Test void moreShelvesThanCountAreNoTip() {
        assertEquals(List.of(), SchoolTips.of(0, 0, 0, 1, 0, 0, 0, ALL + 5));
    }
}
