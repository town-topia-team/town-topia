package com.alex.test.village.building;

import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens house management, or barracks inspection, through the shared bed-room screen. */
public final class HouseRoomAccess {
    private HouseRoomAccess() {}

    /** A registered house and the village it belongs to. */
    public record Found(VillageManager village, Building house) {}

    @Nullable public static Found forFrame(ServerLevel level, ItemFrame frame) {
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            Found found = find(village, level, frame);
            if (found != null) return found;
        }
        return find(VillageManager.INSTANCE, level, frame);
    }

    @Nullable private static Found find(VillageManager village, ServerLevel level, ItemFrame frame) {
        if (village.getLevel() != level) return null;
        for (Building building : village.getBuildings()) {
            if (HouseRoomMenu.isBedRoom(building) && building.getItemFrameId().equals(frame.getUUID())) {
                return new Found(village, building);
            }
        }
        return null;
    }

    /** Opens the bed screen for a registered house's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        Found found = forFrame(level, frame);
        if (found == null) return false;
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new HouseRoomMenu(id, inventory, found.village(), found.house(), level),
                BuildingNames.of(found.house())),
                buffer -> new HouseRoomMenu(0, player.getInventory(), found.village(), found.house(), level)
                        .writeOpeningData(buffer));
        return true;
    }
}
