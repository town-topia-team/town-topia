package com.alex.test.village.cartography;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** The map of the way to a find: drawn like the ones Minecraft's cartographers sell, with the place marked on it. */
public final class FindMap {

    /** Four blocks a pixel: 512 blocks across, the size of a bought explorer map. */
    private static final byte SCALE = 2;

    private FindMap() {}

    /** The first copy he drew on the way; every other one takes an empty map. */
    public static MapDrawing.Answer take(ServerPlayer player, VillageManager village, int id) {
        if (!MapStatus.isFriend(player, village)) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.trip.no.friend", "Only friends of this village get its maps."));
        }
        MapTrip trip = village.mapOrders().trip();
        MapTrip.Find find = trip.find(id);
        if (find == null) return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.trip.no.find", "That place is not on the map any more."));
        if (find.mapTaken() && !HeldMap.takeEmptyMap(player, village, player.serverLevel())) return MapDrawing.Answer.no(HeldMap.noPaper());
        ItemStack map = draw(player.serverLevel(), find);
        if (!player.getInventory().add(map)) player.drop(map, false);
        trip.mapTaken(id);
        village.markPersistentDataDirty();
        return MapDrawing.Answer.yes(Tr.c("screen.dynamicvillages.village_map.trip.map_done", "Here is the map to %s.", TripWords.one(find.goal())));
    }

    private static ItemStack draw(ServerLevel level, MapTrip.Find find) {
        ItemStack map = MapItem.create(level, find.x(), find.z(), SCALE, true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, new BlockPos(find.x(), level.getSeaLevel(), find.z()), "+", sign(find.goal()));
        map.setHoverName(Tr.c("item.dynamicvillages.find_map", "Map to %s", TripWords.one(find.goal())).withStyle(style -> style.withItalic(false)));
        return map;
    }

    /** 1.20.1 has no signs of its own for villages and temples (1.20.5 brought them): a village gets the target cross. */
    private static MapDecoration.Type sign(MapTrip.Goal goal) {
        return goal == MapTrip.Goal.VILLAGE ? MapDecoration.Type.TARGET_X : MapDecoration.Type.RED_X;
    }
}
