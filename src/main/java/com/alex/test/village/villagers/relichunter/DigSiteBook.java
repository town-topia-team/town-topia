package com.alex.test.village.villagers.relichunter;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What each Dig Site of one village remembers, by its token frame id (12-19):
 * the depth its Relic Hunters may brush to (set in the Dig Site screen), the
 * finds of today and yesterday, and the last few rare finds. And for the whole
 * village, what was ever found: who first, on which day, how many since (the
 * screen's Collection page); it stays when a Dig Site is gone.
 *
 * <p>Saved with the village inside the mine settings' tag ({@code VillageManager
 * .saveMineSettings}, key {@value #TAG_ROOT}), so the village save needs no new field.
 * Days are village day numbers ({@code VillageDays.dayIndex}).
 */
public final class DigSiteBook {

    /** Key of this book inside the mine settings' tag. */
    public static final String TAG_ROOT = "dig_sites";
    /** Rare finds kept per site, newest first. */
    public static final int RARE_KEPT = 8;

    private static final String TAG_SITES = "sites";
    private static final String TAG_ID = "id";
    private static final String TAG_DEPTH = "depth";
    private static final String TAG_DAY = "day";
    private static final String TAG_TODAY = "today";
    private static final String TAG_YESTERDAY = "yesterday";
    private static final String TAG_RARE = "rare";
    private static final String TAG_ITEM = "item";
    private static final String TAG_COUNT = "count";
    private static final String TAG_WHO = "who";
    private static final String TAG_COLLECTION = "collection";
    private static final String TAG_PROMISED = "promised";
    /** The longest name the screen's packet takes. */
    private static final int NAME_MAX = 64;

    /** A rare find: the day, the item's id, who found it. */
    public record Rare(long day, String item, String who) {}

    /**
     * An item this village's Relic Hunters have found: the first day, who found it then (empty when a
     * save from before the collection did not say) and how many in all.
     */
    public record First(String item, long day, String who, int count) {}

    private static final class Site {
        int depth = RelicHunterBalance.DIG_LIMIT;
        long day = Long.MIN_VALUE;
        final Map<String, Integer> today = new LinkedHashMap<>();
        final Map<String, Integer> yesterday = new LinkedHashMap<>();
        final ArrayDeque<Rare> rare = new ArrayDeque<>();
        /** The old golem has had its hand on the ground: the next block surely holds something. */
        boolean promised;

        boolean isDefault() {
            return depth == RelicHunterBalance.DIG_LIMIT && today.isEmpty() && yesterday.isEmpty() && rare.isEmpty() && !promised;
        }

        /** Moves today to yesterday when {@code now} is a later day. */
        void roll(long now) {
            if (now <= day) return;
            yesterday.clear();
            if (now == day + 1) yesterday.putAll(today);
            today.clear();
            day = now;
        }
    }

    private final Map<UUID, Site> bySite = new LinkedHashMap<>();
    private final Map<String, First> collection = new LinkedHashMap<>();

    /** The deepest a Relic Hunter brushes at this site, in blocks below the rim's ground. */
    public int depth(UUID site) {
        Site record = bySite.get(site);
        return record == null ? RelicHunterBalance.DIG_LIMIT : record.depth;
    }

    /** The next block dug at this site surely holds something; not two of them, however often it is said. */
    public void promise(UUID site) {
        bySite.computeIfAbsent(site, id -> new Site()).promised = true;
    }

    /** Whether the block just dug is that one. True once. */
    public boolean takePromise(UUID site) {
        Site record = bySite.get(site);
        if (record == null || !record.promised) return false;
        record.promised = false;
        return true;
    }

    /** Within {@link RelicHunterBalance#MIN_DEPTH} and {@link RelicHunterBalance#DIG_LIMIT}. */
    public static int clampDepth(int depth) {
        return Math.max(RelicHunterBalance.MIN_DEPTH, Math.min(RelicHunterBalance.DIG_LIMIT, depth));
    }

    /** True when the depth changed. */
    public boolean setDepth(UUID site, int depth) {
        int next = clampDepth(depth);
        if (next == depth(site)) return false;
        bySite.computeIfAbsent(site, id -> new Site()).depth = next;
        return true;
    }

    /**
     * Notes a find. A find from an earlier day (the away catch-up writes on return)
     * counts for yesterday when it was yesterday, else only in the rare list.
     *
     * @return true when the village had never found this item before
     */
    public boolean recordFind(UUID site, long day, String item, int count, boolean rare, String finder) {
        String who = finder.length() > NAME_MAX ? finder.substring(0, NAME_MAX) : finder;
        boolean first = collect(item, day, who, count);
        Site record = bySite.computeIfAbsent(site, id -> new Site());
        record.roll(day);
        if (day == record.day) record.today.merge(item, count, Integer::sum);
        else if (day == record.day - 1) record.yesterday.merge(item, count, Integer::sum);
        if (rare) {
            record.rare.addFirst(new Rare(day, item, who));
            while (record.rare.size() > RARE_KEPT) record.rare.removeLast();
        }
        return first;
    }

    /** Adds to the collection; the earliest day keeps its finder. True when the item is new to it. */
    private boolean collect(String item, long day, String who, int count) {
        First known = collection.get(item);
        if (known == null) {
            collection.put(item, new First(item, day, who, count));
            return true;
        }
        int total = (int) Math.min(Integer.MAX_VALUE, (long) known.count() + count);
        boolean earlier = day < known.day();
        collection.put(item, new First(item, earlier ? day : known.day(), earlier ? who : known.who(), total));
        return false;
    }

    /** What the village ever found of {@code item} (its id), or null. */
    @javax.annotation.Nullable
    public First first(String item) {
        return collection.get(item);
    }

    /** Finds on {@code now}, by item id. */
    public Map<String, Integer> today(UUID site, long now) {
        Site record = bySite.get(site);
        return record == null || record.day != now ? Map.of() : Map.copyOf(record.today);
    }

    /** Finds the day before {@code now}, by item id. */
    public Map<String, Integer> yesterday(UUID site, long now) {
        Site record = bySite.get(site);
        if (record == null) return Map.of();
        if (record.day == now) return Map.copyOf(record.yesterday);
        if (record.day == now - 1) return Map.copyOf(record.today);
        return Map.of();
    }

    /** Rare finds, newest first. */
    public List<Rare> rare(UUID site) {
        Site record = bySite.get(site);
        return record == null ? List.of() : List.copyOf(record.rare);
    }

    /** The records of the sites in {@code keep} (from the saved markers, as for mines). */
    public CompoundTag save(Set<UUID> keep) {
        ListTag sites = new ListTag();
        for (Map.Entry<UUID, Site> entry : bySite.entrySet()) {
            Site site = entry.getValue();
            if (!keep.contains(entry.getKey()) || site.isDefault()) continue;
            CompoundTag tag = new CompoundTag();
            tag.putUUID(TAG_ID, entry.getKey());
            tag.putInt(TAG_DEPTH, site.depth);
            tag.putLong(TAG_DAY, site.day);
            tag.put(TAG_TODAY, counts(site.today));
            tag.put(TAG_YESTERDAY, counts(site.yesterday));
            if (site.promised) tag.putBoolean(TAG_PROMISED, true);
            ListTag rare = new ListTag();
            for (Rare find : site.rare) {
                CompoundTag one = new CompoundTag();
                one.putLong(TAG_DAY, find.day());
                one.putString(TAG_ITEM, find.item());
                one.putString(TAG_WHO, find.who());
                rare.add(one);
            }
            tag.put(TAG_RARE, rare);
            sites.add(tag);
        }
        ListTag found = new ListTag();
        for (First first : collection.values()) {
            CompoundTag one = new CompoundTag();
            one.putString(TAG_ITEM, first.item());
            one.putLong(TAG_DAY, first.day());
            one.putString(TAG_WHO, first.who());
            one.putInt(TAG_COUNT, first.count());
            found.add(one);
        }
        CompoundTag tag = new CompoundTag();
        tag.put(TAG_SITES, sites);
        tag.put(TAG_COLLECTION, found);
        return tag;
    }

    /** Replaces everything with what {@link #save} wrote; an empty tag leaves every site on default. */
    public void load(CompoundTag tag) {
        bySite.clear();
        collection.clear();
        ListTag sites = tag.getList(TAG_SITES, Tag.TAG_COMPOUND);
        for (int i = 0; i < sites.size(); i++) {
            CompoundTag entry = sites.getCompound(i);
            if (!entry.hasUUID(TAG_ID)) continue;
            Site site = new Site();
            site.depth = entry.contains(TAG_DEPTH) ? clampDepth(entry.getInt(TAG_DEPTH)) : RelicHunterBalance.DIG_LIMIT;
            site.day = entry.contains(TAG_DAY) ? entry.getLong(TAG_DAY) : Long.MIN_VALUE;
            readCounts(entry.getList(TAG_TODAY, Tag.TAG_COMPOUND), site.today);
            readCounts(entry.getList(TAG_YESTERDAY, Tag.TAG_COMPOUND), site.yesterday);
            site.promised = entry.getBoolean(TAG_PROMISED);
            ListTag rare = entry.getList(TAG_RARE, Tag.TAG_COMPOUND);
            for (int r = 0; r < rare.size() && r < RARE_KEPT; r++) {
                CompoundTag one = rare.getCompound(r);
                site.rare.addLast(new Rare(one.getLong(TAG_DAY), one.getString(TAG_ITEM), one.getString(TAG_WHO)));
            }
            bySite.put(entry.getUUID(TAG_ID), site);
        }
        if (!tag.contains(TAG_COLLECTION, Tag.TAG_LIST)) {
            collectFromLists();
            return;
        }
        ListTag found = tag.getList(TAG_COLLECTION, Tag.TAG_COMPOUND);
        for (int i = 0; i < found.size(); i++) {
            CompoundTag one = found.getCompound(i);
            String item = one.getString(TAG_ITEM);
            if (!item.isEmpty()) collect(item, one.getLong(TAG_DAY), one.getString(TAG_WHO), one.getInt(TAG_COUNT));
        }
    }

    /**
     * Once, for a save from before the collection: starts it with what the sites still remember, the rare
     * finds with their finder, today's and yesterday's without. A rare find of those two days is in both
     * lists and counts once.
     */
    private void collectFromLists() {
        for (Site site : bySite.values()) {
            for (Rare find : site.rare) {
                boolean counted = find.day() == site.day && site.today.containsKey(find.item())
                        || find.day() == site.day - 1 && site.yesterday.containsKey(find.item());
                collect(find.item(), find.day(), find.who(), counted ? 0 : 1);
            }
        }
        for (Site site : bySite.values()) {
            site.yesterday.forEach((item, count) -> collect(item, site.day - 1, "", count));
            site.today.forEach((item, count) -> collect(item, site.day, "", count));
        }
    }

    private static ListTag counts(Map<String, Integer> counts) {
        ListTag list = new ListTag();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString(TAG_ITEM, entry.getKey());
            one.putInt(TAG_COUNT, entry.getValue());
            list.add(one);
        }
        return list;
    }

    private static void readCounts(ListTag list, Map<String, Integer> into) {
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            String item = one.getString(TAG_ITEM);
            if (!item.isEmpty()) into.merge(item, one.getInt(TAG_COUNT), Integer::sum);
        }
    }

    /** Item ids of a count map, most found first (for the screen). */
    public static List<Map.Entry<String, Integer>> mostFirst(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(counts.entrySet());
        list.sort((a, b) -> b.getValue() != a.getValue().intValue()
                ? Integer.compare(b.getValue(), a.getValue()) : a.getKey().compareTo(b.getKey()));
        return list;
    }
}
