package com.alex.test.compat.jade;

import com.alex.test.DynamicVillages;
import com.alex.test.compat.LookAtTooltips;
import com.alex.test.entity.NpcEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.decoration.ItemFrame;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/**
 * Jade: looking at a villager or nomad, or at a building token in an item frame, shows {@link LookAtTooltips}' lines.
 * Jade finds this class by its annotation, so it is only loaded when Jade is installed.
 */
@WailaPlugin
public final class TownTopiaJade implements IWailaPlugin {

    static final Identifier VILLAGER = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "villager");
    static final Identifier BUILDING = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "building");

    @Override
    public void register(IWailaCommonRegistration reg) {
        reg.registerEntityDataProvider(VillagerData.INSTANCE, NpcEntity.class);
        reg.registerEntityDataProvider(BuildingData.INSTANCE, ItemFrame.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration reg) {
        reg.registerEntityComponent(VillagerTooltip.INSTANCE, NpcEntity.class);
        reg.registerEntityComponent(BuildingTooltip.INSTANCE, ItemFrame.class);
    }

    enum VillagerData implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag tag, EntityAccessor acc) {
            if (acc.getEntity() instanceof NpcEntity npc) LookAtTooltips.villagerData(npc, tag);
        }

        @Override
        public Identifier getUid() {
            return VILLAGER;
        }
    }

    enum VillagerTooltip implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tip, EntityAccessor acc, IPluginConfig config) {
            if (acc.getEntity() instanceof NpcEntity npc) LookAtTooltips.villagerLines(npc, acc.getServerData()).forEach(tip::add);
        }

        @Override
        public Identifier getUid() {
            return VILLAGER;
        }
    }

    enum BuildingData implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag tag, EntityAccessor acc) {
            if (acc.getEntity() instanceof ItemFrame frame) LookAtTooltips.buildingData(frame, tag);
        }

        @Override
        public boolean shouldRequestData(EntityAccessor acc) {
            return LookAtTooltips.isTokenFrame(acc.getEntity());
        }

        @Override
        public Identifier getUid() {
            return BUILDING;
        }
    }

    enum BuildingTooltip implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tip, EntityAccessor acc, IPluginConfig config) {
            if (LookAtTooltips.isTokenFrame(acc.getEntity())) LookAtTooltips.buildingLines(acc.getServerData()).forEach(tip::add);
        }

        @Override
        public Identifier getUid() {
            return BUILDING;
        }
    }
}
