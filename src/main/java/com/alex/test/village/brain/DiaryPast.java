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
 * docs/features/village-life/2026-12-21-diary-characters.plan.md): somebody close it lost in the last days (diary polish round 3) or a week ago, its best
 * haul so far, a week since the raid, the
 * first rain in a while, a friend it has not talked with for days, the same food day after day, a round number of
 * pages, every seventh page the week before it (diary polish round 7). Worked out from the villager's own book when a page is read, on the diary file thread; nothing is written.
 * At most one a page, and only when the book really says so. Plain Java, no Minecraft classes.
 */
final class DiaryPast {

    /** A record needs a haul worth a line, and this many earlier days with the same thing to compare with. */
    private static final int BEST_COUNT = 32, BEST_EARLIER_DAYS = 5;
    private static final int RAID_DAYS = 7, GRIEF_DAYS = 7, DRY_DAYS = 5;
    /** So many pages after a loss are quiet ones (diary polish round 3). */
    private static final int QUIET_DAYS = 3;
    /** The kidnappers leave at the first sunrise: when the news comes this soon on the next page, that page need not say that they still have somebody. */
    private static final long NEWS_AT_ONCE = 1_000L;
    /** What somebody close is to the writer ({@link DiaryFamily#closeness}), the closest first. */
    private static final List<String> CLOSE = List.of(DiaryFamily.CHILD, DiaryFamily.PARENT, DiaryFamily.HOUSEMATE, DiaryFamily.FRIEND);
    /** Every so many pages the villager notices how full its book is. */
    private static final int ROUND_PAGES = 50;
    /** So many pages are a week, and what a week must hold to be worth a word: a haul, new names, days with one friend, evenings at one place. */
    private static final int WEEK = 7, WEEK_HAUL = 64, WEEK_MET = 3, WEEK_FRIEND = 3, WEEK_EVENINGS = 3;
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
        // Pages from before books said it: the earliest job the whole book knows, as on the page itself.
        String firstJob = HaulRules.firstJob(lines, 2);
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
        String said = quiet(pages, day);
        if (said == null) said = grief(pages, day);
        if (said == null) said = raid(pages, day);
        if (said == null && size < WHOLE_BOOK && pages.size() % ROUND_PAGES == 0) said = "PAGE\t" + pages.size();
        // Before whatever can begin or end in the course of the day: it stands at waking, and must not vanish by noon.
        if (said == null && size < WHOLE_BOOK) said = week(pages, day, firstJob);
        if (said == null) said = missed(pages, day);
        if (said == null) said = rain(pages, day);
        if (said == null && size < WHOLE_BOOK) said = best(pages, day, firstJob);
        if (said == null) said = food(pages, day);
        return said == null ? null : "0\tPAST\t" + said;
    }

    /**
     * Every seventh page it looks back over the seven before it, one for every day: the friend it talked with on most of them,
     * the thing it put away most of, how many people it talked with for the first time, or where it spent its evenings; those
     * there are take turns, and now and then it only looks ({@code WEEK FRIEND name pages / HAUL item count / MET people /
     * EVENING plan evenings / PAGES}).
     */
    @Nullable
    private static String week(TreeMap<Long, List<String>> pages, long day, String firstJob) {
        Map<Long, List<String>> week = pages.subMap(day - WEEK, day);
        if (pages.size() % WEEK != 1 || week.size() < WEEK) return null;
        Map<String, Integer> hauls = new TreeMap<>(), friends = new TreeMap<>(), evenings = new TreeMap<>();
        Set<String> met = new HashSet<>(), gone = new HashSet<>();
        for (List<String> page : week.values()) {
            hauls(page, firstJob).forEach((item, count) -> hauls.merge(item, count, Integer::sum));
            Set<String> today = new HashSet<>();
            String place = null;
            for (String entry : page) {
                String[] part = entry.split("\t");
                if (part.length > 4 && part[1].equals("EVENT") && (part[2].equals("DEATH") || part[2].equals("TAKEN") || part[2].equals("CAUGHT"))) gone.add(part[4]);
                if (part.length > 2 && part[1].equals("THERE")) place = part[2];
                if (part.length < 3 || !part[1].equals("TALKED") || part[2].isBlank()) continue;
                today.add(part[2]);
                if (part.length > 3 && part[3].equals("NEW")) met.add(part[2]);
            }
            for (String name : today) friends.merge(name, 1, Integer::sum);
            if (place != null) evenings.merge(place, 1, Integer::sum);
        }
        // Nobody who died, or whom the kidnappers took: that is no line for a look back.
        friends.keySet().removeIf(name -> gone.stream().anyMatch(text -> names(text, name)));
        evenings.keySet().retainAll(Set.of("TAVERN", "LIBRARY"));
        List<String> worth = new ArrayList<>();
        String friend = most(friends), item = most(hauls), place = most(evenings);
        if (friend != null && friends.get(friend) >= WEEK_FRIEND) worth.add("FRIEND\t" + friend + "\t" + friends.get(friend));
        if (item != null && hauls.get(item) >= WEEK_HAUL) worth.add("HAUL\t" + item + "\t" + hauls.get(item));
        if (met.size() >= WEEK_MET) worth.add("MET\t" + met.size());
        if (place != null && evenings.get(place) >= WEEK_EVENINGS) worth.add("EVENING\t" + place + "\t" + evenings.get(place));
        worth.add("PAGES");
        return "WEEK\t" + worth.get(pages.size() / WEEK % worth.size());
    }

    /** What there is most of; the name decides between equals, so the page always says the same. */
    @Nullable
    private static String most(Map<String, Integer> counts) {
        String most = null;
        for (var one : counts.entrySet()) if (most == null || one.getValue() > counts.get(most)) most = one.getKey();
        return most;
    }

    /** News about somebody close: what they are to the writer, the name as component JSON, and the news ({@code DEATH ..}). */
    private record Close(String who, String name, String news) {
        /** 0 is the closest. */
        int rank() { return CLOSE.indexOf(who); }

        /** Whether another line's name text is about the same villager. */
        boolean isIn(String text) {
            String plain = name.startsWith("\"") && name.endsWith("\"") && name.length() > 2
                    ? name.substring(1, name.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\") : name;
            return text.equals(name) || names(text, plain);
        }
    }

    /** Whether {@code who} of a news line is somebody close. */
    static boolean isClose(String who) {
        return CLOSE.contains(who);
    }

    /** {@code entry} of {@code page} as news of this kind about somebody close, or null. Books from before 12-28 do not say who was a friend: its chats do. */
    @Nullable
    private static Close close(TreeMap<Long, List<String>> pages, long page, String entry, String... news) {
        String[] part = entry.split("\t");
        if (part.length < 5 || !part[1].equals("EVENT") || !List.of(news).contains(part[2])) return null;
        if (isClose(part[3])) return new Close(part[3], part[4], part[2]);
        if (!part[3].equals("-")) return null;
        String friend = null;
        for (String name : friendsBefore(pages, page)) {
            if (names(part[4], name) && (friend == null || name.length() > friend.length())) friend = name;
        }
        return friend == null ? null : new Close(DiaryFamily.FRIEND, '"' + friend.replace("\\", "\\\\").replace("\"", "\\\"") + '"', part[2]);
    }

    /**
     * Exactly a week since a friend, or somebody of its house or family, died ({@code GRIEF name}) or was carried off for good
     * ({@code GONE name}); the name as component JSON, as the book has it (honest diary round 4). The closest one, if there were more.
     */
    @Nullable
    private static String grief(TreeMap<Long, List<String>> pages, long day) {
        List<String> then = pages.get(day - GRIEF_DAYS);
        if (then == null || !livedThrough(pages, day - GRIEF_DAYS, day)) return null;
        Close lost = null;
        for (String entry : then) {
            Close one = close(pages, day - GRIEF_DAYS, entry, "DEATH", "TAKEN");
            if (one != null && (lost == null || one.rank() < lost.rank())) lost = one;
        }
        return lost == null ? null : (lost.news.equals("DEATH") ? "GRIEF\t" : "GONE\t") + lost.name + "\t" + GRIEF_DAYS;
    }

    /**
     * The days after (diary polish round 3): the kidnappers still have somebody close ({@code HELD name 1 who}), or in the last
     * three days somebody close died ({@code LOST name days who}) or was carried off for good ({@code AWAY name days who}). The
     * closest one, if there are several; between equals who may still come home, then who was lost last. {@code HELD ... LOST}:
     * somebody else close is dead or gone as well, so the days of mourning go on when that one comes home.
     */
    @Nullable
    private static String quiet(TreeMap<Long, List<String>> pages, long day) {
        Close first = null;
        long since = 0;
        boolean anyLost = false;
        // Held for a night at most: whoever was caught two pages ago is home or gone, whether the news came or not.
        for (String entry : pages.getOrDefault(day - 1, List.of())) {
            Close held = close(pages, day - 1, entry, "CAUGHT");
            if (held == null || first != null && held.rank() >= first.rank() || !stillHeld(pages, day, held)) continue;
            first = held;
            since = 1;
        }
        for (int days = 1; days <= QUIET_DAYS; days++) {
            Close lost = null;
            // The last of equals: it is the latest of that day.
            for (String entry : pages.getOrDefault(day - days, List.of())) {
                Close one = close(pages, day - days, entry, "DEATH", "TAKEN");
                if (one != null && (lost == null || one.rank() <= lost.rank())) lost = one;
            }
            anyLost |= lost != null;
            if (lost == null || first != null && lost.rank() >= first.rank()) continue;
            first = lost;
            since = days;
        }
        if (first == null) return null;
        String kind = switch (first.news) {
            case "DEATH" -> "LOST\t";
            case "TAKEN" -> "AWAY\t";
            default -> "HELD\t";
        };
        return kind + first.name + "\t" + since + "\t" + first.who + (kind.startsWith("HELD") && anyLost ? "\tLOST" : "");
    }

    /** Whether the kidnappers had {@code held}, caught on the page before, when {@code day}'s page began, and for a while after. */
    private static boolean stillHeld(TreeMap<Long, List<String>> pages, long day, Close held) {
        boolean caught = false;
        for (String entry : pages.get(day - 1)) {
            String[] part = entry.split("\t");
            if (part.length < 5 || !part[1].equals("EVENT") || !held.isIn(part[4])) continue;
            if (part[2].equals("CAUGHT")) caught = true;
            else if (part[2].equals("FREED") || part[2].equals("TAKEN") || part[2].equals("DEATH")) caught = false;
        }
        if (!caught) return false;
        long begins = Long.MAX_VALUE, ends = Long.MAX_VALUE;
        for (String entry : pages.get(day)) {
            String[] part = entry.split("\t");
            long ticks;
            try {
                ticks = Long.parseLong(part[0]);
            } catch (NumberFormatException broken) {
                continue;
            }
            begins = Math.min(begins, ticks);
            if (part.length > 4 && part[1].equals("EVENT") && held.isIn(part[4])
                    && (part[2].equals("FREED") || part[2].equals("TAKEN") || part[2].equals("DEATH"))) ends = Math.min(ends, ticks);
        }
        return ends == Long.MAX_VALUE || ends - begins >= NEWS_AT_ONCE;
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
        // The pages before this one: a new raid this afternoon must not change what stands under this morning.
        for (var page : pages.headMap(day).entrySet()) {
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
    private static String best(TreeMap<Long, List<String>> pages, long day, String firstJob) {
        Map<String, Integer> most = new HashMap<>(), days = new HashMap<>();
        for (List<String> page : pages.headMap(day).values()) {
            hauls(page, firstJob).forEach((item, count) -> {
                most.merge(item, count, Math::max);
                days.merge(item, 1, Integer::sum);
            });
        }
        String best = null;
        int bestCount = 0;
        for (var haul : hauls(pages.get(day), firstJob).entrySet()) {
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

    /** What the page's day brought of each thing, without what was only handed back ({@link HaulRules}). */
    private static Map<String, Integer> hauls(List<String> entries, String firstJob) {
        Map<String, Integer> hauls = new HashMap<>();
        String job = HaulRules.firstJob(entries, 1);
        if (job.isEmpty()) job = firstJob;
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length > 2 && part[1].equals("TRADE")) job = part[2];
            if (part.length < 4 || !part[1].equals("BANK") || !HaulRules.counts(job, part[2])) continue;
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
