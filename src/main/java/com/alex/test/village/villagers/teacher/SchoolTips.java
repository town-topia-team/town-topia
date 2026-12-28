package com.alex.test.village.villagers.teacher;

import java.util.ArrayList;
import java.util.List;

/**
 * What would help the children of a school learn more, for the School window (12-28). By {@link TeacherBalance}'s own
 * numbers, so a tip never promises something lessons do not do. No Minecraft types.
 */
public final class SchoolTips {

    /** What helps most first. */
    public enum Kind {
        /** Children without a place stand at the back and learn less. */
        PLACES,
        /** The class is too big for one teacher: a lectern stands free, so only the teacher is missing. */
        TEACHER,
        /** The same, and the lectern is missing too. */
        LECTERN,
        SHELVES
    }

    /** {@code count}: the children it is about; for SHELVES how many more shelves count. */
    public record Tip(Kind kind, int count) {}

    private SchoolTips() {}

    /**
     * @param children how many go to this school
     * @param biggest  how many are in its biggest class for its teacher, {@code size} how many that teacher teaches at full pace
     */
    public static List<Tip> of(int children, int desks, int standing, int lecterns, int teachers, int biggest, int size, int shelves) {
        List<Tip> tips = new ArrayList<>();
        int unplaced = children - desks - standing;
        if (unplaced > 0) tips.add(new Tip(Kind.PLACES, unplaced));
        if (teachers > 0 && biggest > size) tips.add(new Tip(lecterns > teachers ? Kind.TEACHER : Kind.LECTERN, biggest));
        if (shelves < TeacherBalance.MAX_SHELVES) tips.add(new Tip(Kind.SHELVES, TeacherBalance.MAX_SHELVES - shelves));
        return List.copyOf(tips);
    }
}
