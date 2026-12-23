package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.TavernRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a Tavern's window, from its token or from the Mayor (12-21). Look only, so anyone who may click the token may open it. */
public final class TavernRoomAccess {
    private TavernRoomAccess() {}

    /** A registered Tavern and the village it belongs to. */
    public record Found(VillageManager village, TavernBuilding tavern) {}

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
            if (building instanceof TavernBuilding tavern && tavern.getItemFrameId().equals(frame.getUUID())) {
                return new Found(village, tavern);
            }
        }
        return null;
    }

    /** Opens the Tavern window for a registered Tavern's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        Found found = forFrame(level, frame);
        if (found == null) return false;
        open(player, found.village(), found.tavern(), null);
        return true;
    }

    /** Opens the Tavern window; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, TavernBuilding tavern, @Nullable MayorEntity mayor) {
        // Looked over once: the same snapshot opens the window and is kept by the server's menu.
        TavernRoomMenu.Snapshot snapshot = TavernRoomMenu.look(village, tavern);
        RoomRights rights = RoomRights.of(player, village, ClaimLock.Act.MANAGE);
        net.minecraftforge.network.NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, ignored) -> new TavernRoomMenu(id, inventory, village, tavern, snapshot, mayor),
                Component.literal(tavern.getDisplayName())),
                buffer -> TavernRoomMenu.writeOpeningData(buffer, tavern, snapshot, mayor, rights));
    }
}
