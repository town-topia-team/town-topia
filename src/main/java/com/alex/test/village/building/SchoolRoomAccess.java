package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.SchoolRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a School's window, from its token or from the Mayor (12-28). It only shows, so anyone who may click the token may look. */
public final class SchoolRoomAccess {
    private SchoolRoomAccess() {}

    /** Opens the School window for a registered School's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (openIn(player, village, level, frame)) return true;
        }
        return openIn(player, VillageManager.INSTANCE, level, frame);
    }

    private static boolean openIn(ServerPlayer player, VillageManager village, ServerLevel level, ItemFrame frame) {
        if (village.getLevel() != level || !(village.getBuilding(frame.getUUID()) instanceof SchoolBuilding school)) return false;
        open(player, village, school, null);
        return true;
    }

    /** Opens the School window; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, SchoolBuilding school, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        SchoolRoomMenu.Snapshot snapshot = SchoolRoomMenu.look(village, school);
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new SchoolRoomMenu(id, inventory, village, school, snapshot, mayor),
                BuildingNames.of(school)),
                buffer -> SchoolRoomMenu.writeOpeningData(buffer, school, snapshot, mayor));
    }
}
