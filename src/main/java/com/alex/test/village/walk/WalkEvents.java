package com.alex.test.village.walk;

import com.alex.test.DynamicVillages;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** What the walks of all bodies share, once a tick. */
@EventBusSubscriber(modid = DynamicVillages.MODID)
public final class WalkEvents {

    private WalkEvents() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) FieldMap.tick(level);
        Walker.tickDoors();
    }

    /** The server has stopped: nothing of it is kept. */
    public static void forgetAll() {
        FieldMap.forgetAll();
        Walker.forgetAll();
    }
}
