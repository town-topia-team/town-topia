package com.alex.test.village.building;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.economy.StockReserves;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The storage window's keep-at-most limits, per village (storage plan 12-21 rounds 2 and 4), and
 * the dawn clear-out that acts on them.
 *
 * <p>A limit says how many of an item the village's storage rooms keep, all rooms together. Once
 * a village day, at dawn: first every Discard bin is emptied, then whatever is over a limit moves
 * from the storage chests into a Discard bin. So what is moved waits a whole day in the bin, where
 * the player can still take it back, before the next dawn throws it away.
 *
 * <p>Never moved: items villagers may not use (the player's own), what the Stock tab holds back
 * (orders for the player, makers' materials), the archers' kept supplies, anything in a locked
 * container or one whose item frame names the item, and containers in unloaded chunks.
 */
public final class StorageLimits extends SavedData {
    private static final String DATA_NAME = "dynamicvillages_storage_limits";
    private static final SavedData.Factory<StorageLimits> FACTORY =
            new SavedData.Factory<>(StorageLimits::new, StorageLimits::load, null);

    /** Highest limit the box takes. */
    public static final int MAX_LIMIT = 99_999;
    /** Most items one village can have a limit for. */
    public static final int MAX_ITEMS = 256;
    /** How often the clear-out looks at the calendar; the work itself runs once a day. */
    private static final int CHECK_EVERY = 20;
    /** Players this close to the bell hear the clear-out line, as the merchant's lines. */
    private static final int ANNOUNCE_RADIUS = 96;
    /** Items named in a chat line before "and N more". */
    private static final int NAMED_IN_LINE = 4;

    /** Village id -> item id -> limit. Item ids stay as text so a removed mod's item loses nothing. */
    private final Map<UUID, Map<String, Integer>> limits = new HashMap<>();
    /** Village id -> village day of the last clear-out (or of the first look, which clears nothing). */
    private final Map<UUID, Long> lastClearDay = new HashMap<>();
    /** Village id -> item frame of the room its player made the main storage (copper golems carry there). No entry: the biggest. */
    private final Map<UUID, UUID> mainRoom = new HashMap<>();

    public static StorageLimits get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    // =========================================================================
    // Limits
    // =========================================================================

    /** The village's limits for items this game knows, in the order they were set. */
    public Map<Item, Integer> limits(UUID village) {
        Map<String, Integer> saved = limits.get(village);
        if (saved == null || saved.isEmpty()) return Map.of();
        Map<Item, Integer> result = new LinkedHashMap<>();
        saved.forEach((id, limit) -> {
            ResourceLocation key = ResourceLocation.tryParse(id);
            Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
            if (item != Items.AIR) result.put(item, limit);
        });
        return result;
    }

    @javax.annotation.Nullable
    public UUID mainRoom(UUID village) { return mainRoom.get(village); }

    /** Null: whichever is the biggest. */
    public void setMainRoom(UUID village, @javax.annotation.Nullable UUID frame) {
        if (frame == null) mainRoom.remove(village);
        else mainRoom.put(village, frame);
        setDirty();
    }

    /** The item's limit, or -1 when it has none. */
    public int limit(UUID village, Item item) {
        Map<String, Integer> saved = limits.get(village);
        if (saved == null) return -1;
        return saved.getOrDefault(BuiltInRegistries.ITEM.getKey(item).toString(), -1);
    }

    /**
     * Sets the item's limit (0 to {@link #MAX_LIMIT}), or removes it with a negative number.
     * False when it would be one item too many, or the item is air.
     */
    public boolean set(UUID village, Item item, int limit) {
        if (item == Items.AIR) return false;
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (limit < 0) {
            Map<String, Integer> saved = limits.get(village);
            if (saved == null || saved.remove(id) == null) return true;
            if (saved.isEmpty()) limits.remove(village);
            setDirty();
            return true;
        }
        Map<String, Integer> saved = limits.computeIfAbsent(village, ignored -> new LinkedHashMap<>());
        if (!saved.containsKey(id) && saved.size() >= MAX_ITEMS) return false;
        saved.put(id, Math.min(limit, MAX_LIMIT));
        setDirty();
        return true;
    }

    // =========================================================================
    // Dawn clear-out (round 4)
    // =========================================================================

    /**
     * From the village tick. Once a village day: the clear-out, at the first look after the day
     * turns (dawn, or the village waking up later). A village seen for the first time only notes
     * the day, so updating the mod never throws anything away on the spot.
     */
    public void tick(VillageManager village, ServerLevel level) {
        if (village == VillageManager.INSTANCE) return;
        if (!pruned) {
            pruned = true;
            forgetMissing(level.getServer());
        }
        if ((level.getGameTime() + (village.getVillageId().hashCode() & 0x7fff)) % CHECK_EVERY != 0) return;
        long today = VillageDays.dayIndex(level.getDayTime());
        UUID id = village.getVillageId();
        Long last = lastClearDay.get(id);
        if (last != null && today <= last) return;
        lastClearDay.put(id, today);
        setDirty();
        if (last == null) return;
        clearOut(village, level);
        noticeFull(village, level, today);
    }

    // =========================================================================
    // Storage nearly full (round 10): the Village Log says so, villagers near write it down
    // =========================================================================

    /** At most one notice in this many village days. */
    private static final int NOTICE_EVERY_DAYS = 3;
    /** Share of the storage slots in use (percent) that counts as nearly full. */
    private static final int NOTICE_SHARE = 90;
    private final Map<UUID, Long> lastNoticeDay = new HashMap<>();

    /**
     * Once a day after the clear-out: when the village's storage rooms are {@value #NOTICE_SHARE}% full or more and it
     * has no Discard Bin, a Village Log line (Mayor > Log, Buildings) says what to do, at most every
     * {@value #NOTICE_EVERY_DAYS} days. No chat. {@code VillageLog.record} hands it to {@code DiaryNews}, so villagers
     * near the storage room write it in their diary ({@code DiaryNews.codeOf}: a key ending ".storage_full").
     */
    private void noticeFull(VillageManager village, ServerLevel level, long today) {
        UUID id = village.getVillageId();
        Long last = lastNoticeDay.get(id);
        if (last != null && today - last < NOTICE_EVERY_DAYS) return;
        List<StorageBuilding> rooms = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding room && room.isValid()) rooms.add(room);
        }
        if (rooms.isEmpty()) return;
        int used = 0, slots = 0;
        for (StorageBuilding room : rooms) {
            // A bin anywhere in the village: the player already has the answer.
            if (!room.getDiscardBlocks().isEmpty()) return;
            for (StorageInventory inventory : StorageBuilding.inventories(level, loaded(level, room.getFunctionalBlocks()))) {
                slots += inventory.size();
                for (int slot = 0; slot < inventory.size(); slot++) {
                    if (!inventory.peek(slot).isEmpty()) used++;
                }
            }
        }
        if (slots == 0 || used * 100L < (long) NOTICE_SHARE * slots) return;
        lastNoticeDay.put(id, today);
        setDirty();
        com.alex.test.village.log.VillageLog.record(village, level, com.alex.test.village.log.VillageLog.Kind.BUILDING,
                Tr.c("log.dynamicvillages.storage.storage_full", "Storage is nearly full (%s%%)", used * 100 / slots),
                Tr.c("log.dynamicvillages.storage.storage_full.detail",
                        "Set limits on the Items tab of a storage room and place a Discard Bin in a storage room to clear out the extras."),
                rooms.getFirst().getDoorPos());
    }

    private static int keeps(VillageManager village, ServerLevel level, StockReserves reserves, Item item, int limit) {
        return Math.max(limit, Math.max(reserves.reservedAmount(village, level, item),
                com.alex.test.village.villagers.archer.ArcherSupplies.keptForArchers(village, item)));
    }

    /**
     * How many of it the next clear-out would take from the chests; 0 without a limit for it or without a Discard bin.
     *
     * @param fresh counts the chests now; else the count {@link StockReserves} keeps for this tick will do
     */
    public int over(VillageManager village, ServerLevel level, Item item, boolean fresh) {
        int limit = limit(village.getVillageId(), item);
        if (limit < 0) return 0;
        boolean bin = false;
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding room && room.isValid() && !room.getDiscardBlocks().isEmpty()) bin = true;
        }
        if (!bin) return 0;
        StockReserves reserves = StockReserves.get(level.getServer());
        int total = 0;
        if (!fresh) total = reserves.villageTotal(village, level, item);
        else for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding room && room.isValid()) total += room.countItem(level, item);
        }
        return Math.max(0, total - keeps(village, level, reserves, item, limit));
    }

    private record Bin(StorageBuilding room, StorageInventory inventory) {}

    /** Empties the bins, then moves what is over a limit into them, and says what happened. */
    void clearOut(VillageManager village, ServerLevel level) {
        List<StorageBuilding> rooms = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding room && room.isValid()) rooms.add(room);
        }
        List<Bin> bins = new ArrayList<>();
        for (StorageBuilding room : rooms) {
            for (StorageInventory inventory : StorageBuilding.binInventories(level, loaded(level, room.getDiscardBlocks()))) {
                bins.add(new Bin(room, inventory));
            }
        }
        if (bins.isEmpty()) return;

        // 1. Yesterday's bin goes.
        Map<Item, Integer> thrown = new LinkedHashMap<>();
        for (Bin bin : bins) {
            for (int slot = 0; slot < bin.inventory().size(); slot++) {
                ItemStack stack = bin.inventory().peek(slot);
                if (stack.isEmpty()) continue;
                ItemStack taken = bin.inventory().take(slot, stack.getCount());
                if (!taken.isEmpty()) thrown.merge(taken.getItem(), taken.getCount(), Integer::sum);
            }
        }

        // 2. Today's extra goes in, to wait a day.
        Map<Item, Integer> moved = new LinkedHashMap<>();
        Map<Item, Integer> limitsHere = limits(village.getVillageId());
        if (!limitsHere.isEmpty()) {
            StockReserves reserves = StockReserves.get(level.getServer());
            for (Map.Entry<Item, Integer> entry : limitsHere.entrySet()) {
                Item item = entry.getKey();
                int total = 0;
                for (StorageBuilding room : rooms) total += room.countItem(level, item);
                int over = total - keeps(village, level, reserves, item, entry.getValue());
                if (over <= 0) continue;
                int done = sweep(level, rooms, bins, item, over);
                if (done > 0) moved.put(item, done);
            }
        }
        for (StorageBuilding room : rooms) room.invalidateContentIndex();

        if (!thrown.isEmpty()) {
            DynamicVillages.LOGGER.info("[StorageLimits {}] threw away from the Discard bins: {}",
                    shortId(village), thrown);
            announce(village, level, Tr.c("chat.dynamicvillages.storage.discard.thrown",
                    "[Village] Threw away what was in the Discard bin: %s", list(thrown)).withStyle(ChatFormatting.GRAY));
        }
        if (!moved.isEmpty()) {
            DynamicVillages.LOGGER.info("[StorageLimits {}] moved over-limit items to the Discard bins: {}",
                    shortId(village), moved);
            announce(village, level, Tr.c("chat.dynamicvillages.storage.discard.moved",
                    "[Village] Put what is over the limit in the Discard bin (thrown away next dawn): %s",
                    list(moved)).withStyle(ChatFormatting.GRAY));
        }
    }

    /**
     * Moves up to {@code over} of {@code item} from the rooms' unlocked containers into the bins,
     * the room's own bins first. Takes only what the bins have room for, so nothing is ever held
     * in between. Returns how many moved.
     */
    private static int sweep(ServerLevel level, List<StorageBuilding> rooms, List<Bin> bins, Item item, int over) {
        int moved = 0;
        for (StorageBuilding room : rooms) {
            if (moved >= over) break;
            List<Bin> order = new ArrayList<>(bins);
            order.sort(Comparator.comparing((Bin bin) -> bin.room() != room));
            for (BlockPos pos : distinctLoaded(level, room)) {
                if (moved >= over) break;
                if (room.isLocked(level, pos) || room.frameFilter(level, pos).contains(item)) continue;
                StorageInventory chest = StorageContainers.inventory(level, pos);
                if (chest == null) continue;
                for (int slot = 0; slot < chest.size() && moved < over; slot++) {
                    ItemStack stack = chest.peek(slot);
                    if (stack.isEmpty() || stack.getItem() != item || !room.mayUse(level, stack)) continue;
                    int want = Math.min(over - moved, stack.getCount());
                    // What the bins can take of exactly this stack, asked before anything moves.
                    int space = 0;
                    for (Bin bin : order) {
                        space += bin.inventory().accepts(stack.copyWithCount(want - space));
                        if (space >= want) break;
                    }
                    want = Math.min(want, space);
                    if (want <= 0) return moved;
                    ItemStack taken = chest.take(slot, want);
                    ItemStack left = taken;
                    for (Bin bin : order) {
                        if (left.isEmpty()) break;
                        left = bin.inventory().insert(left, false);
                    }
                    moved += taken.getCount() - left.getCount();
                    if (!left.isEmpty()) putBack(level, chest, pos, left);
                }
            }
        }
        return moved;
    }

    /** What the bins would not take after all goes back where it came from; never lost. */
    private static void putBack(ServerLevel level, StorageInventory chest, BlockPos pos, ItemStack left) {
        ItemStack still = chest.insert(left, false);
        if (still.isEmpty()) return;
        DynamicVillages.LOGGER.warn("[StorageLimits] could not put {} back at {}; dropped beside it.",
                still, pos.toShortString());
        ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, still);
        level.addFreshEntity(drop);
    }

    /** One position per container of the room's storage, loaded chunks only. */
    private static List<BlockPos> distinctLoaded(ServerLevel level, StorageBuilding room) {
        List<BlockPos> result = new ArrayList<>();
        java.util.Set<Object> seen = new java.util.HashSet<>();
        for (BlockPos pos : room.getFunctionalBlocks()) {
            if (!level.isLoaded(pos)) continue;
            StorageInventory inventory = StorageContainers.inventory(level, pos);
            if (inventory != null && seen.add(inventory.key())) result.add(pos);
        }
        return result;
    }

    private static List<BlockPos> loaded(ServerLevel level, Iterable<BlockPos> positions) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : positions) if (level.isLoaded(pos)) result.add(pos);
        return result;
    }

    /** "64 Cobblestone, 12 Stick and 3 more". */
    private static Component list(Map<Item, Integer> counts) {
        List<Map.Entry<Item, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
        MutableComponent line = Component.empty();
        int shown = 0;
        for (Map.Entry<Item, Integer> entry : sorted) {
            if (shown == NAMED_IN_LINE) break;
            if (shown > 0) line.append(", ");
            line.append(Component.literal(entry.getValue() + " ")).append(entry.getKey().getDescription());
            shown++;
        }
        if (sorted.size() > shown) {
            line.append(Tr.c("chat.dynamicvillages.storage.discard.more", " and %s more", sorted.size() - shown));
        }
        return line;
    }

    private static void announce(VillageManager village, ServerLevel level, Component message) {
        // getBellPos answers BlockPos.ZERO for a village without a bell: then only "inside" counts.
        BlockPos bell = village.getBellPos();
        for (ServerPlayer player : level.players()) {
            boolean near = village.contains(player.blockPosition()) || !BlockPos.ZERO.equals(bell)
                    && player.distanceToSqr(bell.getX() + 0.5, bell.getY() + 0.5, bell.getZ() + 0.5)
                    <= ANNOUNCE_RADIUS * ANNOUNCE_RADIUS;
            if (near) player.sendSystemMessage(message);
        }
    }

    private static String shortId(VillageManager village) {
        return village.getVillageId().toString().substring(0, 8);
    }

    // =========================================================================
    // Deleted villages
    // =========================================================================

    /** Whether the villages this store knows were checked against the village list since the world loaded. */
    private boolean pruned;

    /** Forgets a village's limits and days ({@code VillageManagerRegistry.deleteVillage}); its backup keeps them. */
    public void forget(UUID village) {
        boolean had = limits.remove(village) != null;
        had |= lastClearDay.remove(village) != null;
        had |= mainRoom.remove(village) != null;
        had |= lastNoticeDay.remove(village) != null;
        if (had) setDirty();
    }

    /**
     * Once after the world loads: forgets the villages the village list no longer has (deleted before this was kept
     * tidy, or lost with their save). Waiting and paused villages are on the list too.
     */
    private void forgetMissing(MinecraftServer server) {
        java.util.Set<UUID> known = new java.util.HashSet<>();
        for (com.alex.test.village.VillageManagerRegistry.NameOf village
                : com.alex.test.village.VillageManagerRegistry.get(server).villageNames()) {
            known.add(village.villageId());
        }
        if (known.isEmpty()) return;   // no list to go by: forget nothing
        java.util.Set<UUID> gone = new java.util.HashSet<>(limits.keySet());
        gone.addAll(lastClearDay.keySet());
        gone.addAll(lastNoticeDay.keySet());
        gone.addAll(mainRoom.keySet());
        gone.removeAll(known);
        if (gone.isEmpty()) return;
        for (UUID id : gone) forget(id);
        DynamicVillages.LOGGER.info("[StorageLimits] forgot the limits of {} village(s) that no longer exist.", gone.size());
    }

    /** One village's entry, in the layout of {@link #save}, for its delete backup; null when it has nothing. */
    @javax.annotation.Nullable
    public CompoundTag saveVillage(UUID village) {
        if (!mainRoom.containsKey(village) && !limits.containsKey(village) && !lastClearDay.containsKey(village) && !lastNoticeDay.containsKey(village)) {
            return null;
        }
        return entry(village);
    }

    /** Puts back what {@link #saveVillage} gave, when a deleted village is restored. */
    public void restoreVillage(CompoundTag entry) {
        if (read(this, entry)) setDirty();
    }

    // =========================================================================
    // Saving
    // =========================================================================

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag villages = new ListTag();
        java.util.Set<UUID> ids = new java.util.LinkedHashSet<>(limits.keySet());
        ids.addAll(lastClearDay.keySet());
        ids.addAll(lastNoticeDay.keySet());
        ids.addAll(mainRoom.keySet());
        for (UUID id : ids) villages.add(entry(id));
        tag.put("villages", villages);
        return tag;
    }

    /** One village's limits and days. */
    private CompoundTag entry(UUID id) {
        CompoundTag entry = new CompoundTag();
        entry.putUUID("village", id);
        CompoundTag items = new CompoundTag();
        limits.getOrDefault(id, Map.of()).forEach(items::putInt);
        entry.put("limits", items);
        Long day = lastClearDay.get(id);
        if (day != null) entry.putLong("cleared_day", day);
        Long notice = lastNoticeDay.get(id);
        if (notice != null) entry.putLong("notice_day", notice);
        if (mainRoom.containsKey(id)) entry.putUUID("main_room", mainRoom.get(id));
        return entry;
    }

    private static StorageLimits load(CompoundTag tag, HolderLookup.Provider registries) {
        StorageLimits data = new StorageLimits();
        ListTag villages = tag.getList("villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < villages.size(); i++) read(data, villages.getCompound(i));
        return data;
    }

    /** Reads one village's entry into {@code data}; false when it names no village. */
    private static boolean read(StorageLimits data, CompoundTag entry) {
        if (!entry.hasUUID("village")) return false;
        UUID id = entry.getUUID("village");
        CompoundTag items = entry.getCompound("limits");
        if (!items.isEmpty()) {
            Map<String, Integer> saved = new LinkedHashMap<>();
            for (String key : items.getAllKeys()) {
                saved.put(key, Math.max(0, Math.min(MAX_LIMIT, items.getInt(key))));
            }
            data.limits.put(id, saved);
        }
        if (entry.hasUUID("main_room")) data.mainRoom.put(id, entry.getUUID("main_room"));
        if (entry.contains("cleared_day", Tag.TAG_LONG)) data.lastClearDay.put(id, entry.getLong("cleared_day"));
        if (entry.contains("notice_day", Tag.TAG_LONG)) data.lastNoticeDay.put(id, entry.getLong("notice_day"));
        return true;
    }
}
