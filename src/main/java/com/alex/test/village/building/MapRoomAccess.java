package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.cartography.MapStatus;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/**
 * Opens a village's map: from a Map Room's token, or through the Mayor (its Buildings list and Land tab). Anyone who
 * may click the token may look; what may be drawn is asked again with every drawing.
 */
public final class MapRoomAccess {
    private MapRoomAccess() {}

    /** Opens the map for a registered Map Room's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!CartographerSwitch.ON || !(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (village.getLevel() != level) continue;
            for (Building building : village.getBuildings()) {
                if (building instanceof MapRoomBuilding room && room.getItemFrameId().equals(frame.getUUID())) {
                    open(player, village, room, null);
                    return true;
                }
            }
        }
        return false;
    }

    /** Opens the map; one of {@code room} and {@code mayor} says where the player stands, both when the Mayor's list was used. */
    public static void open(ServerPlayer player, VillageManager village, @Nullable MapRoomBuilding room, @Nullable MayorEntity mayor) {
        if (!CartographerSwitch.ON) return;
        MapStatus status = MapStatus.of(player, village);
        net.minecraftforge.network.NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, ignored) -> new VillageMapMenu(id, inventory, village, room, status, mayor),
                Component.literal(VillageNames.plain(village, VillageNames.Form.TITLE))),
                buffer -> VillageMapMenu.writeOpeningData(buffer, village, room, status, mayor));
    }
}
