package com.alex.test.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Where a page says that a trouble was over for good (docs/features/village-life/2026-12-28-honest-diary.plan.md round 2):
 * a trouble may be over, come back, and be over again on one page. Plain Java. Entries are the page's, in order of time.
 */
final class DiaryEnd {

    private DiaryEnd() {}

    /** The index of the first {@code SORTED reason} after the page's last {@code WHY reason}; -1 when it was not over. */
    static int of(List<String> entries, String reason) {
        int end = -1;
        for (int i = 0; i < entries.size(); i++) {
            String[] part = entries.get(i).split("\t");
            if (part.length < 3 || !part[2].equals(reason)) continue;
            if (part[1].equals("WHY")) end = -1;
            else if (part[1].equals("SORTED") && end < 0) end = i;
        }
        return end;
    }

    /**
     * Who is still with the kidnappers where the page ends ({@code EVENT CAUGHT who name} without a later FREED, TAKEN or
     * DEATH of the same villager), by name; {@code nameOf} reads a name out of the book's text.
     */
    static List<String> held(List<String> entries, UnaryOperator<String> nameOf) {
        List<String> held = new ArrayList<>();
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length < 5 || !part[1].equals("EVENT")) continue;
            boolean caught = part[2].equals("CAUGHT");
            if (!caught && !part[2].equals("FREED") && !part[2].equals("TAKEN") && !part[2].equals("DEATH")) continue;
            String name = nameOf.apply(part[4]);
            held.removeIf(other -> same(other, name));
            if (caught) held.add(name);
        }
        return held;
    }

    /** Whether this page says how it ended for {@code name}, whom the kidnappers had already when it began. */
    static boolean isOver(List<String> entries, String name, UnaryOperator<String> nameOf) {
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length < 5 || !part[1].equals("EVENT")) continue;
            if ((part[2].equals("FREED") || part[2].equals("TAKEN") || part[2].equals("DEATH")) && same(nameOf.apply(part[4]), name)) return true;
        }
        return false;
    }

    /** "Farmer Kel" and "Kel" are one villager. */
    static boolean same(String a, String b) {
        return a.equals(b) || a.endsWith(" " + b) || b.endsWith(" " + a);
    }

    /**
     * From which entry on a villager without a bed has one: where it went to sleep, when it lay in a bed then; -1 when it
     * did not. What stands before that was written by somebody with no home to go to.
     */
    static int bedFrom(List<String> entries) {
        int end = of(entries, "NO_BED");
        for (int i = end; i >= 0; i--) {
            if (entries.get(i).contains("\tDO\tSLEEP")) return i;
        }
        return end;
    }
}
