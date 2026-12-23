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
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The villager's diary book for players (docs/features/village-life/2026-12-04-diary-daily-life.plan.md,
 * "Where the days live"): one small file a villager, {@code <world>/dynamicvillages/diaries/<id>.book},
 * next to the operators' raw log. One entry a line, as codes (so every player reads it in their own
 * language): {@code day TAB time-of-day TAB KIND TAB args...}. Up to {@link #MAX_BYTES}; past that the
 * oldest days go. Written and read only on the diary file thread; the villager screen asks for one
 * day at a time. Never changes what a villager does.
 *
 * <p>Kinds: {@code WHY reason [item]} (held up), {@code BANK item count} (put in storage),
 * {@code DO kind [detail]} (the day's timeline), {@code EVENT kind [detail]} (village happenings),
 * {@code FEEL kind} (how the day ended).
 */
public final class DiaryBook {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** About 600-700 village days of a busy villager. */
    public static final long MAX_BYTES = 1_000_000L;
    /** A trim keeps this much, cut on a day boundary, so it does not trim again at once. */
    private static final long TRIM_TO = 800_000L;

    private DiaryBook() {}

    /** One day of the book, as the screen gets it. {@code entries}: "time TAB KIND TAB args", oldest first. */
    public record Page(long day, long today, long firstDay, List<String> entries) {}

    /** BrainData keys: the page the villager writes on, and whether it is asleep now (polish round 1). */
    static final String TAG_PAGE = "DiaryPage", TAG_ASLEEP = "DiaryAsleep";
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
        }
        return page;
    }

    /** The villager woke from its sleep: a newer diary day turns the page. True when it turned. */
    public static boolean wokeUp(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        data.putBoolean(TAG_ASLEEP, false);
        long key = diaryDay(dayTime);
        if (data.contains(TAG_PAGE) && data.getLong(TAG_PAGE) >= key) return false;
        data.putLong(TAG_PAGE, key);
        return true;
    }

    /** It lay down to sleep (the page stays until it wakes). */
    public static void fellAsleep(NpcEntity npc) {
        npc.getBrainData().putBoolean(TAG_ASLEEP, true);
    }

    /** Memories the diary writes as feelings (polish round 5); the rest are said by other lines or too common. */
    private static final java.util.Set<String> FEELINGS = java.util.Set.of("RAIN", "STORM", "WORK_DONE", "SKILL_UP",
            "GOOD_MEAL", "FAVOURITE_MEAL", "BORING_FOOD", "SPOILED_FOOD", "CARED_FOR", "LONELY", "CROWDED", "MAYOR_VISIT",
            "TRADED", "SCHOOL_DAY", "DANGER", "INJURY", "MISERY");

    /** A new memory: written as a feeling once a page per topic, and only the topics the diary shows. */
    public static void felt(NpcEntity npc, long dayTime, String topic) {
        if (npc == null || !FEELINGS.contains(topic)) return;
        CompoundTag data = npc.getBrainData();
        // Polish round 13: nothing felt in its sleep (rain, a full house) is written; danger and injury still are.
        if (data.getBoolean(TAG_ASLEEP) && !topic.equals("DANGER") && !topic.equals("INJURY")) return;
        long page = pageOf(npc, dayTime);
        CompoundTag seen = data.getCompound("DiaryFelt");
        if (seen.contains(topic) && seen.getLong(topic) == page) return;
        seen.putLong(topic, page);
        data.put("DiaryFelt", seen);
        add(npc, dayTime, "FELT", topic);
    }

    /** Most names a villager keeps chat counts for (polish round 5). */
    private static final int MAX_FRIENDS = 24;
    /** Chats with one villager before it counts as a friend. */
    private static final int FRIEND_AT = 4;

    /**
     * A chat with {@code name}: counts it and says how the diary should see it (polish round 5): NEW the first
     * time ever, FRIEND once they talked {@link #FRIEND_AT} times and it is among its three most talked-to,
     * else "-". Kept on the villager; the least talked-to names go past {@link #MAX_FRIENDS}.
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
        int mine = before + 1, higher = 0;
        for (String key : counts.getAllKeys()) if (counts.getInt(key) > mine) higher++;
        return mine >= FRIEND_AT && higher < 3 ? "FRIEND" : "-";
    }

    /**
     * How many pages in a row (this one included) the villager has had {@code reason} (polish round 4: "Still no
     * hoe. Day 3 of this."). Kept on the villager.
     */
    public static int noteTroubleDay(NpcEntity npc, String reason, long dayTime) {
        long page = pageOf(npc, dayTime);
        CompoundTag data = npc.getBrainData();
        CompoundTag runs = data.getCompound("DiaryTrouble");
        CompoundTag run = runs.getCompound(reason);
        long last = run.contains("p") ? run.getLong("p") : Long.MIN_VALUE;
        int streak = last == page ? Math.max(1, run.getInt("n")) : last == page - 1 ? run.getInt("n") + 1 : 1;
        run.putLong("p", page);
        run.putInt("n", Math.min(99, streak));
        runs.put(reason, run);
        data.put("DiaryTrouble", runs);
        return streak;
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
        if (npc == null || npc.getNpcId() == null) return;
        long dayTime = now;
        if (npc.getTags().contains(com.alex.test.command.StressTestCommands.TAG)) return;
        Path dir = VillagerDiary.folder();
        if (dir == null) return;
        // Filed under the villager's own page; the time counts from that page's day, so it can be below 0
        // (4:00-6:00) or past 24,000 (a night guard's next morning) and still sorts in order.
        long page = pageOf(npc, dayTime);
        long ticks = Math.floorMod(dayTime, 24_000L) + 24_000L * (EveningSchedule.dayIndex(dayTime) - page)
                - com.alex.test.compat.J21.clamp(ago, 0L, 24_000L);
        StringBuilder line = new StringBuilder();
        line.append(page).append('\t').append(ticks).append('\t').append(kind);
        for (String arg : args) line.append('\t').append(clean(arg));
        Path file = fileOf(dir, npc.getNpcId());
        String text = line.append('\n').toString();
        VillagerDiary.onFileThread(() -> append(file, text));
    }

    /**
     * Reads one day (a negative {@code day} = today) on the file thread and hands it to {@code done}
     * there; the caller moves it back to the game thread.
     */
    public static void readDay(UUID npcId, long day, long today, Consumer<Page> done) {
        Path dir = VillagerDiary.folder();
        if (dir == null) {
            done.accept(new Page(day < 0 ? today : day, today, today, List.of()));
            return;
        }
        Path file = fileOf(dir, npcId);
        VillagerDiary.onFileThread(() -> done.accept(read(file, day < 0 ? today : day, today)));
    }

    static Path fileOf(Path dir, UUID npcId) {
        return dir.resolve(npcId.toString().substring(0, 8) + ".book");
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
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(temp, lines.subList(from, lines.size()), StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String dayOf(String line) {
        int tab = line.indexOf('\t');
        return tab < 0 ? line : line.substring(0, tab);
    }

    private static Page read(Path file, long day, long today) {
        List<String> entries = new ArrayList<>();
        long first = today;
        if (Files.exists(file)) {
            try {
                String want = Long.toString(day);
                boolean firstSeen = false;
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String lineDay = dayOf(line);
                    if (!firstSeen) {
                        try {
                            first = Long.parseLong(lineDay);
                            firstSeen = true;
                        } catch (NumberFormatException ignored) {
                            continue;
                        }
                    }
                    if (lineDay.equals(want) && entries.size() < 400) entries.add(line.substring(lineDay.length() + 1));
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.debug("[DiaryBook] could not read {}: {}", file, e.toString());
            }
        }
        return new Page(day, today, Math.min(first, today), List.copyOf(entries));
    }
}
