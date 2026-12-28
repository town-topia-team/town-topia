package com.alex.test.village.brain;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a villager remembers of earlier days while it writes a page (diary characters round 7,
 * docs/features/village-life/2026-12-21-diary-characters.plan.md): somebody close it lost a week ago, its best haul so far, a week since the raid, the
 * first rain in a while, a friend it has not talked with for days, the same food day after day, a round number of
 * pages. Worked out from the villager's own book when a page is read, on the diary file thread; nothing is written.
 * At most one a page, and only when the book really says so. Plain Java, no Minecraft classes.
 */
final class DiaryPast {

    /** A record needs a haul worth a line, and this many earlier days with the same thing to compare with. */
    private static final int BEST_COUNT = 32, BEST_EARLIER_DAYS = 5;
    private static final int RAID_DAYS = 7, GRIEF_DAYS = 7, DRY_DAYS = 5;
    /** Every so many pages the villager notices how full its book is. */
    private static final int ROUND_PAGES = 50;
    /** A book this big may have lost its oldest pages ({@code DiaryBook.trim}): no page count and no "best ever" then. */
    static final long WHOLE_BOOK = 780_000L;
    /** Chats with a friend older than this no longer make it miss them. */
    private static final int FRIEND_MEMORY = 30;

    private DiaryPast() {}

    /**
     * The one memory for {@code day}'s page, as a book entry without its day ({@code 0 PAST kind args...}), or null.
     * {@code lines} are the whole book's: {@code day TAB ticks TAB KIND TAB args}.
     */
    @Nullable
    static String of(List<String> lines, long day) {
        TreeMap<Long, List<String>> pages = new TreeMap<>();
        long size = 0;
        for (String line : lines) {
            size += line.length() + 1;
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            long page;
            try {
                page = Long.parseLong(line.substring(0, tab));
            } catch (NumberFormatException broken) {
                continue;
            }
            // Every line counts: several full stacks put away at once are equal lines (a day played twice is out already,
            // DiaryRewind).
            if (page <= day) pages.computeIfAbsent(page, p -> new ArrayList<>()).add(line.substring(tab + 1));
        }
        List<String> today = pages.get(day);
        if (today == null) return null;
        String said = grief(pages, day);
        if (said == null) said = raid(pages, day);
        if (said == null && size < WHOLE_BOOK && pages.size() % ROUND_PAGES == 0) said = "PAGE\t" + pages.size();
        if (said == null) said = missed(pages, day);
        if (said == null) said = rain(pages, day);
        if (said == null && size < WHOLE_BOOK) said = best(pages, day);
        if (said == null) said = food(pages, day);
        return said == null ? null : "0\tPAST\t" + said;
    }

    /**
     * Exactly a week since a friend, or somebody of its house or family, died ({@code GRIEF name}) or was carried off for good
     * ({@code GONE name}); the name as component JSON, as the book has it (honest diary round 4).
     */
    @Nullable
    private static String grief(TreeMap<Long, List<String>> pages, long day) {
        List<String> then = pages.get(day - GRIEF_DAYS);
        if (then == null || !livedThrough(pages, day - GRIEF_DAYS, day)) return null;
        String friend = null;
        for (String entry : then) {
            String[] part = entry.split("\t");
            if (part.length < 5 || !part[1].equals("EVENT") || !part[2].equals("DEATH") && !part[2].equals("TAKEN")) continue;
            String kind = part[2].equals("DEATH") ? "GRIEF\t" : "GONE\t";
            if (part[3].equals("CHILD") || part[3].equals("PARENT") || part[3].equals("HOUSEMATE")) return kind + part[4] + "\t" + GRIEF_DAYS;
            if (friend != null || !part[3].equals("-")) continue;
            for (String name : friendsBefore(pages, day - GRIEF_DAYS)) {
                if (names(part[4], name)) friend = kind + '"' + name.replace("\\", "\\\\").replace("\"", "\\\"") + '"' + "\t" + GRIEF_DAYS;
            }
        }
        return friend;
    }

    /** Whoever it called a friend in the weeks up to {@code day}. */
    private static Set<String> friendsBefore(TreeMap<Long, List<String>> pages, long day) {
        Set<String> friends = new HashSet<>();
        for (List<String> page : pages.subMap(day - FRIEND_MEMORY, true, day, true).values()) {
            for (String entry : page) {
                String[] part = entry.split("\t");
                if (part.length > 3 && part[1].equals("TALKED") && part[3].equals("FRIEND") && !part[2].isBlank()) friends.add(part[2]);
            }
        }
        return friends;
    }

    /** Whether {@code text} ("Farmer Kel Ashford") is about {@code name}, and not about somebody whose name ends with it. */
    static boolean isAbout(String text, @Nullable String name, List<String> everybody) {
        if (name == null || name.isBlank() || !names(text, name)) return false;
        for (String other : everybody) if (other.length() > name.length() && names(text, other)) return false;
        return true;
    }

    /** Whether a name in {@code text} (plain, or as JSON) is {@code name} or ends with it ("Farmer Al"): "Al" is not in "Alder" or "Al Reed". */
    static boolean names(String text, String name) {
        for (int at = text.indexOf(name); at >= 0; at = text.indexOf(name, at + 1)) {
            int end = at + name.length();
            if ((at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1)))
                    && (end == text.length() || text.charAt(end) == '"')) return true;
        }
        return false;
    }

    /** Exactly a week since the raiders came, and none since. How it ended may stand a page later: that is not a new raid. */
    @Nullable
    private static String raid(TreeMap<Long, List<String>> pages, long day) {
        Long came = null;
        for (var page : pages.entrySet()) {
            for (String entry : page.getValue()) {
                String[] part = entry.split("\t");
                if (part.length < 3 || !part[1].equals("EVENT") || !part[2].startsWith("RAID")) continue;
                if (part[2].equals("RAID")) came = page.getKey();
                // The end of a raid whose coming it did not notice: when that was, it cannot say.
                else if (came != null && page.getKey() > came + 1) came = null;
            }
        }
        return came != null && day - came == RAID_DAYS && livedThrough(pages, came, day) ? "RAID\t" + RAID_DAYS : null;
    }

    /** Rain today, and none it noticed for days. */
    @Nullable
    private static String rain(TreeMap<Long, List<String>> pages, long day) {
        if (!rained(pages.get(day))) return null;
        for (long page : pages.headMap(day, false).descendingKeySet()) {
            if (!rained(pages.get(page))) continue;
            long days = day - page;
            return days >= DRY_DAYS && livedThrough(pages, page, day) ? "RAIN\t" + days : null;
        }
        return null;
    }

    private static boolean rained(List<String> entries) {
        for (String entry : entries) if (entry.endsWith("\tFELT\tRAIN") || entry.endsWith("\tFELT\tSTORM")) return true;
        return false;
    }

    /** A friend it last talked with 5 or 10 days ago; nobody who died or was carried off since. */
    @Nullable
    private static String missed(TreeMap<Long, List<String>> pages, long day) {
        Map<String, Long> last = new HashMap<>();
        Map<String, Integer> chats = new HashMap<>();
        Set<String> friends = new HashSet<>();
        StringBuilder gone = new StringBuilder();
        for (var page : pages.tailMap(day - FRIEND_MEMORY).entrySet()) {
            for (String entry : page.getValue()) {
                if (entry.contains("\tEVENT\tDEATH\t") || entry.contains("\tEVENT\tTAKEN\t")) gone.append(entry).append('\n');
                String[] part = entry.split("\t");
                if (part.length < 3 || !part[1].equals("TALKED") || part[2].isBlank()) continue;
                last.put(part[2], page.getKey());
                chats.merge(part[2], 1, Integer::sum);
                if (part.length > 3 && part[3].equals("FRIEND")) friends.add(part[2]);
            }
        }
        String missed = null;
        for (String name : friends) {
            long days = day - last.get(name);
            if (days != 5 && days != 10 || gone.indexOf(name) >= 0 || !livedThrough(pages, last.get(name), day)) continue;
            // The one it talked with most; the name decides between equals, so the page always says the same.
            if (missed == null || chats.get(name) > chats.get(missed)
                    || chats.get(name).equals(chats.get(missed)) && name.compareTo(missed) < 0) missed = name;
        }
        return missed == null ? null : "MISSED\t" + missed + "\t" + (day - last.get(missed));
    }

    /** More of one thing brought to storage than on any day before. */
    @Nullable
    private static String best(TreeMap<Long, List<String>> pages, long day) {
        Map<String, Integer> most = new HashMap<>(), days = new HashMap<>();
        for (List<String> page : pages.headMap(day).values()) {
            hauls(page).forEach((item, count) -> {
                most.merge(item, count, Math::max);
                days.merge(item, 1, Integer::sum);
            });
        }
        String best = null;
        int bestCount = 0;
        for (var haul : hauls(pages.get(day)).entrySet()) {
            String item = haul.getKey();
            int count = haul.getValue();
            if (count < BEST_COUNT || days.getOrDefault(item, 0) < BEST_EARLIER_DAYS || count <= most.get(item)) continue;
            if (count > bestCount || count == bestCount && item.compareTo(best) < 0) {
                best = item;
                bestCount = count;
            }
        }
        return best == null ? null : "BEST\t" + best + "\t" + bestCount;
    }

    private static Map<String, Integer> hauls(List<String> entries) {
        Map<String, Integer> hauls = new HashMap<>();
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length < 4 || !part[1].equals("BANK")) continue;
            try {
                hauls.merge(part[2], Integer.parseInt(part[3]), Integer::sum);
            } catch (NumberFormatException broken) {
                // A line this version cannot read says nothing about the haul.
            }
        }
        return hauls;
    }

    /** Nothing but one food, the third or the seventh day in a row. */
    @Nullable
    private static String food(TreeMap<Long, List<String>> pages, long day) {
        String food = onlyFood(pages.get(day));
        if (food == null) return null;
        int days = 1;
        while (pages.containsKey(day - days) && food.equals(onlyFood(pages.get(day - days)))) days++;
        return days == 3 || days == 7 ? "FOOD\t" + food + "\t" + days : null;
    }

    @Nullable
    private static String onlyFood(List<String> entries) {
        String only = null;
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length < 3 || !part[1].equals("ATE")) continue;
            if (only != null && !only.equals(part[2])) return null;
            only = part[2];
        }
        return only;
    }

    /** Whether it wrote on most days between: a villager that was away cannot say what did not happen. */
    private static boolean livedThrough(TreeMap<Long, List<String>> pages, long from, long to) {
        return pages.subMap(from, false, to, false).size() * 3L >= (to - from - 1) * 2L;
    }
}
