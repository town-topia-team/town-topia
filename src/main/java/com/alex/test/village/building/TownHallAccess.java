package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.TownHallMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a Town Hall's window, from its token or from the Mayor (12-29). Anybody may look. */
public final class TownHallAccess {
    private TownHallAccess() {}

    /**
     * False when the frame is no Town Hall's, or its token is out, or its village is paused. A paused hall stays
     * registered, so without this the click that hangs its token back, or that has a paused hall checked again, would
     * open the window instead.
     */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0
                || ItemFrameTokenRegistry.tokenType(frame.getItem()) != ItemFrameTokenRegistry.TokenType.TOWN_HALL) return false;
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (openIn(player, village, level, frame)) return true;
        }
        return openIn(player, VillageManager.INSTANCE, level, frame);
    }

    private static boolean openIn(ServerPlayer player, VillageManager village, ServerLevel level, ItemFrame frame) {
        if (village.getLevel() != level || !(village.getBuilding(frame.getUUID()) instanceof TownHallBuilding hall)
                || VillageManagerRegistry.get(level.getServer()).isVillageInactive(village.getVillageId())) return false;
        open(player, village, hall, null);
        return true;
    }

    /** {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, TownHallBuilding hall, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        TownHallReport.Snapshot snapshot = TownHallReport.look(player, village, hall);
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, ignored) -> new TownHallMenu(id, inventory, village, hall, snapshot, mayor),
                BuildingNames.of(hall)),
                buffer -> TownHallMenu.writeOpeningData(buffer, village, hall, snapshot, mayor));
    }
}
