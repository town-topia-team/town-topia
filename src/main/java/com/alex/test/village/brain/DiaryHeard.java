package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.List;

/**
 * News that came while a villager slept (honest diary round 4,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md): it hears them when it wakes, and writes them down then.
 * Plain Java. A piece of news is {@code CODE TAB who TAB names...}, as in the book's {@code EVENT} line.
 */
final class DiaryHeard {

    /** So many pieces of news at most in one morning; the oldest go first. */
    static final int MOST = 8;

    private DiaryHeard() {}

    /**
     * What waits for its morning once {@code news} came on top. How a kidnapping ended takes the place of its beginning:
     * who hears both at once has nothing left to hope for or to be afraid of.
     */
    static List<String> with(List<String> waiting, String news) {
        List<String> now = new ArrayList<>(waiting);
        String code = part(news, 0);
        if (code.equals("FREED") || code.equals("TAKEN") || code.equals("DEATH")) {
            now.removeIf(old -> part(old, 0).equals("CAUGHT") && part(old, 2).equals(part(news, 2)));
        }
        if (!now.contains(news)) now.add(news);
        while (now.size() > MOST) now.remove(0);
        return now;
    }

    private static String part(String news, int index) {
        String[] parts = news.split("\t", -1);
        return index < parts.length ? parts[index] : "";
    }
}
