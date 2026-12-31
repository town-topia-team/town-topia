package com.alex.test.ui.screen.mayor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** Who comes first on the Village Board's Hire page, and which of their jobs. No Minecraft: unit tested. */
final class BoardGuests {

    private BoardGuests() {}

    /** A job by its Profession name. */
    record Knows(String job, int level) {}

    /** Somebody on the page: their place in what the server sent, and what they know. */
    record Who(int index, boolean own, List<Knows> knows) {}

    /** What a poster asks for before all else, then what they are best at. */
    static List<Knows> jobs(List<Knows> knows, Collection<String> wanted) {
        List<Knows> out = new ArrayList<>(knows);
        out.sort(Comparator.comparing((Knows one) -> !wanted.contains(one.job)).thenComparing(one -> -one.level));
        return out;
    }

    static boolean isWanted(Who who, Collection<String> wanted) { return who.knows.stream().anyMatch(one -> wanted.contains(one.job)); }

    /** Nomads a poster asks for, the other nomads, then the village's own; the best first. Equal ones stay as they came. */
    static List<Integer> order(List<Who> people, Collection<String> wanted) {
        List<Who> out = new ArrayList<>(people);
        out.sort(Comparator.comparing(Who::own).thenComparing(who -> !isWanted(who, wanted))
                .thenComparing(who -> who.knows.isEmpty() ? 0 : -jobs(who.knows, wanted).get(0).level));
        return out.stream().map(Who::index).toList();
    }

    /** How many of them know the job, the village's own too. */
    static int count(List<Who> people, String job) {
        return (int) people.stream().filter(who -> who.knows.stream().anyMatch(one -> one.job.equals(job))).count();
    }

    /** The best at a job; -1 when nobody knows it. */
    static int best(List<Who> people, String job) {
        int best = -1, level = 0;
        for (Who who : people) {
            for (Knows one : who.knows) {
                if (!one.job.equals(job) || one.level <= level) continue;
                best = who.index;
                level = one.level;
            }
        }
        return best;
    }

    static int pages(int people) { return Math.max(1, Math.ceilDiv(people, BoardLayout.CARDS)); }
}
