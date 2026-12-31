package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.LibraryRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a Library's window, from its token or from the Mayor (12-28). It only shows, so anyone who may click the token may look. */
public final class LibraryRoomAccess {
    private LibraryRoomAccess() {}

    /** Opens the Library window for a registered Library's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (openIn(player, village, level, frame)) return true;
        }
        return openIn(player, VillageManager.INSTANCE, level, frame);
    }

    private static boolean openIn(ServerPlayer player, VillageManager village, ServerLevel level, ItemFrame frame) {
        if (village.getLevel() != level || !(village.getBuilding(frame.getUUID()) instanceof LibraryBuilding library)) return false;
        open(player, village, library, null);
        return true;
    }

    /** Opens the Library window; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, LibraryBuilding library, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        LibraryRoomMenu.Snapshot snapshot = LibraryRoomMenu.look(village, library);
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new LibraryRoomMenu(id, inventory, village, library, snapshot, mayor),
                BuildingNames.of(library)),
                buffer -> LibraryRoomMenu.writeOpeningData(buffer, library, snapshot, mayor));
    }
}
