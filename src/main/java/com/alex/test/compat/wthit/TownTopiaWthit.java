package com.alex.test.compat.wthit;

import com.alex.test.compat.LookAtTooltips;
import com.alex.test.entity.NpcEntity;
import mcp.mobius.waila.api.IDataProvider;
import mcp.mobius.waila.api.IEntityAccessor;
import mcp.mobius.waila.api.IEntityComponentProvider;
import mcp.mobius.waila.api.IPluginConfig;
import mcp.mobius.waila.api.IRegistrar;
import mcp.mobius.waila.api.ITooltip;
import mcp.mobius.waila.api.IWailaPlugin;
import mcp.mobius.waila.api.TooltipPosition;
import net.minecraft.world.entity.decoration.ItemFrame;

/**
 * WTHIT: the same lines as Jade ({@link LookAtTooltips}). WTHIT reads these entry points from
 * {@code waila_plugins.json}, so nothing here loads without it: {@link Common} on both sides (the server's data),
 * {@link Client} on the player's game (the lines).
 */
public final class TownTopiaWthit {

    private TownTopiaWthit() {}

    public static final class Common implements IWailaPlugin {
        @Override
        public void register(IRegistrar reg) {
            reg.addEntityData((IDataProvider<NpcEntity>) (data, acc, config) ->
                    LookAtTooltips.villagerData(acc.getTarget(), data.raw()), NpcEntity.class);
            reg.addEntityData((IDataProvider<ItemFrame>) (data, acc, config) -> {
                if (LookAtTooltips.isTokenFrame(acc.getTarget())) LookAtTooltips.buildingData(acc.getTarget(), data.raw());
            }, ItemFrame.class);
        }
    }

    public static final class Client implements IWailaPlugin {
        @Override
        public void register(IRegistrar reg) {
            reg.addComponent(new IEntityComponentProvider() {
                @Override
                public void appendBody(ITooltip tip, IEntityAccessor acc, IPluginConfig config) {
                    if (acc.getEntity() instanceof NpcEntity npc) {
                        LookAtTooltips.villagerLines(npc, acc.getData().raw()).forEach(tip::addLine);
                    }
                }
            }, TooltipPosition.BODY, NpcEntity.class);
            reg.addComponent(new IEntityComponentProvider() {
                @Override
                public void appendBody(ITooltip tip, IEntityAccessor acc, IPluginConfig config) {
                    if (LookAtTooltips.isTokenFrame(acc.getEntity())) {
                        LookAtTooltips.buildingLines(acc.getData().raw()).forEach(tip::addLine);
                    }
                }
            }, TooltipPosition.BODY, ItemFrame.class);
        }
    }
}
