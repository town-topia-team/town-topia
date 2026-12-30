package com.alex.test.client;

import com.alex.test.network.TollerPayloads;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerBell;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

/** A click on the Toller's bell: shown at once and told to the server in our own words, with the moment the screen showed. */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerHands {

    private TollerHands() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        // The camera is somewhere else, and looks at the bell from there.
        if (com.alex.test.client.cinema.CameraShot.isOn()) return;
        if (!event.isAttack() || mc.player == null || mc.player.isSpectator()
                || !(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof TollerBell bell)) return;
        event.setCanceled(true);
        event.setSwingHand(true);
        mc.player.resetAttackStrengthTicker();
        Toller toller = bell.getParent();
        // Clicks are looked at once a tick: this one came, on average, half a tick into the frames since the last.
        double now = toller.tickCount + 0.5;
        TollerPayloads.Strike word = toller.strikeSeen(now);
        TollerSight.ownBlow(toller, toller.show().strike(now));
        TollerLine.out(word);
    }
}
