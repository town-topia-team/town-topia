package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.InfirmaryRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens an Infirmary's window, from its token or from the Mayor (12-26). Anyone who may click the token may look; ordering potions is managing the village. */
public final class InfirmaryRoomAccess {
    private InfirmaryRoomAccess() {}

    /** A registered Infirmary and the village it belongs to. */
    public record Found(VillageManager village, InfirmaryBuilding infirmary) {}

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
            if (building instanceof InfirmaryBuilding infirmary && infirmary.getItemFrameId().equals(frame.getUUID())) {
                return new Found(village, infirmary);
            }
        }
        return null;
    }

    /** Opens the Infirmary window for a registered Infirmary's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        Found found = forFrame(level, frame);
        if (found == null) return false;
        open(player, found.village(), found.infirmary(), null);
        return true;
    }

    /** Opens the Infirmary window; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, InfirmaryBuilding infirmary, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        InfirmaryRoomMenu.Snapshot snapshot = InfirmaryRoomMenu.look(village, infirmary);
        RoomRights rights = RoomRights.of(player, village, ClaimLock.Act.MANAGE);
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new InfirmaryRoomMenu(id, inventory, village, infirmary, snapshot, mayor),
                BuildingNames.of(infirmary)),
                buffer -> InfirmaryRoomMenu.writeOpeningData(buffer, infirmary, snapshot, mayor, rights));
    }
}
