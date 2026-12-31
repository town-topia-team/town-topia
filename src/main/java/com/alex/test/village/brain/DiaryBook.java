package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The villager's diary book for players (docs/features/village-life/2026-12-04-diary-daily-life.plan.md,
 * "Where the days live"): one small file a villager, {@code <world>/dynamicvillages/diaries/<id>.book},
 * next to the operators' raw log. One entry a line, as codes (so every player reads it in their own
 * language): {@code day TAB time-of-day TAB KIND TAB args...}. Up to {@link #MAX_BYTES}; past that the
 * oldest days go. Written and read only on the diary file thread; the villager screen asks for one
 * day at a time. Never changes what a villager does. A book nobody wrote to for 14 days goes when a
 * world starts, like the raw log, unless its villager is still on a village's roster ({@link DiaryCleanup});
 * a villager dying removes nothing.
 *
 * <p>Kinds: {@code WHY reason [item]} (held up), {@code BANK item count} (put in storage),
 * {@code DO kind [detail]} (the day's timeline), {@code EVENT kind [detail]} (village happenings),
 * {@code FEEL kind} (how the day ended), {@code JOB kind count [item]} (what it got done at work, {@link DiaryWork}),
 * {@code SORTED reason} (a trouble of this page is over, {@link DiaryTrouble}), {@code THERE plan} (it got to the place it
 * chose for the evening), {@code READ kind} (the book it read at the library, {@link LibraryMoves.Kind}),
 * {@code NOT_THERE plan [instead]} (at bedtime or when the page turns: it never got to the place it chose for the evening).
 * {@code TRADE job}: the job it has from here on, as the first line of every page and when the job changes (written by
 * {@link #addTo} by itself), so that a page is always told by who the villager was then.
 * Never in the file: {@code PAST kind args} (what it remembers of earlier days, worked out when a page is read,
 * {@link DiaryPast}). Never shown: {@code BOOK} (the first line since villagers carry a bookmark, {@link DiaryRewind}).
 */
public final class DiaryBook {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** About 600-700 village days of a busy villager. */
    public static final long MAX_BYTES = 1_000_000L;
    /** A trim keeps this much, cut on a day boundary, so it does not trim again at once. */
    private static final long TRIM_TO = 800_000L;

    /** Entries of one day sent to the screen at most. */
    private static final int MAX_ENTRIES = 400;

    private DiaryBook() {}

    /**
     * One day of the book, as the screen gets it. {@code entries}: "time TAB KIND TAB args", oldest first. {@code found}: the
     * whole book's special days, only when asked for.
     */
    public record Page(long day, long today, long firstDay, List<String> entries, DiaryRibbons.Found found) {}

    /** BrainData keys: the page the villager writes on, and whether it is asleep now (polish round 1). */
    static final String TAG_PAGE = "DiaryPage", TAG_ASLEEP = "DiaryAsleep";
    /**
     * BrainData keys for the night: where it last lay down ("" = nowhere yet), whether it lay down since it last went to
     * bed, and when it last got up ({@link #villageTime}).
     */
    private static final String TAG_REST = "DiaryRest", TAG_LYING = "DiaryLying", TAG_UP = "DiaryUp";
    /** BrainData key: the bed it lies in is a sick bed. */
    private static final String TAG_SICK = "DiarySickBed";
    /** BrainData keys: the place it chose for this evening and has not reached yet, and the page of that evening. */
    private static final String TAG_GOING = "DiaryGoing", TAG_GOING_PAGE = "DiaryGoingPage";
    /** BrainData key: where it ended up that evening while it had not reached the place it chose. */
    private static final String TAG_INSTEAD = "DiaryInstead";
    /** Back to bed within this long after getting up is still the same night. */
    private static final long SAME_NIGHT = 8_000L;
    /** BrainData key: the last lines it wrote ({@link DiaryRewind}). */
    private static final String TAG_MARK = "DiaryMark";
    /** The kind of line that says which job it has, and BrainData keys: the job the book was told last, and on which page. */
    private static final String TRADE = "TRADE", TAG_TRADE = "DiaryTrade", TAG_TRADE_PAGE = "DiaryTradePage";
    /** Villagers whose book was checked since the world was opened ({@link #settle}). */
    private static final Set<UUID> SETTLED = ConcurrentHashMap.newKeySet();
    /** The time on the village calendar when the world was opened; {@code Long.MAX_VALUE} while none is. */
    private static volatile long openedAt = Long.MAX_VALUE;
    /** A diary day starts at 4:00 (the game's starts at 6:00): villagers wake at 5:12. */
    private static final long DIARY_DAWN_SHIFT = 2_000L;

    /**
     * The page a villager writes on now (docs/features/village-life/2026-12-04-diary-polish.plan.md round 1).
     * A page runs from waking up to going to bed: {@link #wokeUp} turns it. Without a wake (the world was closed,
     * the villager was away) an awake villager moves on between 7:00 and 18:00 of a newer day, and anyone two
     * days behind moves on at once. Kept on the villager. Server thread only.
     */
    public static long pageOf(NpcEntity npc, long dayTime) {
        long key = diaryDay(dayTime);
        CompoundTag data = npc.getBrainData();
        if (!data.contains(TAG_PAGE)) {
            data.putLong(TAG_PAGE, key);
            return key;
        }
        long page = data.getLong(TAG_PAGE);
        long timeOfDay = Math.floorMod(dayTime, 24_000L);
        boolean awakeByDay = !data.getBoolean(TAG_ASLEEP) && timeOfDay >= 1_000L && timeOfDay < 12_000L;
        if (page > key || key - page >= 2 || (key > page && awakeByDay)) {
            page = key;
            data.putLong(TAG_PAGE, page);
            eveningOver(npc, dayTime);
        }
        return page;
    }

    /** The villager woke from its sleep: a newer diary day turns the page. True when it turned. */
    public static boolean wokeUp(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        data.putBoolean(TAG_ASLEEP, false);
        data.putLong(TAG_UP, villageTime(dayTime));
        long key = diaryDay(dayTime);
        if (data.contains(TAG_PAGE) && data.getLong(TAG_PAGE) >= key) return false;
        data.putLong(TAG_PAGE, key);
        eveningOver(npc, dayTime);
        return true;
    }

    /**
     * It goes to sleep (the page stays until it wakes). Soon after it got up (chased out of bed, hungry) that is the same
     * night, and where it lay before still counts; an earlier night's place is forgotten.
     */
    public static void fellAsleep(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        if (data.getBoolean(TAG_ASLEEP)) return;
        data.putBoolean(TAG_ASLEEP, true);
        data.putBoolean(TAG_LYING, false);
        long up = villageTime(dayTime) - data.getLong(TAG_UP);
        if (!data.contains(TAG_UP) || up < 0 || up > SAME_NIGHT) data.putString(TAG_REST, "");
    }

    /**
     * It lies asleep now: outside against a wall, or in its bed (the Mayor: in its hall). Asked every tick it sleeps.
     * True when it has only just lain down there.
     */
    public static boolean lies(NpcEntity npc, boolean outside) {
        CompoundTag data = npc.getBrainData();
        data.remove(TAG_SICK);
        String where = outside ? "OUTSIDE" : "BED";
        if (data.getBoolean(TAG_LYING) && where.equals(data.getString(TAG_REST))) return false;
        data.putBoolean(TAG_LYING, true);
        data.putString(TAG_REST, where);
        return true;
    }

    /** It lies asleep where a Cleric put it: a bed, but not one of its own. */
    static void liesInSickBed(NpcEntity npc) {
        lies(npc, false);
        npc.getBrainData().putBoolean(TAG_SICK, true);
    }

    /** It is still going to bed, or up again on its way to another one: it does not lie anywhere now. */
    public static void gotUp(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        if (data.getBoolean(TAG_LYING)) data.putBoolean(TAG_LYING, false);
    }

    /** Whether it lies asleep now, and where; on its way to bed it is still awake. */
    static DiaryTrouble.Rest rest(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        if (!data.getBoolean(TAG_ASLEEP) || !data.getBoolean(TAG_LYING)) return DiaryTrouble.Rest.AWAKE;
        if (data.getBoolean(TAG_SICK)) return DiaryTrouble.Rest.SICK_BED;
        return data.getString(TAG_REST).equals("OUTSIDE") ? DiaryTrouble.Rest.OUTSIDE : DiaryTrouble.Rest.IN_BED;
    }

    /** The rest of its night was lived without its body (nobody near): it reached its bed, or slept outside without one. */
    public static void sleptAway(NpcEntity npc, boolean inBed) {
        CompoundTag data = npc.getBrainData();
        if (data.getBoolean(TAG_ASLEEP) && !data.getBoolean(TAG_LYING)) lies(npc, !inBed);
    }

    /** It chose where to spend the evening ({@code CHOSE}): somewhere it has to get to first, or at home. */
    static void choseEvening(NpcEntity npc, long dayTime, EveningPlanner.Plan plan) {
        // First, so that an evening of the page before is not lost when this turns the page.
        long page = pageOf(npc, dayTime);
        CompoundTag data = npc.getBrainData();
        data.remove(TAG_INSTEAD);
        switch (plan) {
            case TAVERN, LIBRARY, VISIT, BARD -> {
                data.putString(TAG_GOING, plan.name());
                data.putLong(TAG_GOING_PAGE, page);
            }
            default -> data.remove(TAG_GOING);
        }
    }

    /** It is at {@code plan}'s kind of place now; for BARD: its music is on. */
    public static void gotThere(NpcEntity npc, EveningPlanner.Plan plan) {
        CompoundTag data = npc.getBrainData();
        String going = data.getString(TAG_GOING);
        if (going.isEmpty()) return;
        if (plan.name().equals(going)) {
            data.remove(TAG_GOING);
            data.remove(TAG_INSTEAD);
            long page = data.getLong(TAG_GOING_PAGE), ticks = villageTime(npc.level().getDayTime()) - 24_000L * page;
            if (page <= data.getLong(TAG_PAGE) && ticks >= 0L) addTo(npc, page, ticks, "THERE", going);
        } else {
            data.putString(TAG_INSTEAD, plan.name());
        }
    }

    /**
     * Bedtime, or the page turned without one (the night was skipped while it was still up): an evening place it never got
     * to is written on the page of that evening, so the page does not tell the plan as if it happened.
     */
    static void eveningOver(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        String going = data.getString(TAG_GOING);
        if (going.isEmpty()) return;
        String instead = data.getString(TAG_INSTEAD);
        data.remove(TAG_GOING);
        data.remove(TAG_INSTEAD);
        long page = data.getLong(TAG_GOING_PAGE), ticks = villageTime(dayTime) - 24_000L * page;
        // Never before its own page: the clock was set back.
        if (page > data.getLong(TAG_PAGE) || ticks < 0L) return;
        if (instead.isEmpty()) addTo(npc, page, ticks, "NOT_THERE", going);
        else addTo(npc, page, ticks, "NOT_THERE", going, instead);
    }

    /**
     * How the night went, for the waking line: BED, OUTSIDE, BROKEN (it got up from its bed in the night and never lay
     * down again) or NONE (morning came before it lay down at all: the night was skipped, or it found no place).
     */
    public static String night(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        // Asleep since before villagers kept this: nothing to say but that it woke up.
        if (!data.contains(TAG_REST)) return "BED";
        String rest = data.getString(TAG_REST);
        if (rest.isEmpty()) return "NONE";
        return rest.equals("BED") && !data.getBoolean(TAG_LYING) ? "BROKEN" : rest;
    }

    /** Memories the diary writes as feelings (polish round 5); the rest are said by other lines or too common. */
    private static final Set<String> FEELINGS = Set.of("RAIN", "STORM", "SNOW", "WORK_DONE", "SKILL_UP",
            "GOOD_MEAL", "FAVOURITE_MEAL", "BORING_FOOD", "SPOILED_FOOD", "CARED_FOR", "LONELY", "CROWDED", "MAYOR_VISIT",
            "TRADED", "SCHOOL_DAY", "DANGER", "INJURY", "MISERY", "BELL");

    /** A new memory: written as a feeling once a page per topic, and only the topics the diary shows. */
    public static void felt(NpcEntity npc, long dayTime, String topic) {
        felt(npc, dayTime, topic, (String) null);
    }

    /** As above; {@code wish} is the food it misses while it eats the same old one, written down when a kitchen can make it. */
    public static void felt(NpcEntity npc, long dayTime, String topic, @Nullable net.minecraft.world.item.Item wish) {
        felt(npc, dayTime, topic, wish != null && com.alex.test.village.tokens.VillageFood.isDish(wish)
                ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(wish).toString() : null);
    }

    /** As above, with one word more about it: the food it misses, or which kind of building was full ({@link CrowdingSense}). */
    static void felt(NpcEntity npc, long dayTime, String topic, @Nullable String more) {
        if (npc == null || !FEELINGS.contains(topic)) return;
        CompoundTag data = npc.getBrainData();
        // Polish round 13: nothing felt in its sleep (rain, a full house) is written; danger and injury still are.
        if (data.getBoolean(TAG_ASLEEP) && !topic.equals("DANGER") && !topic.equals("INJURY")) return;
        long page = pageOf(npc, dayTime);
        CompoundTag seen = data.getCompound("DiaryFelt");
        if (seen.contains(topic) && seen.getLong(topic) == page) return;
        seen.putLong(topic, page);
        data.put("DiaryFelt", seen);
        if (more == null) add(npc, dayTime, "FELT", topic);
        else add(npc, dayTime, "FELT", topic, more);
    }

    /**
     * Most names a villager keeps chat counts for (polish round 5). A forgotten name is "met for the first time" again,
     * so it must cover a big town (was 24; diary characters round 1).
     */
    private static final int MAX_FRIENDS = 100;
    /** Chats with one villager before it counts as a friend. */
    private static final int FRIEND_AT = 4;

    /**
     * A chat with {@code name}: counts it and says how the diary should see it (polish round 5): NEW the first
     * time ever, SECOND the next (diary polish round 7), FRIEND once they talked {@link #FRIEND_AT} times and it is among its
     * three most talked-to, else "-". Kept on the villager; the least talked-to names go past {@link #MAX_FRIENDS}.
     */
    public static String noteChat(NpcEntity npc, String name) {
        if (name == null || name.isBlank()) return "-";
        CompoundTag data = npc.getBrainData();
        CompoundTag counts = data.getCompound("DiaryFriends");
        int before = counts.getInt(name);
        counts.putInt(name, Math.min(9_999, before + 1));
        if (counts.size() > MAX_FRIENDS) {
            String least = null;
            for (String key : counts.getAllKeys()) {
                if (!key.equals(name) && (least == null || counts.getInt(key) < counts.getInt(least))) least = key;
            }
            if (least != null) counts.remove(least);
        }
        data.put("DiaryFriends", counts);
        if (before == 0) return "NEW";
        if (before == 1) return "SECOND";
        return isFriend(npc, name) ? "FRIEND" : "-";
    }

    /** Somebody is called {@code now} instead of {@code before}: whoever knows it goes on counting under the new name. */
    static void renamed(com.alex.test.village.VillageManager village, String before, String now) {
        for (com.alex.test.village.VillagerModel member : List.copyOf(village.getVillagers())) {
            NpcEntity npc = member.puppet();
            if (npc == null) continue;
            CompoundTag counts = npc.getBrainData().getCompound("DiaryFriends");
            int chats = counts.getInt(before);
            // Whoever had the new name earlier was somebody else.
            counts.remove(now);
            counts.remove(before);
            if (chats > 0) counts.putInt(now, chats);
            if (!counts.isEmpty() || npc.getBrainData().contains("DiaryFriends")) npc.getBrainData().put("DiaryFriends", counts);
        }
    }

    /** Whether it lay in a bed the last time it slept. */
    static boolean sleptInBed(NpcEntity npc) {
        return npc.getBrainData().getString(TAG_REST).equals("BED");
    }

    /** Whether {@code npc} has talked with {@code name} at least {@link #FRIEND_AT} times and with hardly anybody more. */
    public static boolean isFriend(NpcEntity npc, @javax.annotation.Nullable String name) {
        if (name == null || name.isBlank()) return false;
        CompoundTag counts = npc.getBrainData().getCompound("DiaryFriends");
        int mine = counts.getInt(name), higher = 0;
        for (String key : counts.getAllKeys()) if (counts.getInt(key) > mine) higher++;
        return mine >= FRIEND_AT && higher < 3;
    }

    /** The time now on the page the villager writes on: 0 = 6:00 of that page's day, over 24,000 = the morning after. */
    static long ticksOnPage(NpcEntity npc, long dayTime) {
        return villageTime(dayTime) - 24_000L * pageOf(npc, dayTime);
    }

    /** The page it is on, without turning it: for a look that may write nothing. */
    static long openPage(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        return data.contains(TAG_PAGE) ? data.getLong(TAG_PAGE) : pageOf(npc, dayTime);
    }

    /** {@code dayTime} on the village calendar, which never goes back a day. A line's page x 24,000 + its ticks is the same. */
    static long villageTime(long dayTime) {
        return Math.floorMod(dayTime, 24_000L) + 24_000L * EveningSchedule.dayIndex(dayTime);
    }

    private static long diaryDay(long dayTime) {
        return EveningSchedule.dayIndex(dayTime + DIARY_DAWN_SHIFT);
    }

    /** Adds one entry now. Quietly does nothing without a world folder or a villager id. */
    public static void add(NpcEntity npc, long dayTime, String kind, String... args) {
        addAgo(npc, dayTime, 0L, kind, args);
    }

    /**
     * Adds one entry that began {@code ago} ticks before {@code now} (polish round 16). The page and time are worked
     * out from now, then moved back by the delay: the village calendar never gives a day before today
     * ({@code VillageDays.day}), so an old clock time from before 6:00 would land a whole day late, under Night.
     */
    public static void addAgo(NpcEntity npc, long now, long ago, String kind, String... args) {
        if (npc == null) return;
        // Filed under the villager's own page; the time counts from that page's day, so it can be below 0
        // (4:00-6:00) or past 24,000 (a night guard's next morning) and still sorts in order.
        long page = pageOf(npc, now);
        addTo(npc, page, ticksOnPage(npc, now) - Math.clamp(ago, 0L, 24_000L), kind, args);
    }

    /** Adds one entry to a page of its book at {@code ticks} of that page ({@link #ticksOnPage}). */
    static void addTo(NpcEntity npc, long page, long ticks, String kind, String... args) {
        Path file = bookOf(npc);
        if (file == null) return;
        settle(npc);
        if (!kind.equals(DiaryRewind.KIND)) tellTrade(npc, file, page, ticks);
        StringBuilder text = new StringBuilder();
        text.append(page).append('\t').append(ticks).append('\t').append(kind);
        for (String arg : args) text.append('\t').append(clean(arg));
        write(npc, file, text.toString());
    }

    /**
     * Before a line at {@code ticks} of {@code page}: the job it has, when the page does not say it yet or it changed since.
     * A change counts from now on, so a line dated back to before it is still about the old job.
     */
    private static void tellTrade(NpcEntity npc, Path file, long page, long ticks) {
        CompoundTag data = npc.getBrainData();
        String job = npc.getProfession().name(), told = data.getString(TAG_TRADE);
        // About an evening of the page before: that page has its line already.
        if (data.contains(TAG_PAGE) && page < data.getLong(TAG_PAGE)) return;
        boolean changed = !told.isEmpty() && !told.equals(job);
        if (told.equals(job) && data.getLong(TAG_TRADE_PAGE) == page) return;
        data.putString(TAG_TRADE, job);
        data.putLong(TAG_TRADE_PAGE, page);
        write(npc, file, page + "\t" + (changed ? villageTime(npc.level().getDayTime()) - 24_000L * page : ticks) + "\t" + TRADE + "\t" + job);
    }

    /** Looked at every 2 s: a job that changed without a word about it (grown up, a command) is told when it happened, an old book's job once. */
    static void watchTrade(NpcEntity npc, long dayTime) {
        String told = npc.getBrainData().getString(TAG_TRADE);
        if (told.equals(npc.getProfession().name())) return;
        // A book from before jobs were noted: at once, or a new job given today would count for all its old pages.
        // A villager with no book yet: its first line brings the job along.
        if (told.isEmpty() && !npc.getBrainData().contains(TAG_PAGE)) return;
        Path file = bookOf(npc);
        if (file == null) return;
        settle(npc);
        long page = openPage(npc, dayTime);
        tellTrade(npc, file, page, villageTime(dayTime) - 24_000L * page);
    }

    private static void write(NpcEntity npc, Path file, String line) {
        CompoundTag data = npc.getBrainData();
        data.putIntArray(TAG_MARK, DiaryRewind.markAfter(data.getIntArray(TAG_MARK), line));
        VillagerDiary.onFileThread(() -> append(file, line + "\n"));
    }

    /** The villager's book, or null when it keeps none (no world folder, no villager id, the stress test crowd). */
    @Nullable
    private static Path bookOf(NpcEntity npc) {
        if (npc.getNpcId() == null || npc.getTags().contains(com.alex.test.command.StressTestCommands.TAG)) return null;
        Path dir = VillagerDiary.folder();
        return dir == null ? null : fileOf(dir, npc.getNpcId());
    }

    /**
     * Once for every villager after its world was opened, before its book is written or read: a world closed without saving
     * goes back to its last save, so the book goes back to where this villager is ({@link DiaryRewind}). Server thread only.
     */
    public static void settle(NpcEntity npc) {
        Path file = bookOf(npc);
        if (file == null || !SETTLED.add(npc.getNpcId())) return;
        long dayTime = npc.level().getDayTime(), opened = openedAt;
        int[] mark = npc.getBrainData().getIntArray(TAG_MARK);
        if (mark.length == 0) {
            long page = pageOf(npc, dayTime);
            addTo(npc, page, (opened == Long.MAX_VALUE ? villageTime(dayTime) : opened) - 24_000L * page, DiaryRewind.KIND);
        } else {
            VillagerDiary.onFileThread(() -> rewind(file, mark, opened));
        }
    }

    /** A world was opened, at {@code dayTime} of its last save: every book is checked again. */
    static void worldOpened(long dayTime) {
        SETTLED.clear();
        openedAt = villageTime(dayTime);
    }

    static void worldClosed() {
        SETTLED.clear();
        openedAt = Long.MAX_VALUE;
    }

    private static void rewind(Path file, int[] mark, long opened) {
        try {
            if (!Files.exists(file)) return;
            // Nearly always: the book ends where the villager does. No need to read all of it.
            List<String> end = VillagerDiary.tail(file, DiaryRewind.MARK_LINES, 8_000);
            if (DiaryRewind.marks(end, end.size(), mark)) return;
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            int lived = DiaryRewind.livedLines(lines, mark, opened);
            if (lived == lines.size()) return;
            replace(file, lines.subList(0, lived));
            LOGGER.info("[DiaryBook] {}: the world opened at an older save, {} lines written after it are gone",
                    file.getFileName(), lines.size() - lived);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[DiaryBook] could not take {} back: {}", file, e.toString());
        }
    }

    /**
     * Reads one day (a negative {@code day} = today) on the file thread and hands it to {@code done}
     * there; the caller moves it back to the game thread. {@code cover}: look through the whole book for its special days
     * as well (it is read whole anyway).
     */
    public static void readDay(UUID npcId, long day, long today, boolean cover, Consumer<Page> done) {
        Path dir = VillagerDiary.folder();
        if (dir == null) {
            done.accept(new Page(day < 0 ? today : day, today, today, List.of(), DiaryRibbons.NOTHING));
            return;
        }
        Path file = fileOf(dir, npcId);
        VillagerDiary.onFileThread(() -> done.accept(read(file, day < 0 ? today : day, today, cover)));
    }

    /** Whom it talked with most, with the count; only a friend, and only somebody {@code known} still. Null for nobody. */
    @Nullable
    public static java.util.Map.Entry<String, Integer> closestFriend(NpcEntity npc, java.util.function.Predicate<String> known) {
        CompoundTag counts = npc.getBrainData().getCompound("DiaryFriends");
        String best = null;
        for (String name : counts.getAllKeys()) {
            int more = best == null ? 1 : counts.getInt(name) - counts.getInt(best);
            // Two talked with as often: the same one every time the book is opened.
            if (counts.getInt(name) >= FRIEND_AT && (more > 0 || more == 0 && name.compareTo(best) < 0) && known.test(name)) best = name;
        }
        return best == null ? null : java.util.Map.entry(best, counts.getInt(best));
    }

    static Path fileOf(Path dir, UUID npcId) {
        return dir.resolve(DiaryCleanup.bookName(npcId));
    }

    private static String clean(@Nullable String arg) {
        return arg == null ? "" : arg.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static void append(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            if (Files.size(file) > MAX_BYTES) trim(file);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("[DiaryBook] could not write {}: {}", file, e.toString());
        }
    }

    /** Drops the oldest whole days until the book is under {@link #TRIM_TO}. */
    private static void trim(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        long bytes = 0;
        for (String line : lines) bytes += line.length() + 1;
        int from = 0;
        while (from < lines.size() && bytes > TRIM_TO) {
            String day = dayOf(lines.get(from));
            while (from < lines.size() && dayOf(lines.get(from)).equals(day)) {
                bytes -= lines.get(from).length() + 1;
                from++;
            }
        }
        replace(file, lines.subList(from, lines.size()));
    }

    /** Written beside the book and moved over it, so a failure leaves the book whole. */
    private static void replace(Path file, List<String> lines) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temp, lines, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String dayOf(String line) {
        int tab = line.indexOf('\t');
        return tab < 0 ? line : line.substring(0, tab);
    }

    private static Page read(Path file, long day, long today, boolean cover) {
        List<String> entries = new ArrayList<>();
        DiaryRibbons.Found found = DiaryRibbons.NOTHING;
        long first = today;
        if (Files.exists(file)) {
            try {
                String want = Long.toString(day);
                String earliestJob = null;
                boolean firstSeen = false, jobSaid = false;
                List<String> book = DiaryRewind.lived(Files.readAllLines(file, StandardCharsets.UTF_8));
                for (String line : book) {
                    String lineDay = dayOf(line);
                    if (!firstSeen) {
                        try {
                            first = Long.parseLong(lineDay);
                            firstSeen = true;
                        } catch (NumberFormatException ignored) {
                            continue;
                        }
                    }
                    String[] part = line.split("\t", 5);
                    boolean trade = part.length == 4 && part[2].equals(TRADE);
                    if (trade && earliestJob == null) earliestJob = part[3];
                    if (lineDay.equals(want) && entries.size() < MAX_ENTRIES) {
                        entries.add(line.substring(lineDay.length() + 1));
                        jobSaid |= trade;
                    }
                }
                // Pages from before books said it: the earliest job this one knows.
                if (!entries.isEmpty() && !jobSaid && earliestJob != null) {
                    if (entries.size() >= MAX_ENTRIES) entries.remove(entries.size() - 1);
                    entries.add(0, "-24000\t" + TRADE + "\t" + earliestJob);
                }
                if (cover) found = DiaryRibbons.of(book);
                String past = DiaryPast.of(book, day);
                if (past != null) {
                    if (entries.size() >= MAX_ENTRIES) entries.remove(entries.size() - 1);
                    entries.add(past);
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.debug("[DiaryBook] could not read {}: {}", file, e.toString());
            }
        }
        return new Page(day, today, Math.min(first, today), List.copyOf(entries), found);
    }
}
