package com.alex.test.village.building;

import com.alex.test.network.StorageRoomPayloads;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The storage window's Overview tab (storage plan 12-21 round 1): what the village's storage rooms
 * hold of every item, what this room holds, how full they are, and the keep-at-most limits.
 * Counted fresh on every ask; the screen asks every 2 seconds, only while the tab shows.
 *
 * <p>Items count the way villagers count them ({@link StorageBuilding#countItem}): only what they
 * may use. Discard bins are not storage, so they only show as a total at the bottom.
 */
public final class StorageOverview {
    /** Most item kinds sent; a village past this shows the biggest piles. */
    public static final int MAX_KINDS = 1024;

    private StorageOverview() {}

    public static StorageRoomPayloads.OverviewStatus build(ServerLevel level, StorageBuilding room, UUID frameId) {
        VillageManager village = StorageRoomAccess.villageOf(level, room);
        List<StorageBuilding> rooms = new ArrayList<>();
        if (village != null) {
            for (Building building : village.getBuildings()) {
                if (building instanceof StorageBuilding each && each.isValid()) rooms.add(each);
            }
        }
        if (!rooms.contains(room)) rooms.add(room);

        Map<Item, int[]> counts = new LinkedHashMap<>();
        int roomUsed = 0, roomSlots = 0, villageUsed = 0, villageSlots = 0, bins = 0, binItems = 0;
        for (StorageBuilding each : rooms) {
            boolean here = each == room;
            for (StorageInventory inventory : StorageBuilding.inventories(level, loaded(level, each.getFunctionalBlocks()))) {
                for (int slot = 0; slot < inventory.size(); slot++) {
                    ItemStack stack = inventory.peek(slot);
                    villageSlots++;
                    if (here) roomSlots++;
                    if (stack.isEmpty()) continue;
                    villageUsed++;
                    if (here) roomUsed++;
                    if (!each.mayUse(level, stack)) continue;
                    int[] count = counts.computeIfAbsent(stack.getItem(), ignored -> new int[2]);
                    count[0] += stack.getCount();
                    if (here) count[1] += stack.getCount();
                }
            }
            for (StorageInventory bin : StorageBuilding.binInventories(level, loaded(level, each.getDiscardBlocks()))) {
                bins++;
                for (int slot = 0; slot < bin.size(); slot++) binItems += bin.peek(slot).getCount();
            }
        }

        Map<Item, Integer> limits = village == null ? Map.of()
                : StorageLimits.get(level.getServer()).limits(village.getVillageId());
        // An item with a limit stays listed when none is left, so its limit can still be changed.
        for (Item item : limits.keySet()) counts.computeIfAbsent(item, ignored -> new int[2]);

        List<Map.Entry<Item, int[]>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]));
        List<StorageRoomPayloads.OverviewRow> rows = new ArrayList<>();
        for (Map.Entry<Item, int[]> entry : sorted) {
            if (rows.size() >= MAX_KINDS) break;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(entry.getKey());
            rows.add(new StorageRoomPayloads.OverviewRow(id, entry.getValue()[0], entry.getValue()[1],
                    limits.getOrDefault(entry.getKey(), -1)));
        }
        return new StorageRoomPayloads.OverviewStatus(frameId, roomUsed, roomSlots, villageUsed, villageSlots,
                rooms.size(), bins, binItems, rows);
    }

    /** Server snapshots never load a chunk. */
    private static List<BlockPos> loaded(ServerLevel level, Iterable<BlockPos> positions) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos pos : positions) if (level.isLoaded(pos)) result.add(pos);
        return result;
    }
}
