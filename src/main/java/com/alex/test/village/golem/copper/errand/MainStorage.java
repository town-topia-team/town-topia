package com.alex.test.village.golem.copper.errand;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.building.StorageLimits;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The storage room copper golems carry to: the one the player chose in its window, else the one with the most room for things. */
public final class MainStorage {

    private MainStorage() {}

    /** @param used slots with something in them */
    public record Fill(int used, int slots) {}

    public static Fill fill(ServerLevel level, StorageBuilding room) {
        int used = 0, slots = 0;
        for (StorageInventory chest : room.inventories(level)) {
            slots += chest.size();
            used += chest.size() - chest.emptySlots();
        }
        return new Fill(used, slots);
    }

    public static boolean isLoaded(ServerLevel level, StorageBuilding room) {
        for (BlockPos pos : room.getFunctionalBlocks()) if (!level.isLoaded(pos)) return false;
        return true;
    }

    public static List<StorageBuilding> rooms(VillageManager village) {
        List<StorageBuilding> rooms = new ArrayList<>();
        for (Building building : village.getBuildings())
            if (building instanceof StorageBuilding room && room.isValid() && !room.getFunctionalBlocks().isEmpty()) rooms.add(room);
        return rooms;
    }

    /** Null while one of the rooms cannot be seen: another one would be the biggest then. */
    @Nullable
    public static StorageBuilding of(VillageManager village, ServerLevel level) {
        List<StorageBuilding> rooms = rooms(village);
        UUID chosen = StorageLimits.get(level.getServer()).mainRoom(village.getVillageId());
        for (StorageBuilding room : rooms) if (room.getItemFrameId().equals(chosen)) return room;
        StorageBuilding best = null;
        int most = 0;
        for (StorageBuilding room : rooms) {
            if (!isLoaded(level, room)) return null;
            int slots = fill(level, room).slots();
            if (best == null || slots > most || slots == most && room.getItemFrameId().compareTo(best.getItemFrameId()) < 0) {
                best = room;
                most = slots;
            }
        }
        return best;
    }
}
