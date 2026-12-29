package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Client: what is seen of a villager the Toller has called: green eyes, its name in green, and how to wake it when one looks at it. */
@EventBusSubscriber(value = Dist.CLIENT)
public final class CalledLook {

    private static final int GREEN = 0x6BF58A;
    /** The name shows this far, also through walls; the word how to wake it only from near. */
    private static final double NAME_SQ = 40 * 40, WORD_SQ = 7 * 7;
    private static final int WORD_EVERY = 10;

    private CalledLook() {}

    /** Every tick of every villager. */
    public static void tick(NpcEntity npc) {
        byte called = npc.called();
        npc.calledEyesBefore = npc.calledEyes;
        if (called == NpcEntity.NOT_CALLED && npc.calledEyes == 0f) return;
        // The green goes out and comes back while it is shaken.
        float to = called == NpcEntity.NOT_CALLED ? 0f : called == NpcEntity.CALLED ? 1f : npc.tickCount % 6 < 3 ? 0.25f : 0.8f;
        npc.calledEyes = Mth.approach(npc.calledEyes, to, called == NpcEntity.CALLED ? 0.08f : 0.25f);
    }

    static boolean showsName(NpcEntity npc) {
        Minecraft mc = Minecraft.getInstance();
        return npc.called() != NpcEntity.NOT_CALLED && npc.hasCustomName() && mc.player != null && mc.player.distanceToSqr(npc) < NAME_SQ;
    }

    static Component name(Component plain) {
        return plain.copy().withColor(GREEN);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator() || mc.player.tickCount % WORD_EVERY != 0) return;
        NpcEntity npc = VillagerLabels.lookedAt();
        if (npc != null && !npc.isRemoved() && npc.isCursed() && mc.player.distanceToSqr(npc) <= WORD_SQ && npc.downSeconds() == 0) {
            mc.gui.setOverlayMessage(npc.curseShown() == NpcEntity.CURSE_GOING
                    ? Component.translatableWithFallback("overlay.dynamicvillages.cursed.going", "%s is getting better", npc.getName())
                    : Component.translatableWithFallback("overlay.dynamicvillages.cursed", "%s is Cursed: weakness potion, then a golden apple", npc.getName()), false);
            return;
        }
        if (npc == null || npc.isRemoved() || npc.called() == NpcEntity.NOT_CALLED || mc.player.distanceToSqr(npc) > WORD_SQ) return;
        mc.gui.setOverlayMessage(npc.called() == NpcEntity.CALLED_HELD
                ? Component.translatableWithFallback("overlay.dynamicvillages.called.held", "Shaking %s awake...", npc.getName())
                : Component.translatableWithFallback("overlay.dynamicvillages.called.hold", "Hold %1$s on %2$s to wake them",
                        mc.options.keyUse.getTranslatedKeyMessage(), npc.getName()), false);
    }
}
