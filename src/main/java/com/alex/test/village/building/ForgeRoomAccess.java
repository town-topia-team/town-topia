package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.ForgeRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a Forge's window, from its token or from the Mayor (12-27). It only shows, so anyone who may click the token may look. */
public final class ForgeRoomAccess {
    private ForgeRoomAccess() {}

    /** A registered Forge and the village it belongs to. */
    public record Found(VillageManager village, ForgeBuilding forge) {}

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
            if (building instanceof ForgeBuilding forge && forge.getItemFrameId().equals(frame.getUUID())) {
                return new Found(village, forge);
            }
        }
        return null;
    }

    /** Opens the Forge window for a registered Forge's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        Found found = forFrame(level, frame);
        if (found == null) return false;
        open(player, found.village(), found.forge(), null);
        return true;
    }

    /** Opens the Forge window; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, ForgeBuilding forge, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        ForgeRoomMenu.Snapshot snapshot = ForgeRoomMenu.look(village, forge);
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new ForgeRoomMenu(id, inventory, village, forge, snapshot, mayor),
                BuildingNames.of(forge)),
                buffer -> ForgeRoomMenu.writeOpeningData(buffer, forge, snapshot, mayor));
    }
}
