package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Client only: lightning strikes near by, and those who stand or sit about duck, each a few ticks after the other. */
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class ThunderStart {

    private static final double NEAR = 48;

    private ThunderStart() {}

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof LightningBolt bolt)) return;
        AABB near = bolt.getBoundingBox().inflate(NEAR, 64, NEAR);
        for (NpcEntity npc : event.getLevel().getEntitiesOfClass(NpcEntity.class, near)) npc.startleAtThunder();
    }
}
