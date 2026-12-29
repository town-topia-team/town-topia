package com.alex.test.village.villagers.farmer;

import com.alex.test.entity.NpcEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Villagers mind the field: hopping off its wall or down a terrace, they never tread the soil to dirt. They work there all
 * day, and each hop cost a plant. Players, animals and raiders still do.
 */
@EventBusSubscriber(modid = "towntopia")
public final class FieldSteps {
    private FieldSteps() {
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof NpcEntity) event.setCanceled(true);
    }
}
