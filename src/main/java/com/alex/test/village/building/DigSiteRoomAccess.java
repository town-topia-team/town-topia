package com.alex.test.village.building;

import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.DigSiteRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;

/** Opens a Dig Site's screen, from its token (12-19) or the Mayor's Buildings list (12-21). */
public final class DigSiteRoomAccess {
    private DigSiteRoomAccess() {}

    /** A registered Dig Site and the village it belongs to. */
    public record Found(VillageManager village, DigSiteBuilding site) {}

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
            if (building instanceof DigSiteBuilding site && site.getItemFrameId().equals(frame.getUUID())) {
                return new Found(village, site);
            }
        }
        return null;
    }

    /** Opens the Dig Site screen for a registered site's token; false when the frame is not one. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (!(player.level() instanceof ServerLevel level) || player.distanceToSqr(frame) >= 64.0) return false;
        Found found = forFrame(level, frame);
        if (found == null) return false;
        open(player, found.village(), found.site(), null);
        return true;
    }

    /** Opens the Dig Site screen; {@code mayor} is the Mayor it was opened through, or null. */
    public static void open(ServerPlayer player, VillageManager village, DigSiteBuilding site,
                            @Nullable MayorEntity mayor) {
        ServerLevel level = player.serverLevel();
        net.minecraftforge.network.NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, ignored) -> new DigSiteRoomMenu(id, inventory, village, site, level, mayor),
                com.alex.test.Tr.c("screen.dynamicvillages.mayor.manage_dig_site", "Manage Dig Site")),
                buffer -> new DigSiteRoomMenu(0, player.getInventory(), village, site, level, mayor)
                        .writeOpeningData(buffer));
    }
}
