package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The days worth finding again in a diary book, and what stands inside its cover (honest diary round 5,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md). Looks through the whole book once, on the diary thread,
 * when somebody opens it. Only what the book itself says; the words are in {@code ui/screen/DiaryCoverWords}. Plain Java.
 */
public final class DiaryRibbons {

    /** Ribbons in one book. */
    public static final int MOST = 12;
    /** What one ribbon tells of its day. */
    private static final int MOST_TOLD = 2;
    /** A day's haul of one thing worth a ribbon, and one worth a line inside the cover. */
    private static final int HAUL_DAY = 32, HAUL_LINE = 16;

    /** What made the day special, the strongest first: it gives the ribbon its colour. */
    public enum Kind { BORN, CAME, FREED, LOSS, BACK, SAVED, CHILD, GREW, HOME, JOB, HAUL, GIFT, FRIEND, RAID, BIRTH, PAGES }

    /** Every so many pages the book itself is worth a ribbon. */
    private static final int ROUND_PAGES = 100;

    /**
     * One ribbon.
     *
     * @param what the day's special things, the strongest first, each {@code CODE TAB args}
     */
    public record Ribbon(long day, Kind kind, List<String> what) {}

    /**
     * @param came      the page on which it came to live here, or was born ({@code born}); -1 when the book does not say,
     *                  {@link #PAGES_LOST} when its oldest pages are gone as well
     * @param bestDay   the page of its best haul of one thing; -1 for none worth telling
     */
    public record Found(long came, boolean born, long bestDay, String bestItem, int bestCount, List<Ribbon> ribbons) {}

    public static final Found NOTHING = new Found(-1, false, -1, "", 0, List.of());
    /** {@link Found#came} of a book so big that its oldest pages were cut away: its first page is not the first one any more. */
    public static final long PAGES_LOST = -2;

    private DiaryRibbons() {}

    /** {@code lines}: the whole book, {@code day TAB ticks TAB KIND TAB args}, oldest first. */
    static Found of(List<String> lines) {
        TreeMap<Long, EnumMap<Kind, String>> days = new TreeMap<>();
        Map<String, Integer> hauls = new HashMap<>();
        Set<String> friends = new HashSet<>();
        long came = -1, bestDay = -1, raidDay = -1;
        boolean born = false;
        String bestItem = "", job = HaulRules.firstJob(lines, 2);
        // The last real job the book tells of: a token taken away and given back is no new job.
        String lastJob = "";
        // The pages so far, whom it first talked with in this book, and the first of them that is a friend: day and name.
        Set<Long> pages = new HashSet<>();
        Set<String> met = new HashSet<>();
        long roundDay = -1, friendDay = -1;
        String firstFriend = null;
        int bestCount = 0, roundPages = 0;
        long size = 0;
        for (String line : lines) {
            size += line.length() + 1;
            String[] part = line.split("\t");
            if (part.length < 4) continue;
            long day;
            try {
                day = Long.parseLong(part[0]);
            } catch (NumberFormatException broken) {
                continue;
            }
            if (pages.add(day) && pages.size() % ROUND_PAGES == 0) {
                roundDay = day;
                roundPages = pages.size();
            }
            switch (part[2]) {
                case "TRADE" -> {
                    // Only a change the book saw: what it was before the first of these lines, nobody wrote down.
                    boolean real = !part[3].equals("NONE") && !part[3].equals("CHILD");
                    if (real && (!lastJob.isEmpty() || came >= 0) && !part[3].equals(job) && !part[3].equals(lastJob)) special(days, day).put(Kind.JOB, "JOB\t" + part[3]);
                    if (real) lastJob = part[3];
                    job = part[3];
                }
                case "BANK" -> {
                    int count = part.length > 4 ? number(part[4]) : 0;
                    if (count <= 0 || !HaulRules.counts(job, part[3])) continue;
                    int all = hauls.merge(part[0] + "\t" + part[3], count, Integer::sum);
                    // The first of two equal days keeps its place.
                    if (all > bestCount) {
                        bestDay = day;
                        bestItem = part[3];
                        bestCount = all;
                    }
                }
                case "TALKED" -> {
                    if (part.length > 4 && part[4].equals("NEW")) met.add(part[3]);
                    if (part.length > 4 && part[4].equals("FRIEND") && !part[3].isBlank()) {
                        friends.add(part[3]);
                        // Only a friendship the book saw begin: an older one began on a day nobody wrote down.
                        if (firstFriend == null && met.contains(part[3])) {
                            firstFriend = part[3];
                            friendDay = day;
                        }
                    }
                }
                case "MOMENT" -> {
                    if (part[3].equals("SAVED") && part.length > 4) special(days, day).put(Kind.SAVED, "SAVED\t" + part[4]);
                }
                case "SORTED" -> {
                    if (part[3].equals("NO_BED")) special(days, day).putIfAbsent(Kind.HOME, "BED");
                }
                case "HOUSE" -> {
                    if (part[3].equals("MOVED")) special(days, day).putIfAbsent(Kind.HOME, "MOVED");
                }
                case "PLAYER" -> {
                    if (part.length < 5) continue;
                    switch (part[3]) {
                        case "FREED" -> special(days, day).put(Kind.FREED, "FREED\t" + part[4]);
                        case "BED" -> special(days, day).put(Kind.HOME, "BED\t" + part[4]);
                        // A thing to wear or work with before food.
                        case "GIFT" -> {
                            if (part.length < 6) continue;
                            String gift = "GIFT\t" + part[4] + "\t" + part[5];
                            if (part.length > 6 && part[6].equals("FOOD")) special(days, day).putIfAbsent(Kind.GIFT, gift);
                            else special(days, day).put(Kind.GIFT, gift);
                        }
                        default -> { }
                    }
                }
                case "EVENT" -> {
                    String who = part.length > 4 ? part[4] : "-", name = part.length > 5 ? part[5] : "";
                    boolean self = who.equals("SELF"), close = DiaryPast.isClose(who);
                    switch (part[3]) {
                        case "JOINED" -> {
                            if (!self) continue;
                            came = day;
                            born = false;
                            special(days, day).put(Kind.CAME, "CAME");
                        }
                        case "BIRTH" -> {
                            if (who.equals("BABY")) {
                                came = day;
                                born = true;
                                special(days, day).put(Kind.BORN, "BORN");
                            } else if (self) {
                                special(days, day).put(Kind.CHILD, part.length > 7 ? "CHILD\t" + part[7] : "CHILD");
                            } else if (part.length > 6) {
                                special(days, day).putIfAbsent(Kind.BIRTH, "BIRTH\t" + name + "\t" + part[6]);
                            }
                        }
                        case "GREW_UP" -> {
                            if (self) special(days, day).put(Kind.GREW, "GREW");
                            else if (who.equals("CHILD")) special(days, day).putIfAbsent(Kind.GREW, "GREW\t" + name);
                        }
                        case "FREED" -> {
                            if (self) special(days, day).putIfAbsent(Kind.FREED, "FREED");
                            String backName = self || name.isEmpty() ? null : close ? name : friendIn(name, friends);
                            // Somebody of its own before a friend.
                            if (backName == null) continue;
                            if (close && !who.equals(DiaryFamily.FRIEND)) special(days, day).put(Kind.BACK, "BACK\t" + backName);
                            else special(days, day).putIfAbsent(Kind.BACK, "BACK\t" + backName);
                        }
                        case "DEATH", "TAKEN" -> {
                            if (self || name.isEmpty()) continue;
                            String lostName = close ? name : friendIn(name, friends);
                            if (lostName == null) continue;
                            String lost = (part[3].equals("DEATH") ? "DIED\t" : "TAKEN\t") + lostName;
                            // Somebody of its own before a friend.
                            if (close && !who.equals(DiaryFamily.FRIEND)) special(days, day).put(Kind.LOSS, lost);
                            else special(days, day).putIfAbsent(Kind.LOSS, lost);
                        }
                        case "RAID" -> {
                            raidDay = day;
                            special(days, day).putIfAbsent(Kind.RAID, "RAID");
                        }
                        case "RAID_WON", "RAID_LOST", "RAID_LEFT" -> {
                            // It came on the page before: one raid, one ribbon, where it ended.
                            if (raidDay == day - 1 && "RAID".equals(special(days, raidDay).get(Kind.RAID))) days.get(raidDay).remove(Kind.RAID);
                            special(days, day).put(Kind.RAID, part[3]);
                        }
                        default -> { }
                    }
                }
                default -> { }
            }
        }
        // The best one may have stood on a page that is gone, and so may the first friend and the first of its pages.
        if (size >= DiaryPast.WHOLE_BOOK) {
            bestCount = 0;
            if (came < 0) came = PAGES_LOST;
        } else {
            if (firstFriend != null) special(days, friendDay).put(Kind.FRIEND, "FRIEND\t" + firstFriend);
            if (roundPages > 0) special(days, roundDay).put(Kind.PAGES, "PAGES\t" + roundPages);
        }
        if (bestCount >= HAUL_DAY) special(days, bestDay).put(Kind.HAUL, "HAUL\t" + bestItem + "\t" + bestCount);
        if (bestCount < HAUL_LINE) bestDay = -1;
        return new Found(came, born, bestDay, bestDay < 0 ? "" : bestItem, bestDay < 0 ? 0 : bestCount, chosen(days));
    }

    /** The friend a piece of news is about ("Farmer Kel Miller"), by the name a narrow cover can shorten to "Kel"; null for none. */
    private static String friendIn(String news, Set<String> friends) {
        return friends.stream().filter(friend -> DiaryPast.names(news, friend)).max(Comparator.comparingInt(String::length)).orElse(null);
    }

    private static EnumMap<Kind, String> special(TreeMap<Long, EnumMap<Kind, String>> days, long day) {
        return days.computeIfAbsent(day, d -> new EnumMap<>(Kind.class));
    }

    /** At most {@link #MOST}: the newest of every kind in turn, so twelve raids never push out the one birth. Oldest first. */
    private static List<Ribbon> chosen(TreeMap<Long, EnumMap<Kind, String>> days) {
        EnumMap<Kind, List<Ribbon>> byKind = new EnumMap<>(Kind.class);
        days.descendingMap().forEach((day, special) -> {
            if (special.isEmpty()) return;
            // An EnumMap goes through its kinds strongest first.
            Kind kind = special.keySet().iterator().next();
            byKind.computeIfAbsent(kind, k -> new ArrayList<>())
                    .add(new Ribbon(day, kind, special.values().stream().limit(MOST_TOLD).toList()));
        });
        List<Ribbon> chosen = new ArrayList<>();
        for (int turn = 0; chosen.size() < MOST; turn++) {
            boolean any = false;
            for (List<Ribbon> of : byKind.values()) {
                if (turn >= of.size() || chosen.size() >= MOST) continue;
                chosen.add(of.get(turn));
                any = true;
            }
            if (!any) break;
        }
        chosen.sort(Comparator.comparingLong(Ribbon::day));
        return List.copyOf(chosen);
    }

    private static int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException broken) {
            return 0;
        }
    }
}
