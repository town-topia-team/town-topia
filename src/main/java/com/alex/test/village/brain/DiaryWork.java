package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a villager got done at work today, for one line in its diary (diary characters round 6,
 * docs/features/village-life/2026-12-21-diary-characters.plan.md): a job counts where it already finishes something,
 * and the diary book gets {@code JOB kind count [item]} once a page, when the villager chooses its evening or, for who
 * works at night, when it goes to bed. The counts are kept on the villager ({@code DiaryJob} in its brain data) with
 * the page they belong to, so closing the world loses nothing. Only counts: it never changes what a villager does.
 * Server thread only.
 */
public final class DiaryWork {

    private static final String TAG = "DiaryJob", TAG_PAGE = "p", TAG_SAID = "s", TAG_COUNTS = "n", TAG_LAST = "t";
    /** Between a kind and what it was: "DISH/minecraft:bread", "HEALED/<villager id>". */
    private static final char OF = '/';
    /** Kinds of work named on one page. */
    private static final int MOST_KINDS = 2;
    /** Going to bed before 17:00 of the page's day is a nap or a night worker's morning: the work goes on after it. */
    private static final long EARLIEST_BEDTIME = 11_000L;
    /** In-game ticks in an in-game hour, for the bard's music. */
    private static final float HOUR = 1_000f;

    private DiaryWork() {}

    /** Something finished: {@code amount} more of {@code kind} today. */
    public static void count(Activity.Context ctx, String kind, int amount) {
        if (amount <= 0 || ctx.npc() == null) return;
        CompoundTag counts = countsOf(ctx);
        counts.putInt(kind, Math.min(1_000_000, counts.getInt(kind) + amount));
    }

    /** {@code amount} more of one dish or thing; the diary names the one made most. */
    public static void made(Activity.Context ctx, String kind, Item item, int amount) {
        count(ctx, kind + OF + BuiltInRegistries.ITEM.getKey(item), amount);
    }

    /** Someone helped: the diary counts different people, not times. */
    public static void helped(Activity.Context ctx, String kind, UUID who) {
        if (ctx.npc() != null) countsOf(ctx).putInt(kind + OF + who, 1);
    }

    /** The most there were at once (children in class). */
    public static void most(Activity.Context ctx, String kind, int amount) {
        if (amount <= 0 || ctx.npc() == null) return;
        CompoundTag counts = countsOf(ctx);
        counts.putInt(kind, Math.max(counts.getInt(kind), amount));
    }

    /** This page's counts, for something finished now. */
    private static CompoundTag countsOf(Activity.Context ctx) {
        long now = ctx.level().getDayTime();
        CompoundTag job = today(ctx.npc(), now);
        job.putLong(TAG_LAST, DiaryBook.ticksOnPage(ctx.npc(), now));
        return job.getCompound(TAG_COUNTS);
    }

    /**
     * This page's work. A new page starts the counts again; what the old page never told (nobody near in the evening, or
     * a guard still up when the page turned) goes there first, at the time the last of it was done.
     */
    private static CompoundTag today(NpcEntity npc, long dayTime) {
        CompoundTag data = npc.getBrainData();
        long page = DiaryBook.pageOf(npc, dayTime);
        CompoundTag job = data.getCompound(TAG);
        if (job.contains(TAG_COUNTS) && job.getLong(TAG_PAGE) == page) return job;
        if (job.contains(TAG_LAST) && job.getLong(TAG_PAGE) < page) tell(npc, job, job.getLong(TAG_LAST));
        job = new CompoundTag();
        job.putLong(TAG_PAGE, page);
        job.put(TAG_COUNTS, new CompoundTag());
        data.put(TAG, job);
        return job;
    }

    /** The evening began: the workday is over. */
    static void evening(NpcEntity npc, long dayTime) {
        write(npc, dayTime);
    }

    /** It goes to bed: for who worked on after the evening began. */
    static void bedtime(NpcEntity npc, long dayTime) {
        if (npc != null && DiaryBook.ticksOnPage(npc, dayTime) >= EARLIEST_BEDTIME) write(npc, dayTime);
    }

    private static void write(NpcEntity npc, long dayTime) {
        if (npc == null || !npc.getBrainData().contains(TAG)) return;
        CompoundTag job = today(npc, dayTime);
        tell(npc, job, DiaryBook.ticksOnPage(npc, dayTime));
    }

    /** Writes the page's work at {@code ticks}: nothing when nothing was done, or when nothing came on top since it was told.
     *  The page shows the last telling only. */
    private static void tell(NpcEntity npc, CompoundTag job, long ticks) {
        List<String[]> lines = lines(job.getCompound(TAG_COUNTS), job.getLong(TAG_PAGE));
        String all = lines.stream().map(line -> String.join(" ", line)).collect(Collectors.joining(";"));
        if (lines.isEmpty() || all.equals(job.getString(TAG_SAID))) return;
        job.putString(TAG_SAID, all);
        for (String[] line : lines) DiaryBook.addTo(npc, job.getLong(TAG_PAGE), ticks, "JOB", line);
    }

    /**
     * What the page says: {@code kind count [item]}, at most {@link #MOST_KINDS}. Of the dishes only the one made most;
     * people helped are counted once each. A villager with many kinds of work (the rancher) names other ones every day.
     */
    private static List<String[]> lines(CompoundTag counts, long page) {
        Map<String, Integer> kinds = new LinkedHashMap<>();
        Map<String, String> items = new LinkedHashMap<>();
        for (String key : counts.getAllKeys().stream().sorted().toList()) {
            int slash = key.indexOf(OF), count = counts.getInt(key);
            String kind = slash < 0 ? key : key.substring(0, slash);
            if (kind.equals("DISH")) {
                if (count <= kinds.getOrDefault(kind, 0)) continue;
                kinds.put(kind, count);
                items.put(kind, key.substring(slash + 1));
            } else {
                kinds.merge(kind, count, Integer::sum);
            }
        }
        // The smaller half of a job is only worth a line on a day without the other.
        if (kinds.containsKey("HARVEST")) kinds.remove("PLANTED");
        if (kinds.containsKey("FINDS")) kinds.remove("BRUSHED");
        if (kinds.containsKey("GOLEMS") || kinds.containsKey("MENDED")) kinds.remove("CARVED");
        kinds.computeIfPresent("PLAYED", (kind, ticks) -> Math.max(1, Math.round(ticks / HOUR)));
        List<String[]> lines = new ArrayList<>();
        kinds.forEach((kind, count) -> lines.add(items.containsKey(kind)
                ? new String[] {kind, Integer.toString(count), items.get(kind)} : new String[] {kind, Integer.toString(count)}));
        if (lines.size() > MOST_KINDS) Collections.rotate(lines, (int) Math.floorMod(page, (long) lines.size()));
        return lines.size() > MOST_KINDS ? lines.subList(0, MOST_KINDS) : lines;
    }
}
