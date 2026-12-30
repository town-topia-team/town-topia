package com.alex.test.village.raid.toller;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** While he climbs out of the ground no player near him is hurt, nor who sees it from further off: they may be watching it through a camera. */
@EventBusSubscriber
public final class TollerArrivalGuard {

    private TollerArrivalGuard() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHurt(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && Toller.isArrivingNear(player)) event.setCanceled(true);
    }
}
