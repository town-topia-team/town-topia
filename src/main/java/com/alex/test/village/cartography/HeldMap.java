package com.alex.test.village.cartography;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.names.VillageNames;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import com.alex.test.util.Legacy;

/**
 * A copy of the village map to hold or hang up: an ordinary Minecraft map, filled in with what the Cartographer drew,
 * its middle on the middle of the village. From then on it fills in and freshens up like any map does in a hand.
 */
public final class HeldMap {

    /** A map is this many pixels wide and high. */
    private static final int SIDE = net.minecraft.world.item.MapItem.IMAGE_WIDTH;

    private HeldMap() {}

    static MapDrawing.Answer copy(ServerPlayer player, VillageManager village) {
        ServerLevel level = player.level();
        VillageMap map = VillageMaps.find(village);
        int[] land = village.landChunks();
        if (map == null || land == null || map.drawnOf(land) == 0) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.copy.blank", "Nothing is drawn yet, so there is nothing to copy."));
        }
        if (MapStatus.of(player, village).level() <= 0) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.copy.nobody", "Only a Cartographer can copy the map, and the village has none."));
        }
        if (!takeEmptyMap(player, village, level)) {
            return MapDrawing.Answer.no(noPaper());
        }
        ItemStack copy = draw(level, village, map, land);
        if (!player.getInventory().add(copy)) Legacy.drop(player, copy, false);
        return MapDrawing.Answer.yes(Tr.c("screen.dynamicvillages.village_map.copy.done", "Here is your copy of the map."));
    }

    static net.minecraft.network.chat.Component noPaper() {
        return Tr.c("screen.dynamicvillages.village_map.copy.no_paper", "That takes an empty map. Bring one, or put one in a storage room.");
    }

    /** The player's own first, then one of the village's. */
    static boolean takeEmptyMap(ServerPlayer player, VillageManager village, ServerLevel level) {
        if (player.hasInfiniteMaterials()) return true;
        Inventory own = player.getInventory();
        for (int slot = 0; slot < own.getContainerSize(); slot++) {
            if (own.getItem(slot).is(Items.MAP)) {
                own.removeItem(slot, 1);
                return true;
            }
        }
        // The village's things are for those who run it.
        if (!MapStatus.mayDraw(player, village)) return false;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage)) continue;
            for (StorageInventory chest : storage.inventories(level)) {
                for (int slot = 0; slot < chest.size(); slot++) {
                    if (chest.peek(slot).is(Items.MAP) && !chest.take(slot, 1).isEmpty()) {
                        storage.invalidateContentIndex();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static ItemStack draw(ServerLevel level, VillageManager village, VillageMap map, int[] land) {
        int minX = land[0] << 4, minZ = land[1] << 4, width = (land[2] - land[0] + 1) * 16, depth = (land[3] - land[1] + 1) * 16;
        byte scale = 0;
        while (scale < MapItemSavedData.MAX_SCALE && SIDE << scale < Math.max(width, depth)) scale++;
        int centreX = minX + width / 2, centreZ = minZ + depth / 2, step = 1 << scale;
        byte[] colours = new byte[SIDE * SIDE];
        for (int pz = 0; pz < SIDE; pz++) {
            for (int px = 0; px < SIDE; px++) {
                colours[pz * SIDE + px] = most(map, centreX + (px - SIDE / 2) * step, centreZ + (pz - SIDE / 2) * step, step, land);
            }
        }
        // Minecraft only makes maps on its own grid, which would cut most villages in two; reading one from a save
        // takes any middle.
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", level.dimension().identifier().toString());
        tag.putInt("xCenter", centreX);
        tag.putInt("zCenter", centreZ);
        tag.putByte("scale", scale);
        tag.putByteArray("colors", colours);
        tag.putBoolean("trackingPosition", true);
        // Without the list reading it back writes a warning to the log.
        tag.put("banners", new net.minecraft.nbt.ListTag());
        // 1.21.11 reads a map save through its codec (the same keys).
        MapItemSavedData data = MapItemSavedData.CODEC.parse(
                level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).getOrThrow();
        data.setDirty();
        MapId id = level.getFreeMapId();
        level.setMapData(id, data);
        ItemStack stack = new ItemStack(Items.FILLED_MAP);
        stack.set(DataComponents.MAP_ID, id);
        stack.set(DataComponents.CUSTOM_NAME, Tr.c("item.dynamicvillages.village_map_copy", "Map of %s", VillageNames.get(village, VillageNames.Form.IN_SENTENCE))
                .withStyle(style -> style.withItalic(false)));
        BlockPos hall = village.getBellPos();
        if (hall != null) MapItemSavedData.addTargetDecoration(stack, hall, "+", MapDecorationTypes.PLAINS_VILLAGE);
        return stack;
    }

    /** The colour most blocks of one pixel have; 0, nothing drawn, only when all of it is blank. */
    private static byte most(VillageMap map, int fromX, int fromZ, int step, int[] land) {
        int[] votes = new int[256];
        int best = 0;
        for (int z = fromZ; z < fromZ + step; z++) {
            for (int x = fromX; x < fromX + step; x++) {
                int cx = x >> 4, cz = z >> 4;
                if (cx < land[0] || cz < land[1] || cx > land[2] || cz > land[3]) continue;
                VillageMap.Sheet sheet = map.at(cx, cz);
                if (sheet == null) continue;
                int ink = sheet.ink()[VillageMap.cell(x, z)] & 0xFF;
                if (ink != 0 && ++votes[ink] > votes[best]) best = ink;
            }
        }
        return (byte) best;
    }
}
